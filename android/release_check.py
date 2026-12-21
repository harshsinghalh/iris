"""Inspect the actual R8 outputs. Only fully signed, profiled packages may be staged."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parent
APP = ROOT / "app"
OUT = APP / "build/outputs"
LIBS = ROOT.parent / "android-core-rust/target/android/jniLibs"
FONTS = json.loads((ROOT.parent / "parity-fixtures/fonts.json").read_text())
ABIS = {"arm64-v8a", "x86_64"}
NOTICES = {"Iris-MIT.txt": ROOT.parent / "LICENSE"}
NOTICES.update({p.name: p for p in (ROOT.parent / "android-core-rust/notices").glob("*.txt")})


def require(ok, reason):
    if not ok:
        raise SystemExit(reason)


def digest(data):
    return hashlib.sha256(data).hexdigest()


def sdk_tool(name, *args):
    binary = Path(os.environ["ANDROID_HOME"]) / "build-tools/35.0.0" / name
    return subprocess.check_output([binary, *args], text=True, stderr=subprocess.STDOUT)


def inspect_dex(archive):
    dex_files = [entry for entry in archive.namelist() if re.fullmatch(r"classes\d*\.dex", entry)]
    require(dex_files, "Missing executable code")
    dex = b"".join(archive.read(entry) for entry in dex_files)
    for signature in (b"Lcom/sun/jna/Native$AWT;", b"Ljava/awt/Component;", b"Ljava/awt/Window;"):
        require(signature not in dex, f"Unexpected desktop class reference {signature!r}")
    for signature in (b"Lcom/sun/jna/Native;", b"Lapp/iris/nativecore/Runtime;"):
        require(signature in dex, f"Native binding was removed {signature!r}")


def inspect_package(apk, abis):
    sdk_tool("zipalign", "-c", "-P", "16", "4", apk)
    badging = sdk_tool("aapt2", "dump", "badging", apk)
    require("package: name='app.iris.android'" in badging, "Wrong app ID")
    require("application-debuggable" not in badging, "Release must not be debuggable")
    with ZipFile(apk) as archive:
        require(archive.testzip() is None, f"Invalid ZIP checksums in {apk.name}")
        names = archive.namelist()
        require(len(names) == len(set(names)), "Duplicate ZIP entry")
        require(not any(n.lower().endswith((".gguf", ".jks", ".keystore", ".p12", ".pem"))
                        for n in names), "Sensitive file in package")
        libraries = [s for s in names if s.startswith("lib/") and s.endswith(".so")]
        require({s.split("/")[1] for s in libraries} == abis, f"Incorrect ABI set for {apk}")
        for abi in abis:
            pinned = list((LIBS / abi).glob("*.so"))
            require(len(pinned) == (10 if abi == "arm64-v8a" else 6), f"Missing NDK outputs for {abi}")
            for source in pinned:
                zipped = archive.read(f"lib/{abi}/{source.name}")
                require(digest(zipped) == digest(source.read_bytes()), f"Native file changed {source}")
            require(f"lib/{abi}/libjnidispatch.so" in names, "Missing JNA dispatch")
        # R8 may shorten resource filenames. Compare byte digests, including all OFL notices.
        resource_hashes = {digest(archive.read(n)) for n in names
                           if n.startswith("assets/licenses/") or n.endswith(".ttf")}
        for filename, expected in FONTS.items():
            require(expected in resource_hashes, f"Missing or changed font or license {filename}")
        for name, source in NOTICES.items():
            require(archive.read(f"assets/licenses/{name}") == source.read_bytes(),
                    f"Attribution missing or modified: {name}")
        manifest = archive.read("AndroidManifest.xml").replace(b"\0", b"")
        require(b"BenchmarkSetupActivity" not in manifest, "Test-only setup is in a release")
        inspect_dex(archive)
        prof = "assets/dexopt/baseline.prof"
        meta = "assets/dexopt/baseline.profm"
        binary_profile = (prof in names and meta in names and
                          archive.read(prof).startswith(b"pro\x00") and
                          archive.read(meta).startswith(b"prm\x00"))
        print(f"{apk.name} · {len(libraries)} libraries · 16 KiB aligned · profile={binary_profile}")
        return binary_profile


def verify_signature(apk, expected):
    output = sdk_tool("apksigner", "verify", "--verbose", "--print-certs", apk)
    require("Number of signers: 1" in output and "Android Debug" not in output,
            f"Invalid production signer on {apk.name}")
    cert = re.search(r"Signer #1 certificate SHA-256 digest: ([a-fA-F0-9]+)", output)
    require(cert and cert[1].lower() == expected, f"Signing certificate mismatch for {apk.name}")
    for scheme in ("v2", "v3"):
        require(re.search(rf"Verified using {scheme} scheme .*: true", output),
                f"Missing {scheme} signature on {apk.name}")


def check_merged_profiles(flavor):
    # Profiles supplied only by dependencies cannot count as application coverage.
    base = APP / "build/intermediates"
    for kind, name in (("merged_art_profile", "baseline-prof.txt"),
                       ("merged_startup_profile", "startup-prof.txt"),
                       ("combined_art_profile", "baseline-prof.txt")):
        directory = base / kind / f"{flavor}Release"
        paths = list(directory.rglob(name))
        require(len(paths) == 1, f"Expected one {kind} for {flavor}")
        rules = paths[0].read_text().splitlines()
        require(any(re.match(r"^[HSP]*Lapp/iris/(MainActivity|IrisApplication);", rule)
                    for rule in rules), f"No Iris startup class in {kind} for {flavor}")


def verify_flavor(flavor, certificate, tag=None):
    mapping = OUT / "mapping" / f"{flavor}Release" / "mapping.txt"
    require(mapping.exists() and "# compiler: R8" in mapping.read_text(), "Missing R8 map")
    folder = OUT / "apk" / flavor / "release"
    meta = json.loads((folder / "output-metadata.json").read_text())
    require(meta["applicationId"] == "app.iris.android" and
            meta["variantName"] == f"{flavor}Release", "Wrong release variant")
    if certificate:
        check_merged_profiles(flavor)
    outputs = {}
    for variant in meta["elements"]:
        if tag:
            require(tag == f"v{variant['versionName']}-android", "Tag does not match APK version")
        filters = [f["value"] for f in variant["filters"] if f["filterType"] == "ABI"]
        kind = filters[0] if filters else "universal"
        require(kind in ABIS | {"universal"} and kind not in outputs, f"Unexpected split {kind}")
        apk = folder / variant["outputFile"]
        require(apk.resolve().parent == folder.resolve(), "Invalid APK output path")
        profile = inspect_package(apk, {kind} if filters else ABIS)
        if certificate:
            require(profile, f"No binary baseline profile in {apk.name}")
            verify_signature(apk, certificate)
        outputs[kind] = apk
    require(set(outputs) == ABIS | {"universal"}, f"Incomplete release splits for {flavor}")
    return outputs


def main():
    flags = argparse.ArgumentParser()
    flags.add_argument("--inspect", action="store_true",
                       help="Allow unsigned structural checks, never stage files")
    flags.add_argument("--tag", help="Require the release tag to match every APK version")
    args = flags.parse_args()
    certificate = None
    if not args.inspect:
        certificate = os.environ.get("IRIS_CERT_SHA256", "").lower().replace(":", "")
        require(re.fullmatch(r"[a-f0-9]{64}", certificate), "Set IRIS_CERT_SHA256")
        for name in ("baseline-prof.txt", "startup-prof.txt"):
            paths = list((APP / "src/main").rglob(name))
            require(any("Lapp/iris/" in path.read_text() for path in paths),
                    f"Device-generated Iris {name} required")
    releases = {name: verify_flavor(name, certificate, args.tag) for name in ("foss", "standard")}
    if args.inspect:
        print("Structural inspection only. No production certificate or device profile attested.")
        return
    target = OUT / "iris-release"
    require(not target.exists(), f"Refusing to overwrite {target}")
    with tempfile.TemporaryDirectory(dir=OUT) as temp:
        staged = Path(temp) / "assets"
        staged.mkdir()
        hashes = []
        for split in ("arm64-v8a", "universal"):
            name = f"iris-android-{split}-release.apk"
            dest = staged / name
            shutil.copyfile(releases["foss"][split], dest)
            hashes.append(f"{digest(dest.read_bytes())}  {name}\n")
        (staged / "SHA256SUMS.txt").write_text("".join(hashes))
        staged.rename(target)
    print(f"Staged signed release assets under {target}")


if __name__ == "__main__":
    main()
