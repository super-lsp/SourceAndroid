"""Regression tests for the Android mod manager extension."""
import json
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
                '    :cond_c\n    iget-object v0, p0, Lcom/sourceandroid/ModManagerActivity;->modList:Landroid/widget/LinearLayout;\n'
                '    iget-object v2, p0, Lcom/sourceandroid/ModManagerActivity;->modList:Landroid/widget/LinearLayout;\n'
                '    :cond_d\n'
                '    return-void\n.end method\n')
        result = mod_patch.patch_manager(page)
        self.assertEqual(result.count('ModFolders;->attach'), 1)
        self.assertIn("->scanning:Z", result)
        self.assertIn("->operationInProgress:Z", result)
        self.assertIn("->l4d2ContentRoot:", result)
        self.assertIn("->l4d2UserRoot:", result)
        self.assertIn("->workshopAddons:", result)
        self.assertIn("->localAddons:", result)
        self.assertIn("invoke-static/range {v0 .. v8}", result)
        self.assertIn("->skin:Lcom/sourceandroid/Skin;", result)
        self.assertIn('move-object v0, v11', result)
        self.assertIn('move-object v2, v11', result)
        self.assertIn('->query:Ljava/lang/String;', result)
        for bad in (page.replace(':cond_d', ':skip'), result, page.replace('v0', 'v1'), page.replace('11', '16')):
            with self.assertRaises(ValueError):
                mod_patch.patch_manager(bad)

    def test_dex(self):
        import verify_zh
        names = {f"Lcom/sourceandroid/Mod{s};" for s in ("Tree", "Batch", "Folders", "Transfer", "Conflicts", "Notes", "Trash", "Recovery", "Times", "ConflictView")}
        names |= {f"Lcom/sourceandroid/Gyro{s};" for s in ("Settings", "Motion", "Config", "Game")}
        names |= {f"Lcom/sourceandroid/{s};" for s in ("LanHub", "LanMapPicker", "LanMaps", "LanRoom", "LanNetwork")}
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

    def test_app_label(self):
        data = json.loads((ROOT / "zh-CN.json").read_text("utf8"))
        self.assertEqual(data["resources"]["app_name"], "求生之路2")

    def test_manager_features(self):
        code = (MODS / "ModFolders.java").read_text("utf8")
        for hook in ("skin.row(", "skin.secondary(", "skin.primary(", "skin.input(",
                     "ModNotes.decode(", "notes.alias(", "notes.note(", "ModConflicts.scan(",
                     "setOnLongClickListener", "冲突检查", "仍要启用"):
            with self.subTest(hook=hook):
                self.assertTrue(hook in code)
        self.assertNotIn("GradientDrawable", code)

    def test_management_is_contextual(self):
        code = (MODS / "ModFolders.java").read_text("utf8")
        footer = code.split("private void updateActions()", 1)[1].split("private void ", 1)[0]
        self.assertLess(footer.index("if (!managing)"), footer.index('"全选"'))
        for hook in ("ModTrash.put(", "ModTrash.restore(", "ModTrash.purge(", "ModRecovery.take(",
                     "ModRecovery.restore(", "只删除分类", "移入回收站", "永久删除"):
            self.assertTrue(hook in code, hook)

    def test_direct_delete_requires_review(self):
        code = (MODS / "ModFolders.java").read_text("utf8")
        self.assertTrue('add(actions, "移入回收站", false' in code)
        self.assertTrue('add(actions, "彻底删除", false' in code)
        part = code.split("private void previewTrash(", 1)[1].split("private void trash()", 1)[0]
        self.assertLess(part.index("names.append("), part.index("confirm("))
        self.assertLess(part.index("confirm("), part.index("ModTrash.put("))
        self.assertLess(part.index("write(file,"), part.index("if (permanent) ModTrash.purge(content, bin)"))

    def test_group_and_mod_controls(self):
        code = (MODS / "ModFolders.java").read_text("utf8")
        self.assertFalse("folderMenu(" in code)
        for item in ("new CheckBox(host)", "setClickable(false)", "b.setTextSize(16)",
                     "toggleFolder(", 'add(footer, "删除"', "onlyGroups", "selectedFolders",
                     "ModRecovery.take(", "ModRecovery.restore(", "已启用", "已禁用"):
            with self.subTest(item=item):
                self.assertTrue(item in code)

    def test_status_is_visible_while_selecting(self):
        code = (MODS / "ModFolders.java").read_text("utf8")
        row = code.split("View view() {", 1)[1].split("return row;", 1)[0]
        for item in ("● 已启用", "○ 已禁用", "Skin.OK", "Skin.MUTED", "◐ "):
            self.assertTrue(item in code, item)
        self.assertLess(row.index("addView(status"), row.index("addView(check"))
        self.assertIn("control = indicators", row)
        self.assertFalse("managing ? state +" in code)
        self.assertTrue("a.enabled ? Skin.OK : Skin.MUTED" in code)

    def test_partial_status_uses_bright_yellow_and_selection_is_neutral(self):
        code = (MODS / "ModFolders.java").read_text("utf8")
        self.assertTrue("on == count ? Skin.OK : PARTIAL_YELLOW" in code)
        self.assertTrue("checked ? Skin.TEXT : Skin.MUTED" in code)
        rgb = int(code.split("PARTIAL_YELLOW = 0x", 1)[1].split(";", 1)[0], 16)
        red, green, blue = (rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255
        self.assertEqual(rgb >> 24, 255)
        self.assertGreaterEqual(red, 250)
        self.assertTrue(210 <= green <= red)
        self.assertLessEqual(blue, 40)

    def test_conflict_report_targets_one_file_and_rechecks(self):
        code = (MODS / "ModFolders.java").read_text("utf8")
        self.assertTrue("ModConflictView.show(" in code)
        ui = (MODS / "ModConflictView.java").read_text("utf8")
        for action in ("locate", "toggle", "remove", "refresh"):
            self.assertTrue("actions." + action + "(" in ui, action)
        for item in ("Collections.singletonList(a), refresh", "search.setText(a.entryName)",
                     "hit.keys", "仍要启用", "reload(null, verified, after)", "处理冲突"):
            self.assertTrue(item in code, item)
        self.assertFalse("ModTrash.purge" in ui)
        self.assertFalse(".delete(" in ui)

    def test_time_metadata_is_independent(self):
        code = (MODS / "ModFolders.java").read_text("utf8")
        for item in ("mod-times-", "ModTimes.decode(", "times.created(", "times.added(",
                     "times.updated(", "times.modified(", "添加时间", "更新时间", "创建时间", "未知"):
            self.assertTrue(item in code, item)

    def test_java(self):
        with tempfile.TemporaryDirectory() as tmp:
            src = [MODS / (n + ".java") for n in ("ModTree", "ModBatch", "ModTransfer", "ModConflicts", "ModNotes", "ModTrash", "ModRecovery", "ModTimes")]
            tests = [MODS / "test" / (p.stem + "Test.java") for p in src]
            subprocess.run(["javac", "-encoding", "UTF-8", "--release", "8",
                            "-Xlint:all,-options,-deprecation", "-Werror", "-d", tmp,
                            MODS / "stubs/L4d2Addons.java", *src, *tests], check=True)
            for test in tests:
                subprocess.run(["java", "-ea", "-cp", tmp, "com.sourceandroid." + test.stem], check=True)


if __name__ == "__main__":
    unittest.main()
