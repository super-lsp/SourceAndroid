"""Tests use synthetic inputs, no downloads or signing keys."""
import struct
import tempfile
import unittest
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile

import build


class PatchTests(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)

    def test_exact_smali_scope_no_cascade(self):
        src = self.root / "smali/com/sourceandroid"
        src.mkdir(parents=True)
        body = (r'    const-string v0, "Play\nnow"' '\n'
                '    const-string/jumbo p2, "Play"\n'
                '    const-string v1, "Player"\n'
                '    .field static x:Ljava/lang/String; = "Play"\n')
        for f in [src / "Home.smali", src / "Logic$Edit.smali", self.root / "smali/Other.smali"]:
            f.write_text(body, encoding="utf-8")
        changes = {r"Play\nnow": "Play", "Play": "启动"}
        counts = build.patch_smali(self.root, changes, {"Play": {"Logic$Edit.smali": "Play"},
                                                          r"Play\nnow": {"Logic$Edit.smali": "开始"}})
        self.assertEqual(counts, {r"Play\nnow": 2, "Play": 1})
        home = (src / "Home.smali").read_text("utf-8")
        self.assertEqual(home, body.replace(r'v0, "Play\nnow"', 'v0, "Play"')
                         .replace('p2, "Play"', 'p2, "启动"'))
        self.assertEqual((src / "Logic$Edit.smali").read_text("utf-8"),
                         body.replace(r'v0, "Play\nnow"', 'v0, "开始"'))
        self.assertEqual(body, (self.root / "smali/Other.smali").read_text("utf-8"))
        with self.assertRaises(ValueError):
            build.patch_smali(self.root, {"Play": "启动"}, {"Play": {"NoMatch.smali": "Play"}})

    def test_fail_closed(self):
        with self.assertRaises(ValueError):
            build.patch_smali(self.root, {"Missing": "缺失"}, {})
        with self.assertRaises(ValueError):
            build.check_format("Ready %1$s %2$d", "就绪 %1$s")
        with self.assertRaises(ValueError):
            build.check_format("%.1f %s", "%s %.1f")
        build.check_format("Speed %.1fx", "速度 %.1f 倍")
        build.check_format("Remove % and ~", "请去掉 % 和 ~")
        f = self.root / "bad.json"
        f.write_text('{"dex":{"X":"a","X":"b"}}', encoding="utf-8")
        with self.assertRaises(ValueError):
            build.read_dictionary(f)

    def test_res_preserves_paths_indices_and_package(self):
        xml = self.root / "strings.xml"
        xml.write_text('<resources><string name="updates_release_notes">'
                       '"Release %1$s\n\n%2$s"</string></resources>', encoding="utf-8")
        new = "发行 %1$s\n\n%2$s" + "说明" * 70 + "🎮"
        mapping = build.resource_mapping(xml, {"updates_release_notes": new})
        self.assertEqual(mapping, {"Release %1$s\n\n%2$s": new})
        path, old, name = b"\x05\x05res/a\0", b"\x12\x12Release %1$s\n\n%2$s\0", b"\x04\x04sans\0"
        pool = path + old + name
        pool += b"\0" * (-len(pool) % 4)
        payload = b"PACKAGE"
        table = (struct.pack("<HHII", 2, 12, 52 + len(pool) + len(payload), 1)
                 + struct.pack("<HHI5I3I", 1, 28, 40 + len(pool), 3, 0, 256, 40, 0,
                               0, len(path), len(path + old)) + pool + payload)
        data = build.patch_pool(table, mapping)
        self.assertEqual(struct.unpack_from("<I", data, 4)[0], len(data))
        self.assertEqual(struct.unpack_from("<I", data, 16)[0] + 12, len(data) - len(payload))
        self.assertEqual(data[-len(payload):], payload)
        self.assertEqual(struct.unpack_from("<3I", data, 40),
                         (0, len(path), len(path) + 5 + len(new.encode())))
        lengths = struct.pack(">HH", 0x8000 + len(new) + 1, 0x8000 + len(new.encode()))
        self.assertTrue(data[52:].startswith(path + lengths + new.encode() + b"\0" + name))
        with self.assertRaises(ValueError):
            build.patch_pool(table, {"Missing": "缺失"})

    def test_archive_integrity(self):
        original, patched = self.root / "o.apk", self.root / "p.apk"
        with ZipFile(original, "w") as z:
            z.writestr("classes.dex", b"untranslated")
            z.writestr("resources.arsc", b"old strings")
            z.writestr("lib/x/lib.so", b"native")
            z.writestr("META-INF/services/a", b"provider", compress_type=ZIP_DEFLATED)
            z.writestr("META-INF/CERT.RSA", b"obsolete")
        changed = {"classes.dex": b"translated", "resources.arsc": b"new strings"}
        build.repack(original, patched, changed)
        build.verify_archive(original, patched, changed)
        with ZipFile(patched) as z:
            self.assertEqual(set(z.namelist()), {"classes.dex", "resources.arsc", "lib/x/lib.so",
                                                "META-INF/services/a"})
            self.assertEqual(z.read("lib/x/lib.so"), b"native")
            self.assertEqual(z.read("classes.dex"), b"translated")
            self.assertEqual(z.getinfo("META-INF/services/a").compress_type, ZIP_DEFLATED)
        with ZipFile(patched, "a") as z:
            z.writestr("surprise.txt", b"unexpected")
        with self.assertRaises(ValueError):
            build.verify_archive(original, patched, changed)



class DictionaryTests(unittest.TestCase):
    def setUp(self):
        data = build.read_dictionary(Path(__file__).with_name("zh-CN.json"))
        self.dex = data["dex"]
        self.overrides = data["overrides"]

    def test_protected_literals_and_context(self):
        for key in ["left4dead2", "schinese", "-language", "c1m1_hotel",
                    "c14m2_lighthouse", "launch_args", "KEY_SPACE", "addonContent_Map"]:
            self.assertNotIn(key, self.dex)
        for key, owner in [
            ("Left 4 Dead 2", "GameFolder"),
            ("Game", "GameMod"),
            ("Campaign", "SteamWorkshop"),
            ("Mutation", "SteamWorkshop"),
            ("Map", "SteamWorkshop"),
            ("waiting", "WorkshopRequests"),
        ]:
            self.assertEqual(self.overrides[key][owner + ".smali"], key)
        self.assertEqual(self.dex["Reload"], "换弹")
        self.assertEqual(self.overrides["Reload"]["WorkshopBrowserActivity.smali"], "重新加载")

    def test_messages_used_by_status_and_queue(self):
        # These fragments are used in startsWith / endsWith / contains, not just drawn on screen.
        for prefix in ["Enter your Steam password", "Saved Steam session expired"]:
            pairs = [v for k, v in self.dex.items() if k != prefix and k.startswith(prefix)]
            self.assertEqual(len(pairs), 1)
            self.assertTrue(pairs[0].startswith(self.dex[prefix]))
        suffix = "Sign in under Account, then resume."
        messages = [v for k, v in self.dex.items() if k != suffix and k.endswith(suffix)]
        self.assertEqual(len(messages), 2)
        for msg in messages:
            self.assertTrue(msg.endswith(self.dex[suffix]))
        for fragment in ["requires PC native code", "contains no supported game content"]:
            complete = [v for k, v in self.dex.items() if fragment in k and k != fragment]
            self.assertEqual(len(complete), 1)
            self.assertIn(self.dex[fragment], complete[0])


if __name__ == "__main__":
    unittest.main()
