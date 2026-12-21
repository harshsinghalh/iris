"""Check exact screen coverage and dimensions in addition to Roborazzi pixel comparisons."""
from collections import Counter
from pathlib import Path
import re
import struct
from xml.etree import ElementTree as ET

ROOT = Path(__file__).resolve().parent / "feature/settings/src/test/snapshots"
CONFIGS = {
    "paper": (360, 800), "dark": (360, 800), "oled": (360, 800),
    "arabic": (360, 800), "fold": (840, 840), "desktop": (1280, 800),
}
SCREENS = {"Setup", "Review", "Translation", "Words", "Tones", "Models"}


def verify(root):
    expected = {root / config / (screen + ".png"): size
                for config, size in CONFIGS.items() for screen in SCREENS}
    observed = set(root.rglob("*.png"))
    if observed != set(expected):
        raise ValueError(f"Wrong screenshot set: {observed ^ set(expected)}")
    for file, size in expected.items():
        with file.open("rb") as src:
            magic, length, chunk, width, height = struct.unpack(">8sI4sII", src.read(24))
        if (magic, length, chunk) != (b"\x89PNG\r\n\x1a\n", 13, b"IHDR") or (width, height) != size:
            raise ValueError(f"{file} should be a {size} PNG")
    print(f"Verified {len(expected)} reference images in {len(CONFIGS)} screen configurations")


def comparisons(report):
    log = ET.parse(report).findtext("system-out", "")
    matches = re.findall(
        r"Roborazzi: (\w+)\.png .*?pixelDifferences=0, pixelCount=\d+, "
        r"width=(\d+), height=(\d+)\) changed:false", log)
    actual = Counter((name, int(width), int(height)) for name, width, height in matches)
    expected = Counter((screen, *size) for size in CONFIGS.values() for screen in SCREENS)
    if actual != expected:
        raise ValueError(f"Missing exact Roborazzi comparisons: {expected - actual}")
    print(f"Verified {len(matches)} pixel comparisons with zero differing pixels")


if __name__ == "__main__":
    verify(ROOT)
    module = ROOT.parents[2]
    comparisons(module / "build/test-results/testDebugUnitTest/TEST-app.iris.settings.VisualMatrixTest.xml")
