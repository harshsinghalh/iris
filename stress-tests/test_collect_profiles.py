from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from collect_profiles import collect


class ProfileInputs(unittest.TestCase):
    def setUp(self):
        workspace = TemporaryDirectory()
        self.addCleanup(workspace.cleanup)
        self.base = Path(workspace.name)
        self.launch = "HSPLapp/iris/MainActivity;->onCreate(Landroid/os/Bundle;)V"
        for scenario in ("startup", "lists", "writing"):
            path = self.base / f"ProfileGenerator_{scenario}-baseline-prof-2026.txt"
            path.write_text(f"{self.launch}\nLapp/iris/{scenario};\n")
        self.startup = self.base / "ProfileGenerator_startup-startup-prof.txt"
        self.startup.write_text(self.launch + "\n")

    def test_separate_startup_and_combined_baseline(self):
        result = collect(self.base)
        self.assertEqual(result["startup"], [self.launch])
        self.assertEqual(len(result["baseline"]), 4)
        self.assertIn("Lapp/iris/writing;", result["baseline"])

    def test_reject_missing_scenario(self):
        next(self.base.glob("*_writing-*")).unlink()
        self.assertRaises(ValueError, collect, self.base)

    def test_reject_dependency_only_or_damaged_startup(self):
        for content in ("", "Landroidx/profileinstaller/ProfileInstaller;", self.launch + "\ninvalid"):
            self.startup.write_text(content)
            self.assertRaises(ValueError, collect, self.base)


if __name__ == "__main__":
    unittest.main()
