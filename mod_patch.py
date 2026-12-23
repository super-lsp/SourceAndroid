"""Add a single DEX reference to the L4D2 mod list in 0.1.9."""
from route_patch import edit

MANAGER = "Lcom/sourceandroid/ModManagerActivity;"
FOLDERS = "Lcom/sourceandroid/ModFolders;"


def patch_manager(text):
    if FOLDERS in text or ".method private render()V\n    .locals 11\n" not in text:
        raise ValueError("Unexpected mod manager layout or duplicate hook")
    anchor = "    invoke-virtual {v0}, Landroid/widget/LinearLayout;->removeAllViews()V"
    # Redirect only the two local-list parents. v11 holds the foldable container
    # across the original loops. Keep the original list for non-L4D2 franchises.
    local = text.split(".method private render()V\n", 1)[1].split(".end method", 1)[0]
    if local.count("    :cond_c\n") != 1 or local.count("    :cond_d\n") != 1:
        raise ValueError("Unexpected local addons block")
    block = local.split("    :cond_c\n", 1)[1].split("    :cond_d\n", 1)[0]
    nested = block
    for reg in ("v0", "v2"):
        field = f"iget-object {reg}, p0, {MANAGER}->modList:Landroid/widget/LinearLayout;"
        if nested.count(field) != 1:
            raise ValueError("Unexpected local addons parent")
        nested = nested.replace(field, f"move-object {reg}, v11")
    return edit(text, "render", [("    .locals 11", "    .locals 12"), (block, nested),
                                 (anchor, anchor + f"""
    move-object v11, v0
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
    iget-object v7, p0, {MANAGER}->skin:Lcom/sourceandroid/Skin;
    iget-object v8, p0, {MANAGER}->query:Ljava/lang/String;
    invoke-static/range {{v0 .. v8}}, {FOLDERS}->attach(Landroid/widget/LinearLayout;Ljava/io/File;Ljava/io/File;ZLjava/util/List;Ljava/util/List;Landroid/app/Activity;Lcom/sourceandroid/Skin;Ljava/lang/String;)Landroid/widget/LinearLayout;
    move-result-object v11
    :sa_folders_done
""")])
