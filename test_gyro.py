"""Gyro regression tests. No connected Android device is required."""
from pathlib import Path
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parent


class GyroTests(unittest.TestCase):
    def test_replay(self):
        target = ROOT / "gyro/GyroMotion.java"
        self.assertTrue(target.exists(), "No gyro input processor")
        with tempfile.TemporaryDirectory() as tmp:
            subprocess.run(["javac", "-encoding", "UTF-8", "--release", "8", "-Xlint:-options", "-d", tmp,
                            target, ROOT / "gyro/test/GyroMotionTest.java"], check=True)
            subprocess.run(["java", "-ea", "-cp", tmp, "com.sourceandroid.GyroMotionTest"], check=True)

    def test_gyro_class_allowlist(self):
        import verify_zh
        self.assertTrue(hasattr(verify_zh, "check_gyro_classes"), "Only production definitions may be packaged")
        classes = {f"Lcom/sourceandroid/Gyro{name};" for name in ("Config","Motion","Game","Settings")}
        classes.add("Lorg/libsdl/app/GyroMouse;")
        verify_zh.check_gyro_classes(classes)
        for extra in ("Lorg/libsdl/app/SDLActivity;", "Lcom/sourceandroid/Skin;",
                      "Lcom/sourceandroid/GyroRuntimeSmoke;", "Lcom/sourceandroid/GyroMotionTest;"):
            with self.assertRaises(ValueError):
                verify_zh.check_gyro_classes(classes | {extra})
        for required in classes:
            with self.assertRaises(ValueError):
                verify_zh.check_gyro_classes(classes - {required})

    def test_integration(self):
        self.assertIn("gyro_patch.install(", (ROOT / "build.py").read_text("utf-8"))
        self.assertIn("test_gyro", (ROOT / "build_both.py").read_text("utf-8"))
        self.assertIn("classes8.dex", (ROOT / "verify_zh.py").read_text("utf-8"))
        import gyro_patch
        for patch in (gyro_patch.patch_game, gyro_patch.patch_launcher):
            with self.assertRaises(ValueError):
                patch(".method protected onResume()V\n    return-void\n.end method")
        self.assertFalse(any("Test" in f.name or "stub" in str(f) for f in gyro_patch.sources()))

    def test_gyro_dex_closed_list(self):
        from zipfile import ZipFile
        import build
        with tempfile.TemporaryDirectory() as tmp:
            orig = Path(tmp, "orig.apk")
            out = Path(tmp, "out.apk")
            with ZipFile(orig, "w") as z:
                z.writestr("classes.dex", b"stock")
            change = {"classes7.dex": b"route", "classes8.dex": b"gyro"}
            build.repack(orig, out, change)
            with ZipFile(out) as z:
                self.assertIn("classes8.dex", z.namelist())
            build.verify_archive(orig, out, change)
            with self.assertRaises(ValueError):
                build.verify_archive(orig, out, dict(change, **{"classes8.dex": b"wrong"}))
            with self.assertRaises(ValueError):
                build.verify_archive(orig, out, {"classes7.dex": b"route"})


if __name__ == "__main__":
    unittest.main()
