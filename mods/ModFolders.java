package com.sourceandroid;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.AtomicFile;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import com.sourceandroid.L4d2Addons.Addon;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** Overlay for the existing L4D2 manager. Never changes names or paths to represent categories. */
@SuppressWarnings("deprecation")
public final class ModFolders {
    private static final int BG = 0xff0b1012, CARD = 0xff172124, CHIP = 0xff253134;
    private static final int INK = 0xfff1f5ef, DIM = 0xffa7b9b9, LIME = 0xffc5da88, WARN = 0xffffb199;
    private static final String ALL = "*", LOOSE = "?";
    private static final Object LOCK = new Object();
    private static boolean working;
    private final Activity host;
    private final File content, user;
    private final AtomicFile file;
    private final Dialog screen;
    private final ListView list;
    private final LinearLayout footer, tools;
    private final TextView heading, summary;
    private final EditText search;
    private final List<Addon> scope = new ArrayList<>();
    private final Set<String> selection = new HashSet<>();
    private final List<Row> rows = new ArrayList<>();
    private List<Addon> items = Collections.emptyList();
    private ModTree tree;
    private byte[] revision;
    private String here = "";
    private boolean busy, refreshHost;

    private static int dp(Context c, int n) {
        return Math.round(c.getResources().getDisplayMetrics().density * n);
    }

    private static TextView label(Context c, String s, int size, int color) {
        TextView v = new TextView(c);
        v.setText(s);
        v.setTextSize(size);
        v.setTextColor(color);
        v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }

    private static void surface(View v, int color) {
        GradientDrawable box = new GradientDrawable();
        box.setColor(color);
        box.setCornerRadius(dp(v.getContext(), 12));
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff), box, null));
    }

    private static TextView button(Context c, String text, int bg, int ink, Runnable click) {
        TextView b = label(c, text, 14, ink);
        b.setGravity(Gravity.CENTER);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setMinHeight(dp(c, 46));
        b.setPadding(dp(c, 6), dp(c, 5), dp(c, 6), dp(c, 5));
        surface(b, bg);
        b.setOnClickListener(v -> click.run());
        return b;
    }

    public static void attach(LinearLayout parent, File content, File user, boolean wait,
                              List<Addon> workshop, List<Addon> local, Activity host) {
        if (content == null) return;
        TextView entry = button(host, wait ? "模组分类   ·   正在扫描…" : "模组分类     /     分组管理与批量开关     ›",
                wait ? CHIP : LIME, wait ? DIM : BG, () -> new ModFolders(host, content, user).show(workshop, local));
        entry.setEnabled(!wait);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        p.bottomMargin = dp(host, 12);
        parent.addView(entry, p);
    }

    private LinearLayout box(boolean vertical) {
        LinearLayout b = new LinearLayout(host);
        b.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        b.setGravity(Gravity.CENTER_VERTICAL);
        return b;
    }

    private void add(LinearLayout bar, String title, int bg, int ink, Runnable action) {
        TextView b = button(host, title, bg, ink, action);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1);
        p.setMargins(0, dp(host, 4), bar.getChildCount() == 0 ? 0 : dp(host, 2), dp(host, 4));
        if (bar.getChildCount() > 0) p.leftMargin = dp(host, 5);
        bar.addView(b, p);
    }

    private ModFolders(Activity a, File root, File profile) {
        host = a;
        content = root;
        user = profile;
        UUID id = UUID.nameUUIDFromBytes(root.getAbsolutePath().getBytes(StandardCharsets.UTF_8));
        file = new AtomicFile(new File(a.getNoBackupFilesDir(), "mods-" + id + ".bin"));
        screen = new Dialog(a, android.R.style.Theme_Material_NoActionBar) {
            @Override public void onBackPressed() { back(); }
        };
        LinearLayout page = box(true);
        page.setBackgroundColor(BG);
        int gap = dp(a, 12);
        page.setPadding(gap, dp(a, 6), gap, dp(a, 6));
        // The Android 16 edge-to-edge window can extend under both system bars.
        page.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(gap + insets.getSystemWindowInsetLeft(), dp(a, 6) + insets.getSystemWindowInsetTop(),
                    gap + insets.getSystemWindowInsetRight(), dp(a, 6) + insets.getSystemWindowInsetBottom());
            return insets;
        });
        LinearLayout top = box(false);
        TextView back = button(a, "‹ 返回", CHIP, INK, this::back);
        top.addView(back, dp(a, 70), WRAP_CONTENT);
        heading = label(a, "模组分类", 18, INK);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        heading.setPadding(gap, 0, 0, 0);
        heading.setSingleLine(true);
        heading.setEllipsize(android.text.TextUtils.TruncateAt.START);
        top.addView(heading, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
        top.addView(button(a, "导入分类", BG, LIME, this::loadMap));
        page.addView(top);
        search = new EditText(a);
        search.setSingleLine(true);
        search.setHint("搜索当前分类、模组名、作者或文件名");
        search.setHintTextColor(DIM);
        search.setTextColor(INK);
        search.setTextSize(14);
        search.setPadding(gap, 0, gap, 0);
        surface(search, CARD);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(MATCH_PARENT, dp(a, 44));
        p.topMargin = dp(a, 8);
        page.addView(search, p);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int i, int n, int after) {}
            public void onTextChanged(CharSequence s, int i, int n, int after) {}
            public void afterTextChanged(Editable s) {
                if (!busy && tree != null) { selection.clear(); render(); }
            }
        });
        tools = box(false);
        page.addView(tools);
        list = new ListView(a);
        list.setDivider(null);
        list.setDividerHeight(dp(a, 5));
        list.setAdapter(new BaseAdapter() {
            public int getCount() { return rows.size(); }
            public Row getItem(int i) { return rows.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View recycled, ViewGroup parent) { return getItem(i).view(); }
        });
        list.setOnItemClickListener((p1, v, i, rowId) -> {
            if (!busy) rows.get(i).open.run();
        });
        page.addView(list, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        summary = label(a, "", 13, DIM);
        summary.setMinHeight(dp(a, 34));
        page.addView(summary);
        footer = box(false);
        page.addView(footer);
        screen.setContentView(page);
        screen.setOnDismissListener(d -> {
            if (refreshHost && alive()) host.recreate();
        });
        screen.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }

    private boolean alive() { return !host.isFinishing() && !host.isDestroyed(); }

    private void show(List<Addon> workshop, List<Addon> local) {
        screen.show();
        screen.getWindow().setLayout(MATCH_PARENT, MATCH_PARENT);
        List<Addon> scan = new ArrayList<>(workshop);
        scan.addAll(local);
        reload(null, scan);
    }

    private void back() {
        if (busy) return;
        if (!selection.isEmpty()) { selection.clear(); render(); }
        else if (search.length() > 0) search.setText("");
        else if (here.isEmpty() || tree == null) screen.dismiss();
        else go(virtual() ? "" : tree.parent(here));
    }

    private void go(String id) {
        here = id;
        selection.clear();
        search.setText("");
        search.clearFocus();
        ((InputMethodManager)host.getSystemService(Context.INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(search.getWindowToken(), 0);
        render();
        list.setSelection(0);
    }

    private boolean virtual() { return ALL.equals(here) || LOOSE.equals(here); }

    private void alert(String title, String text) {
        new AlertDialog.Builder(host).setTitle(title).setMessage(text).setPositiveButton("知道了", null).show();
    }

    private void confirm(String title, String text, String ok, Runnable then) {
        new AlertDialog.Builder(host).setTitle(title).setMessage(text).setNegativeButton("取消", null)
                .setPositiveButton(ok, (d, i) -> then.run()).show();
    }

    private interface Job { Runnable run() throws IOException; }

    private void background(String status, Job job) {
        if (busy) return;
        synchronized (LOCK) {
            if (working) { alert("正在处理", "请稍后重新打开分类。"); return; }
            working = true;
        }
        busy = true;
        summary.setText(status);
        tools.removeAllViews();
        footer.removeAllViews();
        search.setEnabled(false);
        screen.setCancelable(false);
        new Thread(() -> {
            Runnable result;
            try {
                result = job.run();
            } catch (IOException | RuntimeException ex) {
                result = () -> {
                    String message = ex.getMessage() == null ? ex.toString() : ex.getMessage();
                    if (tree == null) screen.dismiss();
                    else render();
                    alert("操作未完成", message);
                };
            } finally {
                synchronized (LOCK) { working = false; }
            }
            Runnable done = result;
            host.runOnUiThread(() -> {
                if (!alive() || !screen.isShowing()) return;
                busy = false;
                search.setEnabled(true);
                screen.setCancelable(true);
                done.run();
            });
        }, "ModFolders").start();
    }

    private byte[] read() throws IOException {
        try {
            return file.readFully();
        } catch (FileNotFoundException ex) {
            if (file.getBaseFile().exists()) throw ex;
            return null;
        }
    }

    private void reload(String message, List<Addon> scan) {
        background("正在读取模组和分类…", () -> {
            byte[] bytes = read();
            ModTree loaded = bytes == null ? new ModTree() : ModTree.decode(bytes);
            List<Addon> found = scan == null ? L4d2Addons.listAll(content, user) : scan;
            return () -> {
                revision = bytes;
                tree = loaded;
                items = found;
                if (!here.isEmpty() && !virtual() && !tree.all().contains(here)) here = "";
                selection.clear();
                render();
                if (message != null) alert("请检查切换结果", message);
            };
        });
    }

    private interface Edit { String change(ModTree next); }

    private void change(Edit edit) {
        try {
            ModTree next = ModTree.decode(tree.encode());
            String dest = edit.change(next);
            save(next, dest);
        } catch (IOException | IllegalArgumentException e) {
            alert("无法修改分类", e.getMessage());
        }
    }

    private void save(ModTree next, String dest) {
        background("正在保存分类…", () -> {
            byte[] data = next.encode();
            if (!Arrays.equals(read(), revision)) throw new IOException("分类已在其他窗口更新，请返回后重开。");
            FileOutputStream out = file.startWrite();
            try {
                out.write(data);
                file.finishWrite(out);
            } catch (IOException | RuntimeException e) {
                file.failWrite(out);
                throw e;
            }
            if (!Arrays.equals(data, read())) throw new IOException("分类保存校验失败，请重新打开。");
            return () -> { tree = next; revision = data; go(dest); };
        });
    }

    private void loadMap() {
        if (busy || tree == null) return;
        File source = new File(L4d2Addons.addonsRoot(content).getParentFile(), "mod-folders.tsv");
        if (!source.isFile()) {
            alert("从文件导入分类", "把 UTF-8 格式的 mod-folders.tsv 放在 left4dead2 目录，每行用制表符分开文件名和分类路径，例如\n\nexample.vpk\t武器/近战/砍刀\n\n只更新匹配项的分类，保留启用状态。");
            return;
        }
        background("正在匹配分类…", () -> {
            Set<String> keys = new HashSet<>();
            for (Addon a : items) if (!keys.add(ModBatch.key(a))) throw new IOException("文件名重复，无法导入");
            byte[] bytes;
            try (FileInputStream input = new FileInputStream(source)) {
                long size = input.getChannel().size();
                if (size > 2097152) throw new IOException("分类文件超过 2 MB");
                bytes = new byte[(int)size];
                new DataInputStream(input).readFully(bytes);
            }
            String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            ModTransfer transfer = ModTransfer.parse(tree, text, keys);
            return () -> {
                render();
                String info = "更新 " + transfer.changed + " 个模组，跳过 " + transfer.skipped + " 个未安装项。\n"
                        + "合并后共 " + transfer.tree.all().size() + " 个分类。只修改归类，不移动文件。";
                if (transfer.changed == 0) alert("没有需要更新的分类", info);
                else confirm("导入分类", info, "合并", () -> save(transfer.tree, ""));
            };
        });
    }

    private final class Row {
        final String title, detail, mark;
        final boolean selected;
        final int accent;
        final Runnable open;
        Row(String title, String detail, String mark, int accent, boolean selected, Runnable open) {
            this.title = title;
            this.detail = detail;
            this.mark = mark;
            this.selected = selected;
            this.accent = accent;
            this.open = open;
        }
        View view() {
            LinearLayout row = box(false);
            surface(row, selected ? 0xff32432e : CARD);
            int gap = dp(host, 12);
            row.setPadding(gap, dp(host, 10), gap, dp(host, 10));
            LinearLayout left = box(true);
            TextView main = label(host, title, 16, INK);
            main.setMaxLines(2);
            main.setEllipsize(android.text.TextUtils.TruncateAt.END);
            main.setTypeface(Typeface.DEFAULT_BOLD);
            left.addView(main);
            TextView caption = label(host, detail, 12, DIM);
            caption.setPadding(0, dp(host, 3), 0, 0);
            left.addView(caption);
            row.addView(left, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
            TextView trail = label(host, mark, 14, accent);
            trail.setPadding(gap, 0, 0, 0);
            row.addView(trail);
            return row;
        }
    }

    private boolean contains(String id, Addon a) {
        String folder = tree.folder(ModBatch.key(a));
        if (LOOSE.equals(id)) return folder.isEmpty();
        return ALL.equals(id) || tree.under(folder, id);
    }

    private void folderRow(String id, String name, String hint) {
        int count = 0, on = 0;
        for (Addon a : items) if (contains(id, a)) {
            count++;
            if (a.enabled) on++;
        }
        rows.add(new Row(name, hint, on + " / " + count + " 已启用  ›",
                on == 0 ? DIM : LIME, false, () -> go(id)));
    }

    private void render() {
        rows.clear();
        scope.clear();
        String query = search.getText().toString().trim().toLowerCase(Locale.ROOT);
        heading.setText(here.isEmpty() ? "模组分类" : ALL.equals(here) ? "全部模组"
                : LOOSE.equals(here) ? "未分类" : tree.path(here).replace("/", " › "));
        tools.removeAllViews();
        if (!virtual()) {
            add(tools, here.isEmpty() ? "＋ 新建分类" : "＋ 子分类", CHIP, LIME, () -> nameDialog(false));
            if (!here.isEmpty()) {
                add(tools, "改名", CHIP, INK, () -> nameDialog(true));
                add(tools, "改上级", CHIP, INK, () -> choose(true));
                add(tools, "删除", CHIP, WARN, this::remove);
            } else {
                add(tools, "刷新", CHIP, INK, () -> reload(null, null));
            }
            if (query.isEmpty()) {
                if (here.isEmpty()) {
                    folderRow(ALL, "全部模组", "列表模式 · 点选多个模组进行归类");
                    folderRow(LOOSE, "未分类", "新装模组会出现在这里");
                }
                for (String id : tree.children(here)) {
                    int n = tree.children(id).size();
                    folderRow(id, tree.name(id), n > 0 ? n + " 个子分类" : "查看模组");
                }
            }
        }
        for (Addon a : items) {
            if (!contains(here, a)) continue;
            String key = ModBatch.key(a), folder = tree.folder(key);
            String title = a.title();
            if (title == null || title.isEmpty()) title = a.entryName;
            String path = folder.isEmpty() ? "未分类" : tree.path(folder);
            if (!query.isEmpty() && !(title + "\n" + key + "\n" + path + "\n" + a.author())
                    .toLowerCase(Locale.ROOT).contains(query)) continue;
            scope.add(a);
            if (query.isEmpty() && !virtual() && (here.isEmpty() || !folder.equals(here))) continue;
            boolean chosen = selection.contains(key);
            String state = a.conflict ? "有冲突" : a.enabled ? "已启用" : "已禁用";
            String detail = (a.entryName.equals(title) ? "" : a.entryName + "\n") + path;
            rows.add(new Row(title, detail, state + (chosen ? "  ☑" : "  ☐"),
                    a.conflict ? WARN : chosen || a.enabled ? LIME : DIM, chosen, () -> {
                        if (!selection.add(key)) selection.remove(key);
                        render();
                    }));
        }
        if (rows.isEmpty()) rows.add(new Row(query.isEmpty() ? "暂无模组" : "未找到匹配项",
                "在「全部模组」中勾选文件，再点「归类」。", "", DIM, false, () -> {}));
        ((BaseAdapter)list.getAdapter()).notifyDataSetChanged();
        updateActions();
    }

    private void updateActions() {
        footer.removeAllViews();
        int on = 0;
        for (Addon a : scope) if (a.enabled) on++;
        boolean picked = !selection.isEmpty();
        boolean filtered = search.length() != 0;
        String range = filtered ? "匹配" : virtual() ? "列表" : "本组含子分类";
        summary.setText(picked ? "已选 " + selection.size() + " 项  ·  仅处理选中项"
                : range + " " + scope.size() + " 项  ·  已启用 " + on + "  ·  已禁用 " + (scope.size() - on));
        if (scope.isEmpty()) return;
        add(footer, picked ? "清除选择" : "全选", CHIP, INK, () -> {
            if (picked) selection.clear();
            else for (Addon a : scope) selection.add(ModBatch.key(a));
            render();
        });
        if (picked) add(footer, "归类", CHIP, INK, () -> choose(false));
        String prefix = picked ? "" : filtered ? "匹配" : virtual() ? "全部" : "整组";
        add(footer, prefix + "启用", LIME, BG, () -> preview(true));
        add(footer, prefix + "禁用", CHIP, WARN, () -> preview(false));
    }

    private void nameDialog(boolean rename) {
        EditText name = new EditText(host);
        name.setSingleLine(true);
        name.setHint("分类名称");
        if (rename) name.setText(tree.name(here));
        name.selectAll();
        String title = rename ? "重命名" : here.isEmpty() ? "新建分类" : "新建子分类";
        new AlertDialog.Builder(host).setTitle(title).setView(name).setNegativeButton("取消", null)
                .setPositiveButton("保存", (d, i) -> change(next -> {
                    if (!rename) return next.create(here, name.getText().toString());
                    next.rename(here, name.getText().toString());
                    return here;
                })).show();
    }

    private void choose(boolean moving) {
        List<String> ids = new ArrayList<>(), labels = new ArrayList<>();
        ids.add("");
        labels.add(moving ? "移到顶层" : "移出分类");
        for (String id : tree.all()) {
            if (moving && tree.under(id, here)) continue;
            ids.add(id);
            labels.add(tree.path(id));
        }
        String title = moving ? "选择上级分类" : "将 " + selection.size() + " 项归入";
        new AlertDialog.Builder(host).setTitle(title).setNegativeButton("取消", null)
                .setItems(labels.toArray(new String[0]), (d, i) -> change(next -> {
                    String dest = ids.get(i);
                    if (moving) { next.move(here, dest); return here; }
                    for (String key : selection) next.assign(key, dest);
                    return dest.isEmpty() ? LOOSE : dest;
                })).show();
    }

    private void remove() {
        confirm("删除「" + tree.name(here) + "」？", "子分类和直属模组会移到上一级，保留所有文件和启用状态。",
                "删除分类", () -> change(next -> {
                    String up = next.parent(here);
                    next.delete(here);
                    return up;
                }));
    }

    private String conflict(List<Addon> targets) {
        Set<String> added = new HashSet<>(), enabled = new HashSet<>();
        Map<String, String> maps = new HashMap<>();
        for (Addon a : targets) added.add(ModBatch.key(a));
        for (Addon a : items) {
            String key = ModBatch.key(a);
            if (!a.enabled && !added.contains(key)) continue;
            enabled.add(key);
            for (String map : a.maps) {
                String other = maps.put(map.toLowerCase(Locale.ROOT), key);
                if (other != null && !other.equals(key) && (added.contains(key) || added.contains(other)))
                    return other + " 与 " + key + " 包含同名地图 " + map;
            }
        }
        String version = ModTransfer.mixedVersions(tree, enabled, added);
        return version.isEmpty() ? "" : version + " 将同时启用多个版本。请先禁用旧版，再单独启用目标版本。";
    }

    private void preview(boolean enable) {
        List<Addon> changed = new ArrayList<>();
        StringBuilder names = new StringBuilder();
        for (Addon a : scope) {
            if (!selection.isEmpty() && !selection.contains(ModBatch.key(a))) continue;
            if (a.enabled == enable) continue;
            if (a.conflict) { alert("有同名文件", a.entryName); return; }
            changed.add(a);
            names.append("\n").append(a.entryName);
        }
        if (changed.isEmpty()) { alert("无需切换", "所选模组已经处于目标状态。"); return; }
        if (enable) {
            String issue = conflict(changed);
            if (!issue.isEmpty()) { alert("请分开启用", issue); return; }
        }
        String verb = enable ? "启用" : "禁用";
        confirm(verb + " " + changed.size() + " 个模组？",
                "仅移动下列模组和配套文件到 " + (enable ? "addons" : "addons_disabled")
                        + "，同步启用清单。下次启动游戏生效。\n" + names, verb, () -> {
            refreshHost = true;
            background("正在切换 " + changed.size() + " 项，请勿退出…", () -> {
                ActivityManager am = (ActivityManager)host.getSystemService(Context.ACTIVITY_SERVICE);
                List<ActivityManager.RunningAppProcessInfo> procs = am.getRunningAppProcesses();
                if (procs == null) throw new IOException("暂时无法确认游戏状态，请稍后再试。");
                for (ActivityManager.RunningAppProcessInfo p : procs)
                    if ((host.getPackageName() + ":game").equals(p.processName))
                        throw new IOException("请先完全退出游戏再切换模组。");
                try {
                    List<Addon> verified = ModBatch.apply(content, user, changed, enable);
                    return () -> reload(null, verified);
                } catch (IOException | RuntimeException ex) {
                    return () -> reload(ex.toString(), null);
                }
            });
        });
    }
}
