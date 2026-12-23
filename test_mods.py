"""Regression tests for the Android mod manager extension."""
import subprocess
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent
MODS = ROOT / "mods"


class FolderTests(unittest.TestCase):
    def test_launcher_hook(self):
        import mod_patch
        page = ('.method private render()V\n    .locals 11\n'
                '    iget-object v0, p0, Lcom/sourceandroid/ModManagerActivity;->modList:Landroid/widget/LinearLayout;\n'
                '    invoke-virtual {v0}, Landroid/widget/LinearLayout;->removeAllViews()V\n'
                '    return-void\n.end method\n')
        result = mod_patch.patch_manager(page)
        self.assertEqual(result.count('ModFolders;->attach'), 1)
        self.assertIn("->scanning:Z", result)
        self.assertIn("->operationInProgress:Z", result)
        self.assertIn("->l4d2ContentRoot:", result)
        self.assertIn("->l4d2UserRoot:", result)
        self.assertIn("->workshopAddons:", result)
        self.assertIn("->localAddons:", result)
        self.assertIn("invoke-static/range {v0 .. v6}", result)
        for bad in (result, page.replace('v0', 'v1'), page.replace('11', '16')):
            with self.assertRaises(ValueError):
                mod_patch.patch_manager(bad)

    def test_dex(self):
        import verify_zh
        names = {f"Lcom/sourceandroid/Mod{s};" for s in ("Tree", "Batch", "Folders", "Transfer")}
        names |= {f"Lcom/sourceandroid/Gyro{s};" for s in ("Settings", "Motion", "Config", "Game")}
        names.add("Lorg/libsdl/app/GyroMouse;")
        verify_zh.check_feature_classes(names | {'Lcom/sourceandroid/ModFolders$1;'})
        for cls in names:
            with self.assertRaises(ValueError):
                verify_zh.check_feature_classes(names - {cls})
        for cls in ("ModTreeTest", "L4d2Addons", "ModBatchTest", "Skin"):
            with self.assertRaises(ValueError):
                verify_zh.check_feature_classes(names | {f"Lcom/sourceandroid/{cls};"})

    def test_screen_bounds(self):
        code = (MODS / "ModFolders.java").read_text("utf8")
        self.assertIn("setOnApplyWindowInsetsListener", code)
        for edge in ("Top", "Bottom", "Left", "Right"):
            self.assertIn("getSystemWindowInset" + edge, code)

    def test_java(self):
        with tempfile.TemporaryDirectory() as tmp:
            src = [MODS / (n + ".java") for n in ("ModTree", "ModBatch", "ModTransfer")]
            tests = [MODS / "test" / (p.stem + "Test.java") for p in src]
            subprocess.run(["javac", "-encoding", "UTF-8", "--release", "8",
                            "-Xlint:all,-options,-deprecation", "-Werror", "-d", tmp,
                            MODS / "stubs/L4d2Addons.java", *src, *tests], check=True)
            for test in tests:
                subprocess.run(["java", "-ea", "-cp", tmp, "com.sourceandroid." + test.stem], check=True)


if __name__ == "__main__":
    unittest.main()
