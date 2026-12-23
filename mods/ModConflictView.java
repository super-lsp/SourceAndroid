package com.sourceandroid;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import com.sourceandroid.L4d2Addons.Addon;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** View only. The owner revalidates the selection and confirms every file operation. */
final class ModConflictView {
    interface Actions {
        String title(Addon a);
        String folder(Addon a);
        void locate(Addon a);
        void toggle(Addon a);
        void remove(Addon a);
        void refresh();
    }

    private final Activity host;
    private final Skin skin;
    private final Actions actions;
    private final Map<String, List<ModConflicts.Hit>> paths = new HashMap<>();
    private final Map<String, String> names = new HashMap<>();

    static void show(Activity host, Skin skin, ModConflicts.Result result, List<Addon> involved,
                     String summary, Actions actions) {
        new ModConflictView(host, skin, actions).report(result, involved, summary);
    }

    private ModConflictView(Activity host, Skin skin, Actions actions) {
        this.host = host;
        this.skin = skin;
        this.actions = actions;
    }

    private int dp(int n) {
        return Math.round(host.getResources().getDisplayMetrics().density * n);
    }

    private TextView label(String text, int color) {
        TextView view = skin.text(text, 14, color);
        view.setPadding(dp(8), dp(6), dp(8), dp(6));
        return view;
    }

    private TextView status(Addon a) {
        TextView view = skin.text(a.enabled ? "● 已启用" : "○ 已禁用", 14,
                a.enabled ? Skin.OK : Skin.MUTED);
        view.setTypeface(Skin.HEAD);
        view.setSingleLine(true);
        return view;
    }

    // Keep the standard floating dialog's system bar margins. Only the list scrolls.
    private AlertDialog dialog(String title, String close, ListView list, LinearLayout buttons) {
        LinearLayout panel = new LinearLayout(host);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(skin.BG);
        panel.setPadding(dp(10), dp(4), dp(10), dp(8));
        AlertDialog dialog = new AlertDialog.Builder(host).setView(panel).create();
        LinearLayout top = new LinearLayout(host);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setMinimumHeight(dp(48));
        TextView heading = skin.text(title, 19, Skin.TEXT);
        heading.setPadding(dp(8), 0, 0, 0);
        heading.setTypeface(Skin.HEAD);
        heading.setSingleLine(true);
        heading.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        top.addView(heading, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
        top.addView(skin.link(close, dialog::dismiss));
        panel.addView(top, MATCH_PARENT, WRAP_CONTENT);
        list.setDivider(null);
        panel.addView(list, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1));
        panel.addView(buttons, MATCH_PARENT, WRAP_CONTENT);
        return dialog;
    }

    private void button(LinearLayout bar, Button button) {
        button.setTextSize(16);
        button.setPadding(dp(2), dp(4), dp(2), dp(4));
        button.setMinHeight(dp(48));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1);
        p.setMargins(bar.getChildCount() == 0 ? 0 : dp(6), dp(8), 0, 0);
        bar.addView(button, p);
    }

    private static String preview(String value) {
        return value.length() <= 72 ? value
                : value.substring(0, 32) + "…" + value.substring(value.length() - 36);
    }

    private void report(ModConflicts.Result result, List<Addon> involved, String summary) {
        // Store references once per owner. A single resource may belong to hundreds of VPKs.
        for (ModConflicts.Hit hit : result.hits)
            for (String key : hit.keys)
                paths.computeIfAbsent(key, k -> new ArrayList<>()).add(hit);
        for (Addon a : involved) names.put(ModBatch.key(a), actions.title(a));

        ListView list = new ListView(host);
        LinearLayout bar = new LinearLayout(host);
        AlertDialog report = dialog("冲突检查", "关闭", list, bar);
        int notes = summary.indexOf("\n\n");
        list.addHeaderView(label(notes < 0 ? summary : summary.substring(0, notes), Skin.TEXT), null, false);
        if (!involved.isEmpty())
            list.addHeaderView(label("点按模组查看冲突路径、定位、启停或删除", skin.accent), null, false);
        if (notes >= 0)
            list.addFooterView(label(summary.substring(notes).trim(), Skin.MUTED), null, false);
        list.setAdapter(new BaseAdapter() {
            public int getCount() { return involved.size(); }
            public Addon getItem(int i) { return involved.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View recycled, ViewGroup parent) {
                Addon a = getItem(i);
                String key = ModBatch.key(a);
                List<ModConflicts.Hit> hits = paths.getOrDefault(key, Collections.emptyList());
                String detail = (names.get(key).equals(a.entryName) ? "" : preview(a.entryName) + "\n")
                        + preview(actions.folder(a)) + "\n" + (hits.isEmpty() ? inactive(a)
                        : hits.size() + " 处冲突 · " + preview(hits.get(0).path));
                return skin.row(names.get(key), detail, status(a), () -> details(report, a, hits));
            }
        });
        button(bar, skin.secondary("重新检查", () -> {
            report.dismiss();
            actions.refresh();
        }));
        report.show();
    }

    private String inactive(Addon a) {
        return a.enabled ? "本次未发现冲突" : "已禁用，本次未参与检查";
    }

    private String peers(ModConflicts.Hit hit, String self) {
        StringBuilder text = new StringBuilder("同时包含此路径的模组");
        int shown = 0;
        for (String key : hit.keys) {
            if (self.equals(key)) continue;
            text.append("\n· ").append(preview(names.getOrDefault(key, key)));
            if (++shown == 3) break;
        }
        if (hit.keys.size() > shown + 1) text.append("\n等 ").append(hit.keys.size() - 1).append(" 个模组");
        return text.toString();
    }

    private void details(AlertDialog report, Addon a, List<ModConflicts.Hit> hits) {
        String key = ModBatch.key(a);
        ListView list = new ListView(host);
        LinearLayout bar = new LinearLayout(host);
        AlertDialog menu = dialog(names.get(key), "取消", list, bar);
        list.addHeaderView(skin.row("模组信息", a.entryName + "\n" + actions.folder(a), status(a), null),
                null, false);
        list.addHeaderView(label(hits.isEmpty() ? inactive(a) : "冲突路径 · " + hits.size() + " 处",
                skin.accent), null, false);
        list.setAdapter(new BaseAdapter() {
            public int getCount() { return hits.size(); }
            public ModConflicts.Hit getItem(int i) { return hits.get(i); }
            public long getItemId(int i) { return i; }
            public boolean areAllItemsEnabled() { return false; }
            public boolean isEnabled(int i) { return false; }
            public View getView(int i, View recycled, ViewGroup parent) {
                ModConflicts.Hit hit = getItem(i);
                LinearLayout row = (LinearLayout)recycled;
                if (row == null) {
                    row = new LinearLayout(host);
                    row.setOrientation(LinearLayout.VERTICAL);
                    row.addView(label("", Skin.TEXT));
                    row.addView(label("", Skin.MUTED));
                }
                ((TextView)row.getChildAt(0)).setText(hit.path);
                ((TextView)row.getChildAt(1)).setText(peers(hit, key));
                return row;
            }
        });
        Runnable dismiss = () -> { menu.dismiss(); report.dismiss(); };
        button(bar, skin.primary("定位", () -> { dismiss.run(); actions.locate(a); }));
        button(bar, skin.secondary(a.enabled ? "禁用" : "启用", () -> { dismiss.run(); actions.toggle(a); }));
        Button delete = skin.secondary("删除", () -> { dismiss.run(); actions.remove(a); });
        delete.setTextColor(Skin.ERROR);
        button(bar, delete);
        menu.show();
    }
}
