package com.sourceandroid;

import android.app.Activity;
import android.app.Dialog;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import java.io.File;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.function.BiConsumer;
import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** Official campaigns are immediately available while the existing launcher scans add-ons. */
@SuppressWarnings("deprecation")
final class LanMapPicker {
    private static final ExecutorService SCANS = Executors.newSingleThreadExecutor();
    private final Activity host;
    private final Skin skin;
    private final String initial;
    private final BiConsumer<String, String> chosen;
    private final Dialog screen;
    private final EditText search;
    private final LinearLayout tabs;
    private final ListView list;
    private final TextView empty;
    private final BaseAdapter adapter = new Chapters();
    private LanMaps maps = official();
    private List<LanMaps.Item> rows = maps.search(false, "");
    private boolean custom, scanning = true, failed;
    private Future<?> task;

    static void show(Activity host, Skin skin, File content, File user, String initialMap,
                     BiConsumer<String, String> chosen) {
        if (host.isFinishing() || host.isDestroyed()) return;
        new LanMapPicker(host, skin, initialMap, chosen).open(content, user);
    }

    static String officialTitle(String map) {
        for (L4D2Chapters chapter : L4D2Chapters.OFFICIAL)
            if (chapter.map.equalsIgnoreCase(map)) return chapter.title;
        return "";
    }

    private static LanMaps official() {
        LanMaps maps = new LanMaps();
        for (L4D2Chapters chapter : L4D2Chapters.OFFICIAL)
            maps.addOfficial(chapter.map, chapter.title);
        return maps;
    }

    private int dp(int n) {
        return Math.round(host.getResources().getDisplayMetrics().density * n);
    }

    private LanMapPicker(Activity a, Skin style, String initialMap, BiConsumer<String, String> callback) {
        host = a;
        skin = style;
        initial = initialMap;
        chosen = callback;
        custom = LanMaps.valid(initial) && officialTitle(initial).isEmpty();
        screen = new Dialog(a, android.R.style.Theme_Material_NoActionBar);
        LinearLayout page = new LinearLayout(a);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(skin.BG);
        int gap = dp(16), edge = dp(6);
        page.setPadding(gap, edge, gap, edge);
        page.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(gap + insets.getSystemWindowInsetLeft(), edge + insets.getSystemWindowInsetTop(),
                    gap + insets.getSystemWindowInsetRight(), edge + insets.getSystemWindowInsetBottom());
            return insets;
        });
        LinearLayout top = new LinearLayout(a);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setMinimumHeight(dp(48));
        top.addView(skin.link("‹ 返回", screen::dismiss));
        TextView title = skin.text("选择地图", 20, Skin.TEXT);
        title.setTypeface(Skin.HEAD);
        title.setPadding(gap, 0, gap, 0);
        top.addView(title);
        page.addView(top, MATCH_PARENT, WRAP_CONTENT);
        search = skin.input("搜索战役、章节或地图代码", InputType.TYPE_CLASS_TEXT);
        search.setSingleLine(true);
        search.setFilters(new InputFilter[]{new InputFilter.LengthFilter(128)});
        if (host.getResources().getConfiguration().screenWidthDp >= 560) {
            top.addView(search, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
        } else page.addView(search, MATCH_PARENT, WRAP_CONTENT);
        tabs = new LinearLayout(a);
        tabs.setPadding(0, edge, 0, edge);
        page.addView(tabs);
        empty = skin.text("", 15, Skin.MUTED);
        empty.setGravity(Gravity.CENTER);
        page.addView(empty, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        list = new ListView(a);
        list.setDivider(null);
        list.setAdapter(adapter);
        list.setEmptyView(empty);
        page.addView(list, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            public void onTextChanged(CharSequence text, int start, int before, int count) {}
            public void afterTextChanged(Editable text) { render(true); }
        });
        screen.setContentView(page);
        screen.setOnDismissListener(d -> { if (task != null) task.cancel(true); });
        screen.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }

    private boolean active() {
        return screen.isShowing() && !host.isFinishing() && !host.isDestroyed();
    }

    private void open(File content, File user) {
        screen.show();
        screen.getWindow().setLayout(MATCH_PARENT, MATCH_PARENT);
        render(true);
        task = SCANS.submit(() -> {
            LanMaps result = official();
            try {
                for (WorkshopMaps.Entry entry : WorkshopMaps.scan(content, user, GameContentProfile.L4D2)) {
                    if (Thread.currentThread().isInterrupted()) return;
                    result.addInstalled(entry.map, entry.title);
                }
                result.sortInstalled();
                host.runOnUiThread(() -> finishScan(result));
            } catch (Exception e) {
                host.runOnUiThread(() -> finishScan(null));
            }
        });
    }

    private void finishScan(LanMaps result) {
        if (!active()) return;
        scanning = false;
        failed = result == null;
        if (!failed) maps = result;
        render(custom);
    }

    private void tab(String label, boolean installed) {
        Runnable switchTab = () -> { custom = installed; render(true); };
        Button button = installed == custom ? skin.primary(label, switchTab) : skin.secondary(label, switchTab);
        button.setTextSize(15);
        button.setPadding(dp(2), dp(4), dp(2), dp(4));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1);
        if (installed) p.leftMargin = dp(6);
        tabs.addView(button, p);
    }

    private void render(boolean resetPosition) {
        String query = search.getText().toString();
        List<LanMaps.Item> builtin = maps.search(false, query);
        List<LanMaps.Item> installed = maps.search(true, query);
        tabs.removeAllViews();
        tab("官方战役  " + builtin.size(), false);
        tab("已安装  " + (scanning ? "扫描中" : failed ? "失败" : installed.size()), true);
        rows = custom ? installed : builtin;
        if (custom && scanning) empty.setText("正在读取已启用的地图…");
        else if (custom && failed) empty.setText("读取失败，请检查游戏目录后重新打开。");
        else if (!query.trim().isEmpty()) empty.setText("没有匹配的地图，请换个关键词或切换分类。");
        else empty.setText("未找到附加地图。请先在模组管理中启用地图。");
        adapter.notifyDataSetChanged();
        if (resetPosition) {
            int position = 0;
            if (query.isEmpty()) {
                for (int i = 0; i < rows.size(); i++)
                    if (rows.get(i).map.equalsIgnoreCase(initial)) { position = i; break; }
            }
            list.setSelection(position);
        }
    }

    private final class Chapters extends BaseAdapter {
        public int getCount() { return rows.size(); }
        public LanMaps.Item getItem(int i) { return rows.get(i); }
        public long getItemId(int i) { return i; }

        public View getView(int i, View recycled, ViewGroup parent) {
            LanMaps.Item item = getItem(i);
            View current = item.map.equalsIgnoreCase(initial) ? skin.tag("已选", Skin.OK) : null;
            View row = skin.row(item.name, item.name.equals(item.map) ? null : item.map, current, () -> {
                if (!active()) return;
                screen.dismiss();
                chosen.accept(item.map, item.label);
            });
            if (i > 0 && item.group.equals(getItem(i - 1).group)) return row;
            LinearLayout group = new LinearLayout(host);
            group.setOrientation(LinearLayout.VERTICAL);
            TextView header = skin.text(item.group, 16, skin.accent);
            header.setTypeface(Skin.HEAD);
            header.setPadding(dp(4), dp(14), dp(4), dp(4));
            group.addView(header);
            group.addView(row);
            return group;
        }
    }
}
