"""Regression tests for the guarded APK installer. No network or Steam account needed."""
import unittest
import tempfile
from zipfile import ZipFile

import build
from pathlib import Path

import route_patch


class Hooks(unittest.TestCase):
    def test_missing_or_duplicate_anchor_fails_closed(self):
        with self.assertRaises(ValueError):
            route_patch.once("old old", "old", "new")
        with self.assertRaises(ValueError):
            route_patch.once("unknown", "old", "new")

    def test_rejects_unsupported_layout(self):
        with self.assertRaises(ValueError):
            route_patch.patch_session(".method private fromCdn()V\n    return-void\n.end method")
        with self.assertRaises(ValueError):
            route_patch.patch_ui(".method private render()V\n    return-void\n.end method")

    def test_main_build_integration(self):
        script = Path(__file__).with_name("build.py").read_text("utf8")
        self.assertIn("route_patch.install(", script)
        script = Path(__file__).with_name("build_both.py").read_text("utf8")
        self.assertIn('f"{BASE}-community.8-test-{abi}.apk"', script)
        self.assertIn('"test_route"', script)
        self.assertIn('ROOT / "verify_zh.py"', script)

    def test_secondary_dex_is_the_only_allowed_addition(self):
        with tempfile.TemporaryDirectory() as td:
            src, dst = Path(td) / 'base.apk', Path(td) / 'test.apk'
            with ZipFile(src, 'w') as z:
                z.writestr('classes.dex', b'base')
                z.writestr('classes6.dex', b'unchanged')
            change = {'classes7.dex': b'route'}
            build.repack(src, dst, change)
            with ZipFile(dst) as z:
                self.assertIn('classes7.dex', z.namelist())
                self.assertEqual(z.read('classes6.dex'), b'unchanged')
            build.verify_archive(src, dst, change)
            with self.assertRaises(ValueError):
                build.verify_archive(src, dst, {'classes7.dex': b'tamper'})
            with ZipFile(dst, 'a') as z:
                z.writestr('classes8.dex', b'extra')
            with self.assertRaises(ValueError):
                build.verify_archive(src, dst, change)

    def test_progress_clears_when_transfer_workers_finish(self):
        src = (".method constructor <init>()V\n"
               "    invoke-direct {p0}, Ljava/lang/Object;-><init>()V\n.end method\n"
               ".method public close()V\n    :cond_1\n    return-void\n.end method")
        patched = route_patch.patch_transfer(src)
        self.assertEqual(patched.count("->resetProgress()V"), 2)
        self.assertIn("->resetProgress()V", patched.split("public close()V")[1])

    def test_runtime_and_test_sources_are_disjoint(self):
        self.assertEqual({p.name for p in route_patch.runtime_sources()},
                         {"RoutePolicy.java", "RouteStats.java", "RouteBridge.java"})


if __name__ == "__main__":
    unittest.main()
