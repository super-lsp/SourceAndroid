"""Install phone gyro controls in a separate DEX. Engine and original SDL code stay intact."""
from pathlib import Path
import subprocess
import lan_patch

from route_patch import edit
from mod_patch import patch_manager

ROOT = Path(__file__).resolve().parent / "gyro"
GAME = "Lcom/sourceandroid/GyroGame;"
UI = "Lcom/sourceandroid/GyroSettings;"


def patch_launcher(text):
    start = '    const-string v2, "显示与控制"'
    row = start + """

    invoke-virtual {v0, v2, v4, v4, v1}, Lcom/sourceandroid/Skin;->row(Ljava/lang/String;Ljava/lang/String;Landroid/view/View;Ljava/lang/Runnable;)Landroid/widget/LinearLayout;

    move-result-object v0

    invoke-virtual {p1, v0}, Landroid/widget/LinearLayout;->addView(Landroid/view/View;)V"""
    # v0 is overwritten by selectedProfile immediately after this row.
    text = lan_patch.launcher(text)
    return edit(text, "renderTools", [(row, row + f"""
    iget-object v0, p0, Lcom/sourceandroid/LauncherActivity;->skin:Lcom/sourceandroid/Skin;
    invoke-static {{p0, p1, v0}}, {UI}->add(Landroid/app/Activity;Landroid/widget/LinearLayout;Lcom/sourceandroid/Skin;)V""")])


def patch_game(text):
    directory = "    invoke-static {v11}, Lcom/sourceandroid/Storage;->recoverUser(Ljava/io/File;)V"
    text = edit(text, "onCreate", [(directory, directory + f"""
    invoke-static {{v11}}, {GAME}->userDirectory(Ljava/io/File;)V""")])
    lifecycle = "Lcom/sourceandroid/GyroGame;->lifecycle(Landroid/app/Activity;Z)V"
    resume = "    invoke-direct {p0}, Lcom/sourceandroid/GameActivity;->checkNativeAddonsSafe()V"
    text = edit(text, "onResume", [(resume, resume + f"""
    const/4 v0, 0x1
    invoke-static {{p0, v0}}, {lifecycle}""")])
    for name in ("onPause", "onDestroy"):
        text = edit(text, name, [("    .locals 1", f"""    .locals 1
    const/4 v0, 0x0
    invoke-static {{p0, v0}}, {lifecycle}""")])
    if " dispatchTouchEvent(" in text:
        raise ValueError("GameActivity already handles touch dispatch")
    return text + f"""
.method public dispatchTouchEvent(Landroid/view/MotionEvent;)Z
    .locals 1
    invoke-static {{p1}}, {GAME}->touch(Landroid/view/MotionEvent;)V
    invoke-super {{p0, p1}}, Lorg/libsdl/app/SDLActivity;->dispatchTouchEvent(Landroid/view/MotionEvent;)Z
    move-result v0
    return v0
.end method
"""


def sources():
    return [ROOT / (name + ".java") for name in
            ("GyroMotion", "GyroConfig", "GyroSettings", "GyroGame", "GyroMouse")]


def compile_gyro(tmp, build_tools):
    jar = build_tools.resolve().parents[1] / "platforms/android-34/android.jar"
    if not jar.is_file():
        raise ValueError("Install Android SDK Platform 34 beside build-tools")
    classes, dex = tmp / "gyro-classes", tmp / "gyro-dex"
    classes.mkdir()
    dex.mkdir()
    mods = ROOT.parent / "mods"
    lan = ROOT.parent / "lan"
    # Only signatures, never ship substitutes for the app's classes.
    subprocess.run(["javac", "-encoding", "UTF-8", "--release", "8", "-Xlint:all,-options,-deprecation",
                    "-Werror", "-cp", jar, "-d", classes, *sorted((ROOT/"stubs").glob("*.java")),
                    *sources(), *sorted((mods / "stubs").glob("*.java")),
                    *sorted(mods.glob("Mod*.java")), *sorted((lan / "stubs").glob("*.java")),
                    *sorted(lan.glob("Lan*.java"))], check=True)
    compiled = sorted(classes.rglob("Gyro*.class")) + sorted(classes.rglob("Mod*.class"))
    compiled.extend(sorted(classes.rglob("Lan*.class")))
    subprocess.run(["java", "-cp", build_tools / "lib/d8.jar", "com.android.tools.r8.D8",
                    "--min-api", "26", "--lib", jar, "--classpath", classes,
                    "--output", dex, *compiled], check=True)
    return (dex / "classes.dex").read_bytes()


def install(decoded, tmp, build_tools):
    package = decoded / "smali/com/sourceandroid"
    for name, patch in (("GameActivity", patch_game), ("LauncherActivity", patch_launcher),
                        ("ModManagerActivity", patch_manager)):
        path = package / (name + ".smali")
        path.write_text(patch(path.read_text("utf-8")), encoding="utf-8", newline="\n")
    return compile_gyro(tmp, build_tools)
