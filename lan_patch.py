"""Version-locked L4D2 launcher hook. No game-session injection."""
from route_patch import edit

ROW = """    const-string v4, "局域网合作"

    invoke-virtual {v1, v4, v2}, Lcom/sourceandroid/Skin;->secondary(Ljava/lang/String;Ljava/lang/Runnable;)Landroid/widget/Button;

    move-result-object v1

    invoke-virtual {v0, v1, v5}, Landroid/widget/LinearLayout;->addView(Landroid/view/View;Landroid/view/ViewGroup$LayoutParams;)V

    .line 300
    iget-object v1, p0, Lcom/sourceandroid/LauncherActivity;->skin:Lcom/sourceandroid/Skin;

    invoke-virtual {v1, v3}, Lcom/sourceandroid/Skin;->below(F)Landroid/widget/LinearLayout$LayoutParams;

    move-result-object v1

    invoke-virtual {p1, v0, v1}, Landroid/widget/LinearLayout;->addView(Landroid/view/View;Landroid/view/ViewGroup$LayoutParams;)V"""


# The original L4D2 branch has already checked gameRunning() and loaded its
# settings. v6 is the activity, v5 its preferences. v7 is free until the old UI.
SETTINGS = """    :cond_0
    const-string v0, "settings"

    const/4 v4, 0x0

    invoke-virtual {v6, v0, v4}, Lcom/sourceandroid/LauncherActivity;->getSharedPreferences(Ljava/lang/String;I)Landroid/content/SharedPreferences;

    move-result-object v5"""
SHOW = """
    iget-object v7, v6, Lcom/sourceandroid/LauncherActivity;->skin:Lcom/sourceandroid/Skin;
    invoke-static {v6, v7, v5}, Lcom/sourceandroid/LanHub;->show(Landroid/app/Activity;Lcom/sourceandroid/Skin;Landroid/content/SharedPreferences;)Z
    move-result v7
    if-eqz v7, :sa_stock_coop
    return-void

    :sa_stock_coop"""


def launcher(text):
    if 'Lcom/sourceandroid/LanHub;' in text:
        raise ValueError('Duplicate LAN launcher hook')
    # Keep the original button, its listener, and the non-L4D2 branch unchanged.
    text = edit(text, "renderSession", [(ROW, ROW.replace('"局域网合作"', '"联机合作"'))])
    return edit(text, "coop", [(SETTINGS, SETTINGS + SHOW)])
