"""Offline checks for LAN session selection, map selection and the launcher-only hook."""
import subprocess
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent
LAN = ROOT / "lan"


class LanTests(unittest.TestCase):
    def test_offline(self):
        with tempfile.TemporaryDirectory() as tmp:
            classes = ["LanRoom", "LanMaps"]
            src = [LAN / (n + ".java") for n in classes]
            tests = [LAN / "test" / (n + "Test.java") for n in classes]
            subprocess.run(["javac", "-encoding", "UTF-8", "--release", "8",
                            "-Xlint:all,-options,-deprecation", "-Werror", "-d", tmp, *src, *tests], check=True)
            for unit in classes:
                subprocess.run(["java", "-ea", "-cp", tmp, "com.sourceandroid." + unit + "Test"], check=True)

    def test_anchors(self):
        import lan_patch as p
        launcher = (".method private renderSession(Landroid/widget/LinearLayout;)V\n" +
                    p.ROW + "\n.end method\n.method private coop()V\n" +
                    '    const-string v1, "left4dead2"\n'
                    '    invoke-direct/range {p0 .. p0}, Lcom/sourceandroid/LauncherActivity;->gameRunning()Z\n'
                    '    :cond_0\n    const-string v0, "settings"\n\n    const/4 v4, 0x0\n\n'
                    '    invoke-virtual {v6, v0, v4}, Lcom/sourceandroid/LauncherActivity;->getSharedPreferences(Ljava/lang/String;I)Landroid/content/SharedPreferences;\n\n'
                    '    move-result-object v5\n\n    .line 1183\n    new-instance v0, Landroid/widget/LinearLayout;\n'
                    '    :cond_4\n    return-void\n.end method\n')
        result = p.launcher(launcher)
        self.assertEqual(result.count("LanHub;->show("), 1)
        self.assertNotIn("LanHub;->add(", result)
        self.assertEqual(result.count('const-string v4, "联机合作"'), 1)
        self.assertNotIn('"局域网合作"', result)
        self.assertEqual(result.count("->addView("), launcher.count("->addView("))
        self.assertLess(result.index("gameRunning()"), result.index("LanHub;->show("))
        self.assertLess(result.index("LanHub;->show("), result.index(":cond_4"))
        for bad in (launcher.replace("局域网合作", "wrong"), result, launcher.replace(p.ROW, p.ROW * 2),
                    launcher.replace("getSharedPreferences", "oldSettings"), launcher.replace("coop()", "old()")):
            with self.assertRaises(ValueError):
                p.launcher(bad)

    def test_single_coop_page(self):
        ui = (LAN / "LanHub.java").read_text("utf8")
        self.assertNotIn('skin.secondary("异地联机"', ui)
        for token in ('"联机合作"', '"last_lan_map"', '"last_lan_ip"', 'LaunchArguments.validLanAddress',
                      'show(Activity', 'SharedPreferences', '主机名', '"创建房间"', '"加入房间"'):
            self.assertIn(token, ui, token)

    def test_no_in_game_extensions(self):
        import lan_patch as p
        self.assertFalse(hasattr(p,"game"))
        text=(ROOT / "gyro_patch.py").read_text("utf8")
        self.assertNotIn("openTouchControls",text)
        self.assertIn("touch(Landroid/view/MotionEvent;)V",text)
        self.assertNotIn("test_controls", (ROOT / "build_both.py").read_text("utf8"))
        ui = (LAN / "LanHub.java").read_text("utf8")
        self.assertNotIn("自定义按键",ui)
        self.assertNotIn("切图",ui)
        for file in LAN.glob("*.java"):
            source = file.read_text("utf8")
            for token in ("sa_coop_", "PadEditor", "LanSwitch.", "changelevel ", "touch_open_editor"):
                self.assertNotIn(token,source)

    def test_host_and_ui(self):
        for file, tokens in {
            "LanHub": ["LanMapPicker.show", "LanNetwork.list", "LanRoom.parse", "最近房间",
                       "分享邀请", "粘贴", "创建房间", "connect", "host"],
            "LanMapPicker": ["WorkshopMaps.scan", "L4D2Chapters.OFFICIAL"]
        }.items():
            data = (LAN / (file + ".java")).read_text("utf8")
            for token in tokens:
                self.assertTrue(token in data, token)
        for file in LAN.glob("*.java"):
            self.assertNotIn("Runtime.getRuntime().exec", file.read_text("utf8"))
        self.assertIn('"test_lan"', (ROOT / "build_both.py").read_text("utf8"))
