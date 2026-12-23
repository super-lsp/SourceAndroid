"""Add a single DEX reference to the L4D2 mod list in 0.1.9."""
from route_patch import edit

MANAGER = "Lcom/sourceandroid/ModManagerActivity;"
FOLDERS = "Lcom/sourceandroid/ModFolders;"


def patch_manager(text):
    if FOLDERS in text or ".method private render()V\n    .locals 11\n" not in text:
        raise ValueError("Unexpected mod manager layout or duplicate hook")
    anchor = "    invoke-virtual {v0}, Landroid/widget/LinearLayout;->removeAllViews()V"
    return edit(text, "render", [(anchor, anchor + f"""
    iget-boolean v3, p0, {MANAGER}->hasL4d2:Z
    if-eqz v3, :sa_folders_done
    iget-object v1, p0, {MANAGER}->l4d2ContentRoot:Ljava/io/File;
    iget-object v2, p0, {MANAGER}->l4d2UserRoot:Ljava/io/File;
    iget-boolean v3, p0, {MANAGER}->scanning:Z
    iget-boolean v4, p0, {MANAGER}->operationInProgress:Z
    or-int/2addr v3, v4
    iget-object v4, p0, {MANAGER}->workshopAddons:Ljava/util/List;
    iget-object v5, p0, {MANAGER}->localAddons:Ljava/util/List;
    move-object v6, p0
    invoke-static/range {{v0 .. v6}}, {FOLDERS}->attach(Landroid/widget/LinearLayout;Ljava/io/File;Ljava/io/File;ZLjava/util/List;Ljava/util/List;Landroid/app/Activity;)V
    :sa_folders_done
""")])
