"""Verify both instrumentation entry points and the classes used by the device scripts."""
import re
from zipfile import ZipFile

from release_check import ROOT, require, sdk_tool, verify_signature


def debug_cert(path):
    output = sdk_tool("apksigner", "verify", "--verbose", "--print-certs", path)
    match = re.search(r"Signer #1 certificate SHA-256 digest: ([a-fA-F0-9]+)", output)
    require(match and "Number of signers: 1" in output, f"Invalid signer on {path.name}")
    return match[1].lower()


def check_runner(path, package, target, classes):
    require(f"package: name='{package}'" in sdk_tool("aapt2", "dump", "badging", path),
            f"Wrong instrumentation package for {path.name}")
    tree = sdk_tool("aapt2", "dump", "xmltree", "--file", "AndroidManifest.xml", path)
    require("E: instrumentation" in tree and "androidx.test.runner.AndroidJUnitRunner" in tree,
            f"Missing AndroidJUnitRunner on {path.name}")
    require(re.search(r'android:targetPackage\([^)]+\)="' + re.escape(target) + r'"', tree),
            f"Incorrect test target on {path.name}")
    with ZipFile(path) as apk:
        dex = b"".join(apk.read(n) for n in apk.namelist() if re.fullmatch(r"classes\d*\.dex", n))
        for name in classes:
            require(f"Lapp/iris/{name};".encode() in dex, f"Missing test class {name}")
    print(f"{package} verified for {target}")


if __name__ == "__main__":
    out = ROOT / "app/build/outputs/apk"
    app = out / "foss/debug/app-foss-debug.apk"
    test = out / "androidTest/foss/debug/app-foss-debug-androidTest.apk"
    suite = ROOT / "baselineprofile/build/outputs/apk/benchmark/baselineprofile-benchmark.apk"
    cert = debug_cert(app)
    require(cert == debug_cert(test) == debug_cert(suite), "Mismatched test signatures")
    check_runner(test, "app.iris.android.test", "app.iris.android",
                 ["LiveModelTest", "DeviceTraversalTest"])
    check_runner(suite, "app.iris.benchmark.tests", "app.iris.benchmark.tests",
                 ["benchmark/ProfileGenerator", "benchmark/PerformanceTest"])
    try:
        verify_signature(app, cert)
    except SystemExit as error:
        require("Invalid production signer" in str(error), str(error))
    else:
        raise SystemExit("Production verification accepted a debug build")
