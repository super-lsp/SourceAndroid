package com.sourceandroid;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.text.InputType;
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
    // Keep partial status distinct from the green enabled state and the theme accent.
    private static final int PARTIAL_YELLOW = 0xFFFFDD00;
    private final Skin skin;
    private final AtomicFile notesFile, timesFile;
    private ModTimes times;
    private ModNotes notes;
    private byte[] notesRevision;
    private boolean managing;
    private final Set<String> selectedFolders = new LinkedHashSet<>();
    private static final Set<Activity> expanded = Collections.newSetFromMap(new WeakHashMap<>());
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

    public static LinearLayout attach(LinearLayout parent, File content, File user, boolean wait,
                                      List<Addon> workshop, List<Addon> local, Activity host,
                                      Skin skin, String query) {
        if (content == null) return parent;
        Button entry = skin.primary(wait ? "正在扫描…" : "模组分类",
                () -> new ModFolders(host, content, user, skin).show(workshop, local));
        entry.setEnabled(!wait);
        parent.addView(entry, MATCH_PARENT, WRAP_CONTENT);
        if (local.isEmpty()) return parent;
        LinearLayout section = new LinearLayout(host);
        section.setOrientation(LinearLayout.VERTICAL);
        boolean searching = query != null && !query.trim().isEmpty();
        section.setVisibility(searching || expanded.contains(host) ? View.VISIBLE : View.GONE);
        if (!searching) {
            Button toggle = skin.secondary("", () -> {});
            Runnable update = () -> toggle.setText("本地附加内容  ·  " + local.size()
                    + (section.getVisibility() == View.VISIBLE ? "    收起  ▴" : "    展开  ▾"));
            update.run();
            toggle.setOnClickListener(v -> {
                if (expanded.add(host)) section.setVisibility(View.VISIBLE);
                else { expanded.remove(host); section.setVisibility(View.GONE); }
                update.run();
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
            p.topMargin = dp(host, 8);
            parent.addView(toggle, p);
        }
        parent.addView(section, MATCH_PARENT, WRAP_CONTENT);
        return section;
    }

    private LinearLayout box(boolean vertical) {
        LinearLayout b = new LinearLayout(host);
        b.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        b.setGravity(Gravity.CENTER_VERTICAL);
        return b;
    }

    private void add(LinearLayout bar, String title, boolean primary, Runnable action) {
        Button b = primary ? skin.primary(title, action) : skin.secondary(title, action);
        b.setTextSize(16);
        b.setPadding(dp(host, 2), dp(host, 4), dp(host, 2), dp(host, 4));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1);
        p.setMargins(bar.getChildCount() == 0 ? 0 : dp(host, 6), dp(host, 6), 0, dp(host, 6));
        bar.addView(b, p);
    }

    private ModFolders(Activity a, File root, File profile, Skin style) {
        host = a;
        skin = style;
        content = root;
        user = profile;
        UUID id = UUID.nameUUIDFromBytes(root.getAbsolutePath().getBytes(StandardCharsets.UTF_8));
        file = new AtomicFile(new File(a.getNoBackupFilesDir(), "mods-" + id + ".bin"));
        timesFile = new AtomicFile(new File(a.getNoBackupFilesDir(), "mod-times-" + id + ".bin"));
        notesFile = new AtomicFile(new File(a.getNoBackupFilesDir(), "mod-notes-" + id + ".bin"));
        screen = new Dialog(a, android.R.style.Theme_Material_NoActionBar) {
            @Override public void onBackPressed() { back(); }
        };
        LinearLayout page = box(true);
        page.setBackgroundColor(skin.BG);
        int gap = dp(a, 16);
        page.setPadding(gap, dp(a, 6), gap, dp(a, 6));
        // The Android 16 edge-to-edge window can extend under both system bars.
        page.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(gap + insets.getSystemWindowInsetLeft(), dp(a, 6) + insets.getSystemWindowInsetTop(),
                    gap + insets.getSystemWindowInsetRight(), dp(a, 6) + insets.getSystemWindowInsetBottom());
            return insets;
        });
        LinearLayout top = box(false);
        top.addView(skin.link("‹ 返回", this::back));
        heading = skin.text("模组分类", 20, Skin.TEXT);
        heading.setTypeface(Skin.HEAD);
        heading.setPadding(gap, 0, gap, 0);
        heading.setSingleLine(true);
        heading.setEllipsize(android.text.TextUtils.TruncateAt.START);
        top.addView(heading, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
        top.addView(skin.link("更多", this::more));
        top.setMinimumHeight(dp(a, 48));
        page.addView(top);
        search = skin.input("搜索名称、备注、文件名或分类", InputType.TYPE_CLASS_TEXT);
        page.addView(search, MATCH_PARENT, WRAP_CONTENT);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int i, int n, int after) {}
            public void onTextChanged(CharSequence s, int i, int n, int after) {}
            public void afterTextChanged(Editable s) {
                if (!busy && tree != null) { exitSelection(); render(); }
            }
        });
        tools = box(false);
        page.addView(tools);
        list = new ListView(a);
        list.setDivider(null);
        list.setDividerHeight(dp(a, 1));
        list.setAdapter(new BaseAdapter() {
            public int getCount() { return rows.size(); }
            public Row getItem(int i) { return rows.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View recycled, ViewGroup parent) { return getItem(i).view(); }
        });
        page.addView(list, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        summary = skin.text("", 13, Skin.MUTED);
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

    private void exitSelection() {
        managing = false;
        selectedFolders.clear();
        selection.clear();
    }

    private void back() {
        if (busy) return;
        if (managing) { exitSelection(); render(); }
        else if (search.length() > 0) search.setText("");
        else if (here.isEmpty() || tree == null) screen.dismiss();
        else go(virtual() ? "" : tree.parent(here));
    }

    private void go(String id) {
        here = id;
        exitSelection();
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
        AlertDialog dialog = new AlertDialog.Builder(host).setTitle(title).setMessage(text)
                .setNegativeButton("取消", null).setPositiveButton(ok, (d, i) -> then.run()).show();
        if ("彻底删除".equals(ok) || "永久删除".equals(ok))
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(Skin.ERROR);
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

    private static byte[] read(AtomicFile file) throws IOException {
        try {
            return file.readFully();
        } catch (FileNotFoundException ex) {
            if (file.getBaseFile().exists()) throw ex;
            return null;
        }
    }

    // Called only on the worker, with a complete list. A damaged time index must not
    // block access to the original folders or be replaced with fabricated dates.
    private ModTimes observeTimes(ModTree folders, List<Addon> all) {
        try {
            byte[] original = read(timesFile);
            ModTimes next = ModTimes.decode(original);
            next.observe(folders, all, System.currentTimeMillis());
            byte[] data = next.encode();
            if (!Arrays.equals(original, data)) write(timesFile, original, data);
            return next;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static String date(long value) {
        return value <= 0 ? "未知" : android.text.format.DateFormat.format("yyyy-MM-dd HH:mm", value).toString();
    }

    private void reload(String message, List<Addon> scan) {
        reload(message, scan, null);
    }

    private void reload(String message, List<Addon> scan, Runnable after) {
        background("正在读取模组和分类…", () -> {
            byte[] bytes = read(file);
            ModNotes loadedNotes;
            byte[] meta;
            try {
                meta = read(notesFile);
                loadedNotes = meta == null ? new ModNotes() : ModNotes.decode(meta);
            } catch (IOException | RuntimeException e) {
                loadedNotes = null;
                meta = null;
            }
            final ModNotes labels = loadedNotes;
            final byte[] raw = meta;
            ModTree loaded = bytes == null ? new ModTree() : ModTree.decode(bytes);
            List<Addon> found = scan == null ? L4d2Addons.listAll(content, user) : scan;
            ModTimes dates = observeTimes(loaded, found);
            return () -> {
                revision = bytes;
                tree = loaded;
                notesRevision = raw;
                notes = labels;
                if (labels == null) alert("无法读取备注", "已暂停编辑以保留原文件，其他操作仍可用。");
                times = dates;
                items = found;
                if (!here.isEmpty() && !virtual() && !tree.all().contains(here)) here = "";
                exitSelection();
                render();
                if (message != null) alert("请检查切换结果", message);
                else if (after != null) after.run();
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

    private static void write(AtomicFile file, byte[] expected, byte[] data) throws IOException {
        if (!Arrays.equals(read(file), expected)) throw new IOException("内容已变更，请刷新后重试。");
        FileOutputStream out = file.startWrite();
        try {
            out.write(data);
            file.finishWrite(out);
        } catch (IOException | RuntimeException e) {
            file.failWrite(out);
            throw e;
        }
        if (!Arrays.equals(data, read(file))) throw new IOException("保存校验失败，请重新打开。");
    }

    private void save(ModTree next, String dest) {
        background("正在保存分类…", () -> {
            byte[] data = next.encode();
            write(file, revision, data);
            ModTimes dates = observeTimes(next, items);
            return () -> { tree = next; revision = data; times = dates; go(dest); };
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
        final int accent;
        final boolean checked;
        final Runnable open, hold;
        Row(String title, String detail, String mark, int accent, boolean checked, Runnable open, Runnable hold) {
            this.checked = checked;
            this.title = title;
            this.detail = detail;
            this.mark = mark;
            this.accent = accent;
            this.open = open;
            this.hold = hold;
        }
        View view() {
            View control = null;
            // Selection is independent from the mod's installed state.
            LinearLayout indicators = box(false);
            if (!mark.isEmpty()) {
                TextView status = skin.text(mark, 15, accent);
                status.setTypeface(Skin.HEAD);
                status.setSingleLine(true);
                status.setPadding(dp(host, 6), 0, managing ? dp(host, 12) : 0, 0);
                indicators.addView(status, WRAP_CONTENT, WRAP_CONTENT);
                control = indicators;
            }
            if (managing && hold != null) {
                CheckBox check = new CheckBox(host);
                check.setChecked(checked);
                check.setClickable(false);
                check.setFocusable(false);
                check.setButtonTintList(android.content.res.ColorStateList.valueOf(checked ? Skin.TEXT : Skin.MUTED));
                check.setScaleX(1.35f);
                check.setScaleY(1.35f);
                check.setMinWidth(dp(host, 40));
                check.setMinHeight(dp(host, 40));
                indicators.addView(check, WRAP_CONTENT, WRAP_CONTENT);
                control = indicators;
            }
            LinearLayout row = skin.row(title, detail, control, () -> { if (!busy) open.run(); });
            if (hold != null) row.setOnLongClickListener(v -> {
                if (!busy) hold.run();
                return true;
            });
            return row;
        }
    }

    private String alias(String key) { return notes == null ? "" : notes.alias(key); }
    private String note(String key) { return notes == null ? "" : notes.note(key); }

    private String title(Addon a) {
        String name = alias(ModBatch.key(a));
        if (name.isEmpty()) name = a.title();
        return name == null || name.isEmpty() ? a.entryName : name;
    }

    private void toggle(String key) {
        if (!selection.add(key)) selection.remove(key);
        if (selection.isEmpty()) exitSelection();
        render();
    }

    private void openMod(Addon a) {
        String key = ModBatch.key(a);
        if (managing) { toggle(key); return; }
        String details = a.entryName + "\n" + tree.path(tree.folder(key)) + "\n"
                + (a.enabled ? "已启用" : "已禁用") + "  ·  " + sizeOf(a.size);
        if (times == null) details += "\n时间记录不可用，请检查存储后刷新。";
        else {
            details += "\n\n添加时间  " + date(times.added(key))
                    + "\n更新时间  " + date(times.updated(key));
            if (times.modified(key) > 0) details += "\n文件修改  " + date(times.modified(key));
            details += "\n添加和更新按本机首次发现及检测到变化的时间记录。";
        }
        String original = a.title();
        if (original != null && !original.equals(title(a)) && !original.equals(a.entryName))
            details += "\n原名  " + original;
        if (!note(key).isEmpty()) details += "\n\n" + note(key);
        new AlertDialog.Builder(host).setTitle(title(a)).setMessage(details)
                .setNegativeButton("关闭", null)
                .setPositiveButton("编辑名称和备注", (d, i) -> editNotes(a)).show();
    }

    private void editNotes(Addon a) {
        if (notes == null) { alert("无法编辑", "读取备注失败，请先检查存储并刷新。"); return; }
        String key = ModBatch.key(a);
        LinearLayout form = box(true);
        int pad = dp(host, 20);
        form.setPadding(pad, pad, pad, 0);
        form.addView(skin.text(a.entryName, 12, Skin.MUTED));
        EditText name = skin.input("留空恢复原名", InputType.TYPE_CLASS_TEXT);
        name.setText(alias(key));
        EditText body = skin.input("可选，最多 1000 字", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        body.setSingleLine(false);
        body.setMinLines(2);
        body.setMaxLines(5);
        body.setGravity(Gravity.TOP | Gravity.START);
        body.setText(note(key));
        for (EditText field : new EditText[]{name, body}) {
            TextView label = skin.text(field == name ? "自定义名称" : "备注", 13, skin.accent);
            label.setPadding(0, dp(host, 12), 0, dp(host, 6));
            form.addView(label);
            form.addView(field, MATCH_PARENT, WRAP_CONTENT);
        }
        ScrollView scroll = new ScrollView(host);
        scroll.addView(form);
        AlertDialog dialog = new AlertDialog.Builder(host).setTitle("名称和备注").setView(scroll)
                .setNegativeButton("取消", null).setNeutralButton("清空", null).setPositiveButton("保存", null).show();
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            name.setText("");
            body.setText("");
        });
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            try {
                ModNotes next = ModNotes.decode(notes.encode());
                next.set(key, name.getText().toString(), body.getText().toString());
                dialog.dismiss();
                background("正在保存备注…", () -> {
                    byte[] data = next.encode();
                    write(notesFile, notesRevision, data);
                    return () -> { notes = next; notesRevision = data; exitSelection(); render(); };
                });
            } catch (IOException | IllegalArgumentException e) {
                alert("无法保存", e.getMessage());
            }
        });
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
        String symbol = count == 0 ? "" : on == 0 ? "○ " : on == count ? "● " : "◐ ";
        int color = on == 0 ? Skin.MUTED : on == count ? Skin.OK : PARTIAL_YELLOW;
        String countLabel = count == 0 ? "空分类" : symbol + on + " / " + count;
        String detail = count == 0 ? "暂无模组" : on == 0 ? "全部禁用" : on == count ? "全部启用" : "部分启用";
        String sub = managing ? detail : hint;
        if (!ALL.equals(id) && !LOOSE.equals(id)) {
            long created = times == null ? 0 : times.created(id);
            if (managing || created > 0) sub += "\n创建时间  " + date(created);
        }
        rows.add(new Row(name, sub, countLabel, color, selectedFolders.contains(id),
                () -> { if (managing) toggleFolder(id); else go(id); }, () -> toggleFolder(id)));
    }

    private void toggleFolder(String id) {
        if (ALL.equals(id) || LOOSE.equals(id)) {
            go(id);
            if (scope.isEmpty()) return;
        } else if (!selectedFolders.add(id)) {
            selectedFolders.remove(id);
            if (selectedFolders.isEmpty()) { exitSelection(); render(); return; }
        }
        managing = true;
        render();
    }

    private void more() {
        if (busy || tree == null) return;
        new AlertDialog.Builder(host).setTitle("模组分类")
                .setItems(new String[]{"导入分类", "刷新", "回收站"}, (d, i) -> {
                    if (i == 0) loadMap();
                    else if (i == 1) reload(null, null);
                    else trash();
                }).setNegativeButton("取消", null).show();
    }

    private void render() {
        rows.clear();
        scope.clear();
        String query = search.getText().toString().trim().toLowerCase(Locale.ROOT);
        heading.setText(here.isEmpty() ? "模组分类" : ALL.equals(here) ? "全部模组"
                : LOOSE.equals(here) ? "未分类" : tree.path(here).replace("/", " › "));
        tools.removeAllViews();
        if (!managing) {
            if (!virtual()) add(tools, here.isEmpty() ? "新建分类" : "新建子分类", false, () -> nameDialog(false));
            add(tools, "冲突检查", false, () -> checkResources(Collections.emptyList(), null));
        }
        boolean onlyGroups = !selectedFolders.isEmpty();
        if (!virtual() && query.isEmpty() && (!managing || onlyGroups)) {
            if (here.isEmpty() && !managing) {
                folderRow(ALL, "全部模组", "点按看详情，长按多选");
                folderRow(LOOSE, "未分类", "新安装的模组");
            }
            for (String id : tree.children(here)) {
                int n = tree.children(id).size();
                folderRow(id, tree.name(id), n > 0 ? n + " 个子分类" : "长按管理分类");
            }
        }
        for (Addon a : items) {
            if (!contains(here, a)) continue;
            String key = ModBatch.key(a), folder = tree.folder(key), name = title(a);
            String path = folder.isEmpty() ? "未分类" : tree.path(folder);
            if (!query.isEmpty() && !(name + "\n" + key + "\n" + path + "\n" + a.author()
                    + "\n" + a.title() + "\n" + note(key)).toLowerCase(Locale.ROOT).contains(query)) continue;
            if (onlyGroups) {
                for (String id : selectedFolders) {
                    if (tree.under(folder, id)) { scope.add(a); break; }
                }
                continue;
            }
            // Multi-select on files never silently includes collapsed children.
            if (managing && query.isEmpty() && !virtual() && !folder.equals(here)) continue;
            scope.add(a);
            if (query.isEmpty() && !virtual() && (here.isEmpty() || !folder.equals(here))) continue;
            boolean chosen = selection.contains(key);
            String state = a.conflict ? "重名" : a.enabled ? "● 已启用" : "○ 已禁用";
            String detail = (a.entryName.equals(name) ? "" : a.entryName + "\n") + path;
            String memo = note(key).replace('\n', ' ');
            if (!memo.isEmpty()) detail += "\n" + (memo.length() > 80 ? memo.substring(0, 80) + "…" : memo);
            rows.add(new Row(name, detail, state,
                    a.conflict ? Skin.ERROR : a.enabled ? Skin.OK : Skin.MUTED, chosen,
                    () -> openMod(a), () -> { managing = true; toggle(key); }));
        }
        if (rows.isEmpty()) rows.add(new Row(query.isEmpty() ? "暂无模组" : "未找到匹配项",
                "在「全部模组」长按模组，再点「归类」。", "", Skin.MUTED, false, () -> {}, null));
        ((BaseAdapter)list.getAdapter()).notifyDataSetChanged();
        updateActions();
    }

    private void updateActions() {
        footer.removeAllViews();
        int on = 0;
        for (Addon a : scope) if (a.enabled) on++;
        footer.setVisibility(managing ? View.VISIBLE : View.GONE);
        if (!managing) {
            summary.setText(scope.size() + " 项  ·  已启用 " + on + "  ·  长按分类或模组进行管理");
            return;
        }
        List<String> groups = new ArrayList<>(selectedFolders);
        boolean onlyGroups = !groups.isEmpty();
        List<Addon> selected = new ArrayList<>();
        for (Addon a : scope) if (onlyGroups || selection.contains(ModBatch.key(a))) selected.add(a);
        summary.setText(onlyGroups ? "已选 " + groups.size() + " 个分类  ·  含下级共 " + selected.size() + " 个模组"
                : "已选 " + selected.size() + " / " + scope.size() + " 个模组");
        add(tools, "取消", false, () -> { exitSelection(); render(); });
        add(tools, "全选", false, () -> {
            if (onlyGroups) selectedFolders.addAll(tree.children(here));
            else for (Addon a : scope) selection.add(ModBatch.key(a));
            render();
        });
        if (groups.size() == 1) add(tools, "改名", false, () -> { go(groups.get(0)); nameDialog(true); });
        if (!onlyGroups && selected.size() == 1) add(tools, "编辑", false, () -> editNotes(selected.get(0)));
        if (!onlyGroups && selected.isEmpty()) return;
        add(footer, onlyGroups ? "改上级" : "归类", false, () -> choose(onlyGroups));
        if (!selected.isEmpty()) {
            add(footer, "启用", true, () -> preview(true, selected));
            add(footer, "禁用", false, () -> preview(false, selected));
        }
        add(footer, "删除", false, () -> remove(groups, selected));
        ((Button)footer.getChildAt(footer.getChildCount() - 1)).setTextColor(Skin.ERROR);
    }

    private void nameDialog(boolean rename) {
        EditText name = skin.input("分类名称", InputType.TYPE_CLASS_TEXT);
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
            boolean skip = false;
            if (moving) for (String chosen : selectedFolders)
                if (tree.under(id, chosen)) { skip = true; break; }
            if (skip) continue;
            ids.add(id);
            labels.add(tree.path(id));
        }
        String title = moving ? "选择上级分类" : "将 " + selection.size() + " 项归入";
        new AlertDialog.Builder(host).setTitle(title).setNegativeButton("取消", null)
                .setItems(labels.toArray(new String[0]), (d, i) -> change(next -> {
                    String dest = ids.get(i);
                    if (moving) {
                        for (String chosen : selectedFolders) next.move(chosen, dest);
                        return dest;
                    }
                    for (String key : selection) next.assign(key, dest);
                    return dest.isEmpty() ? LOOSE : dest;
                })).show();
    }

    private String sizeOf(long bytes) {
        return android.text.format.Formatter.formatFileSize(host, bytes);
    }

    private void remove(List<String> groups, List<Addon> files) {
        remove(groups, files, null);
    }

    private void remove(List<String> groups, List<Addon> files, Runnable after) {
        boolean onlyGroups = !groups.isEmpty();
        String path = onlyGroups ? (groups.size() == 1 ? tree.path(groups.get(0)) : groups.size() + " 个分类")
                : (files.size() == 1 ? files.get(0).entryName : files.size() + " 个模组");
        List<String> paths = new ArrayList<>();
        for (String id : groups) paths.add(tree.path(id));
        String range = onlyGroups ? String.join("\n", paths) : "已选模组";
        LinearLayout panel = box(true);
        int inset = dp(host, 18);
        panel.setPadding(inset, inset, inset, 0);
        LinearLayout actions = box(false);
        AlertDialog dialog = new AlertDialog.Builder(host).setTitle(path).setView(panel)
                .setNegativeButton("取消", null).create();
        if (onlyGroups) panel.addView(skin.secondary("只删除分类", () -> {
            dialog.dismiss();
            confirm("只删除分类", range + "\n直属模组和子分类移到上一级。保留所有文件和启用状态。",
                    "删除分类", () -> change(next -> {
                        for (String id : groups) next.delete(id);
                        return here;
                    }));
        }), MATCH_PARENT, WRAP_CONTENT);
        TextView label = skin.text(onlyGroups ? "同时移除所有子分类和模组文件" : "仅移除所选模组及配套文件，保留分类",
                14, Skin.MUTED);
        label.setPadding(0, inset, 0, dp(host, 4));
        panel.addView(label);
        add(actions, "移入回收站", false, () -> { dialog.dismiss(); previewTrash(groups, files, path, range, false, after); });
        add(actions, "彻底删除", false, () -> { dialog.dismiss(); previewTrash(groups, files, path, range, true, after); });
        ((Button)actions.getChildAt(1)).setTextColor(Skin.ERROR);
        panel.addView(actions, MATCH_PARENT, WRAP_CONTENT);
        dialog.show();
    }

    private void previewTrash(List<String> groups, List<Addon> files, String path, String range, boolean permanent, Runnable after) {
        List<String> keys = new ArrayList<>();
        StringBuilder names = new StringBuilder();
        long bytes = 0;
        for (Addon a : files) {
            if (a.conflict) { alert("请先处理同名文件", a.entryName); return; }
            keys.add(ModBatch.key(a));
            bytes += a.size;
            for (File f : a.members) names.append("\n").append(f.getName());
        }
        String action = permanent ? "彻底删除" : "移入回收站";
        String warning = permanent ? "确认后无法恢复。请核对下列文件。"
                : "移入后游戏不再加载这些文件。可从「更多 → 回收站」还原，暂不释放空间。";
        String scopeLabel = groups.isEmpty() ? "仅所选 " : "含全部子分类和 ";
        confirm(action + "「" + path + "」？", range + "\n" + scopeLabel + files.size()
                + " 个模组，共 " + sizeOf(bytes) + "。" + warning + "\n" + names,
                action, () -> mutate("正在" + action + "…", () -> {
                    ModTree next = ModTree.decode(tree.encode());
                    byte[] saved = ModRecovery.take(next, groups, keys);
                    byte[] data = next.encode();
                    if (!Arrays.equals(read(file), revision)) throw new IOException("分类已更改，请刷新。");
                    ModTrash.Bin bin = ModTrash.put(content, user, files, path, saved);
                    try {
                        write(file, revision, data);
                    } catch (IOException | RuntimeException e) {
                        ModTrash.restore(content, user, bin);
                        throw e;
                    }
                    // Use the verified, isolated file set even for immediate removal.
                    if (permanent) ModTrash.purge(content, bin);
                    return null;
                }, after));
    }

    private void trash() {
        background("正在读取回收站…", () -> {
            List<ModTrash.Bin> bins = ModTrash.list(content);
            return () -> {
                render();
                if (bins.isEmpty()) { alert("回收站", "回收站为空。"); return; }
                String[] labels = new String[bins.size()];
                for (int i = 0; i < labels.length; i++) {
                    ModTrash.Bin b = bins.get(i);
                    labels[i] = b.path + "\n" + b.count + " 项  ·  " + sizeOf(b.size) + "  ·  "
                            + android.text.format.DateFormat.format("MM-dd HH:mm", b.created);
                }
                new AlertDialog.Builder(host).setTitle("回收站")
                        .setItems(labels, (d, i) -> showBin(bins.get(i)))
                        .setNegativeButton("关闭", null).show();
            };
        });
    }

    private void showBin(ModTrash.Bin bin) {
        String info = bin.count + " 个模组  ·  " + sizeOf(bin.size) + "\n\n" + String.join("\n", bin.keys);
        new AlertDialog.Builder(host).setTitle(bin.path).setMessage(info).setNegativeButton("取消", null)
                .setPositiveButton("恢复", (d, i) -> mutate("正在恢复分类和模组…", () -> {
                    ModTree next = ModTree.decode(tree.encode());
                    ModRecovery.restore(next, bin.metadata, bin.keys);
                    byte[] data = next.encode();
                    write(file, revision, data);
                    try {
                        ModTrash.restore(content, user, bin);
                    } catch (IOException | RuntimeException e) {
                        write(file, data, tree.encode());
                        throw e;
                    }
                    return null;
                }))
                .setNeutralButton("永久删除", (d, i) -> confirm("永久删除「" + bin.path + "」？",
                        "将从手机永久删除下列回收站内容，无法撤销。\n" + info, "永久删除",
                        () -> mutate("正在永久删除…", () -> {
                            ModTrash.purge(content, bin);
                            return null;
                        }))).show();
    }

    private interface Mutation { List<Addon> apply() throws IOException; }

    private void mutate(String status, Mutation mutation) {
        mutate(status, mutation, null);
    }

    private void mutate(String status, Mutation mutation, Runnable after) {
        refreshHost = true;
        background(status, () -> {
            ActivityManager am = (ActivityManager)host.getSystemService(Context.ACTIVITY_SERVICE);
            List<ActivityManager.RunningAppProcessInfo> procs = am.getRunningAppProcesses();
            if (procs == null) throw new IOException("暂时无法确认游戏状态，请稍后再试。");
            for (ActivityManager.RunningAppProcessInfo p : procs)
                if ((host.getPackageName() + ":game").equals(p.processName))
                    throw new IOException("请先完全退出游戏再管理模组。");
            try {
                List<Addon> verified = mutation.apply();
                return () -> reload(null, verified, after);
            } catch (IOException | RuntimeException ex) {
                return () -> reload(ex.toString(), null);
            }
        });
    }

    private void checkResources(List<Addon> added, Runnable proceed) {
        checkResources(added, proceed, Collections.emptySet());
    }

    // Carry names only between scans. Resolve actions against the new list, never
    // reuse a file object from before a move, a restore or an external change.
    private void showReport(ModConflicts.Result result, List<Addon> scanned, String summaryText,
                            Set<String> previous) {
        Set<String> keys = new LinkedHashSet<>();
        for (ModConflicts.Hit hit : result.hits) keys.addAll(hit.keys);
        keys.addAll(previous);
        List<Addon> involved = new ArrayList<>();
        for (Addon a : scanned) if (keys.contains(ModBatch.key(a))) involved.add(a);
        Set<String> retained = new HashSet<>();
        for (Addon a : involved) retained.add(ModBatch.key(a));
        Runnable refresh = () -> checkResources(Collections.emptyList(), null, retained);
        ModConflictView.show(host, skin, result, involved, summaryText, new ModConflictView.Actions() {
            public String title(Addon a) { return ModFolders.this.title(a); }
            public String folder(Addon a) {
                String id = tree.folder(ModBatch.key(a));
                return id.isEmpty() ? "未分类" : tree.path(id);
            }
            public void locate(Addon a) {
                String id = tree.folder(ModBatch.key(a));
                go(id.isEmpty() ? LOOSE : id);
                search.setText(a.entryName);
                list.setSelection(0);
            }
            public void toggle(Addon a) {
                preview(!a.enabled, Collections.singletonList(a), refresh);
            }
            public void remove(Addon a) {
                ModFolders.this.remove(Collections.emptyList(), Collections.singletonList(a), refresh);
            }
            public void refresh() { refresh.run(); }
        });
    }

    private void checkResources(List<Addon> added, Runnable proceed, Set<String> previous) {
        background("正在检查 VPK 资源路径…", () -> {
            List<Addon> candidates = new ArrayList<>();
            Set<String> focus = new HashSet<>();
            Map<String, String> labels = new HashMap<>();
            for (Addon a : added) focus.add(ModBatch.key(a));
            List<Addon> all = L4d2Addons.listAll(content, user);
            ModTimes dates = observeTimes(tree, all);
            for (Addon a : all) {
                String key = ModBatch.key(a);
                if (!a.enabled && !focus.contains(key)) continue;
                candidates.add(a);
                labels.put(key, alias(key).isEmpty() ? a.entryName : alias(key) + " · " + a.entryName);
            }
            if (!labels.keySet().containsAll(focus)) throw new IOException("模组已变更，请刷新后重试。");
            ModConflicts.Result result = ModConflicts.scan(candidates, focus);
            StringBuilder report = new StringBuilder("已读取 ").append(result.scanned).append(" 个 VPK")
                    .append(proceed == null ? "，检查已启用模组" : "，仅提示与待启用模组有关的冲突")
                    .append("。\n同路径内容不同 ").append(result.hits.size())
                    .append(" 处，校验相同 ").append(result.identical).append(" 处。");
            if (!result.hits.isEmpty()) report.append("\n同名资源可能互相覆盖，不一定导致闪退。");
            String header = report.toString();
            if (proceed != null) for (ModConflicts.Hit hit : result.hits) {
                if (report.length() > 16000) { report.append("\n…仅展示部分冲突"); break; }
                report.append("\n\n").append(hit.path);
                for (String key : hit.keys) {
                    if (report.length() > 16000) { report.append("\n…"); break; }
                    report.append("\n• ").append(labels.get(key));
                }
            }
            int tail = report.length();
            if (!result.warnings.isEmpty()) {
                report.append("\n\n未完整检查 ").append(result.warnings.size()).append(" 项");
                for (String warning : result.warnings.subList(0, Math.min(10, result.warnings.size())))
                    report.append("\n").append(warning);
            }
            report.append("\n\n跳过公共入口和元数据。仅比较 VPK 目录中的路径、CRC 和大小，无法判断脚本逻辑或加载顺序。");
            return () -> {
                items = all;
                times = dates;
                render();
                String summaryText = header + report.substring(tail);
                if (proceed == null) {
                    showReport(result, all, summaryText, previous);
                } else if (result.hits.isEmpty() && result.warnings.isEmpty()) {
                    proceed.run();
                } else {
                    AlertDialog.Builder dialog = new AlertDialog.Builder(host)
                            .setTitle("请核对冲突和跳过项").setMessage(report.toString())
                            .setNegativeButton("取消", null)
                            .setPositiveButton("仍要启用", (d, i) -> proceed.run());
                    // Opening the report abandons this pending batch. Any later
                    // enable request gets a fresh check and a separate confirmation.
                    if (!result.hits.isEmpty()) dialog.setNeutralButton("处理冲突", (d, i) -> {
                        exitSelection();
                        render();
                        showReport(result, all, summaryText, previous);
                    });
                    dialog.show();
                }
            };
        });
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

    private void preview(boolean enable, List<Addon> targets) {
        preview(enable, targets, null);
    }

    private void preview(boolean enable, List<Addon> targets, Runnable after) {
        List<Addon> changed = new ArrayList<>();
        StringBuilder names = new StringBuilder();
        for (Addon a : targets) {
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
        Runnable review = () -> confirm(verb + " " + changed.size() + " 个模组？",
                "仅移动下列模组和配套文件到 " + (enable ? "addons" : "addons_disabled")
                        + "，同步启用清单。下次启动游戏生效。\n" + names, verb,
                () -> mutate("正在切换模组…", () -> ModBatch.apply(content, user, changed, enable), after));
        if (enable) checkResources(changed, review);
        else review.run();
    }
}
