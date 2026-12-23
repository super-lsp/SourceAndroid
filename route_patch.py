"""Install the optional Steam chunk routing experiment on the pinned 0.1.9 layout."""
from pathlib import Path
import re
import subprocess

ROOT = Path(__file__).resolve().parent
BRIDGE = "Lcom/sourceandroid/route/RouteBridge;"


def once(text, old, new):
    if text.count(old) != 1:
        raise ValueError(f"Expected exactly one occurrence of {old!r}")
    return text.replace(old, new, 1)


def edit(text, signature, changes):
    parts = list(re.finditer(r"^\.method [^\n]* " + re.escape(signature)
                             + r"(?=\()[\s\S]*?^\.end method", text, re.M))
    if len(parts) != 1:
        raise ValueError(f"Unknown method layout for {signature}")
    match = parts[0]
    code = match.group()
    for old, new in changes:
        code = once(code, old, new)
    return text[:match.start()] + code + text[match.end():]


def patch_session(text):
    # In 0.1.9 the manifest callback supplies a progress consumer. Only chunk()
    # passes null. Never change server discovery, access tokens or retry counts.
    if BRIDGE in text:
        raise ValueError("Duplicate route patch")
    anchor = "    move v4, v3\n\n    :goto_0"
    text = edit(text, "fromCdn", [
        (anchor, f"""    move v4, v3
    if-nez p4, :goto_0
    invoke-static {{p0, v0}}, {BRIDGE}->order(Ljava/lang/Object;Ljava/util/List;)Ljava/util/List;
    move-result-object v0

    :goto_0"""),
        ("    :cond_6\n    add-int/lit8 v4, v4, 0x1", f"""    :cond_6
    if-nez p4, :route_manifest_failure
    invoke-static {{}}, {BRIDGE}->failed()V
    :route_manifest_failure
    add-int/lit8 v4, v4, 0x1"""),
        ("    goto :goto_4\n\n    :catch_1", f"""    if-nez p4, :goto_4
    invoke-static {{}}, {BRIDGE}->cancel()V
    goto :goto_4

    :catch_1"""),
        ("    :catch_2\n    move-exception p1", f"""    :catch_2
    move-exception p1
    if-nez p4, :route_refresh_interrupted
    invoke-static {{}}, {BRIDGE}->cancel()V
    :route_refresh_interrupted"""),
        ("    :catch_3\n    move-exception p1", f"""    :catch_3
    move-exception p1
    if-nez p4, :route_interrupted
    invoke-static {{}}, {BRIDGE}->cancel()V
    :route_interrupted"""),
    ])
    # The synchronous chunk callable waits on its Future on the same worker.
    # v1 is about to be assigned the uncompressed length. p3 is still the server.
    size = "->getCompressedLength()I\n\n    move-result v0"
    text = edit(text, "lambda$chunk$10", [
        (size, size + f"""
    invoke-virtual {{p3}}, Lin/dragonbra/javasteam/steam/cdn/Server;->getHost()Ljava/lang/String;
    move-result-object v1
    invoke-static {{p0, p3, v1, v0}}, {BRIDGE}->start(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/String;I)V"""),
        ("    :goto_0\n    return-object v9", f"""    :goto_0
    invoke-static {{p2}}, {BRIDGE}->success(I)V
    return-object v9"""),
    ])
    closed = "    iput-boolean v0, p0, Lcom/sourceandroid/SteamSession;->closed:Z"
    return edit(text, "close", [(closed, closed + f"\n    invoke-static {{p0}}, {BRIDGE}->close(Ljava/lang/Object;)V")])


def patch_ui(text):
    # render() is polled by the original Activity every 500 ms. The old byte
    # counter stays intact. v8 is dead after setProgress(), v2/v4 are wide.
    marker = "    :cond_2f\n    sget-object v6, Ljava/util/Locale;->ROOT:Ljava/util/Locale;"
    text = edit(text, "render", [
        (marker, f"""    :cond_2f
    invoke-static {{}}, Lcom/sourceandroid/SteamDownloadService;->active()Z
    move-result v8
    invoke-static {{v2, v3, v4, v5, v8}}, {BRIDGE}->label(JJZ)Ljava/lang/String;
    move-result-object v8
    sget-object v6, Ljava/util/Locale;->ROOT:Ljava/util/Locale;"""),
        ("    move-result-object v2\n\n    :goto_22", """    move-result-object v2
    invoke-virtual {v2, v8}, Ljava/lang/String;->concat(Ljava/lang/String;)Ljava/lang/String;
    move-result-object v2

    :goto_22"""),
    ])
    field = "    iput-object v2, v0, Lcom/sourceandroid/SteamDownloadActivity;->bytes:Landroid/widget/TextView;"
    # v10 is overwritten by the next iget; preserve case in KiB/s and hostnames.
    return edit(text, "onCreate", [(field, field + """
    const/4 v10, 0x0
    invoke-virtual {v2, v10}, Landroid/widget/TextView;->setAllCaps(Z)V
    const/4 v10, 0x0
    invoke-virtual {v2, v10}, Landroid/widget/TextView;->setLetterSpacing(F)V""")])


def patch_transfer(text):
    anchor = "    invoke-direct {p0}, Ljava/lang/Object;-><init>()V"
    text = edit(text, "<init>", [(anchor, anchor + f"\n    invoke-static {{}}, {BRIDGE}->resetProgress()V")])
    return edit(text, "close", [("    :cond_1\n    return-void", f"""    :cond_1
    invoke-static {{}}, {BRIDGE}->resetProgress()V
    return-void""")])


def runtime_sources():
    return [ROOT / "route" / (name + ".java") for name in ("RouteBridge", "RoutePolicy", "RouteStats")]


def compile_route(tmp, build_tools):
    classes = tmp / "classes"
    dex = tmp / "dex"
    classes.mkdir()
    dex.mkdir()
    subprocess.run(["javac", "-encoding", "UTF-8", "--release", "8", "-Xlint:all,-options", "-Werror",
                    "-d", classes, *runtime_sources()], check=True)
    subprocess.run(["java", "-cp", build_tools / "lib/d8.jar", "com.android.tools.r8.D8",
                    "--min-api", "26", "--output", dex, *sorted(classes.rglob("*.class"))], check=True)
    return (dex / "classes.dex").read_bytes()


def install(decoded, tmp, build_tools):
    package = decoded / "smali/com/sourceandroid"
    for name, patch in [("SteamSession", patch_session), ("SteamTransfer", patch_transfer),
                        ("SteamDownloadActivity", patch_ui)]:
        path = package / (name + ".smali")
        path.write_text(patch(path.read_text("utf-8")), encoding="utf-8", newline="\n")
    # The stock primary DEX already references 65,519 methods.
    return compile_route(tmp, build_tools)
