package com.sourceandroid;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** Opened by the launcher's original L4D2 co-op button, after its running-game check. */
@SuppressWarnings("deprecation")
public final class LanHub {
    private final Activity host;
    private final Skin skin;
    private final SharedPreferences prefs, settings;
    private final Dialog dialog;
    private final LinearLayout tabs, body;
    private final ScrollView scroll;
    private final List<LanRoom> rooms = new ArrayList<>();
    private List<LanNetwork> networks = new ArrayList<>();
    private String selectedIp, map, title;
    private boolean hosting = true;
    private EditText address;
    private TextView feedback;
    private String inviteText = "";

    public static boolean show(Activity a, Skin skin, SharedPreferences settings) {
        try {
            new LanHub(a, skin, settings).open();
            return true;
        } catch (RuntimeException | LinkageError problem) {
            android.util.Log.w("SA-LAN", "Using original LAN dialog", problem);
            return false;
        }
    }

    private int dp(int size) { return Math.round(host.getResources().getDisplayMetrics().density * size); }

    private LinearLayout layout(boolean vertical) {
        LinearLayout v = new LinearLayout(host);
        v.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }

    private LanHub(Activity a, Skin style, SharedPreferences original) {
        settings = original;
        host = a;
        skin = style;
        prefs = a.getSharedPreferences("sa_lan_rooms", Context.MODE_PRIVATE);
        map = prefs.getString("map", settings.getString("last_lan_map", "c1m1_hotel"));
        if (!LanMaps.valid(map)) map = "c1m1_hotel";
        title = LanMapPicker.officialTitle(map);
        if (title.isEmpty()) title = prefs.getString("caption", map);
        hosting = prefs.getBoolean("hosting", true);
        for (int i = 0; i < 8; i++) {
            String old = prefs.getString("room_" + i, "");
            if (!old.isEmpty()) try { rooms.add(LanRoom.parse(old)); }
            catch (IllegalArgumentException ignored) { /* Ignore malformed history. */ }
        }
        if (rooms.isEmpty() && !prefs.getBoolean("history_cleared", false)) {
            String previous = settings.getString("last_lan_ip", "");
            if (!previous.isEmpty()) try { inviteText = LanRoom.parse(previous).address; }
            catch (IllegalArgumentException ignored) { /* Keep invalid legacy text out of the input. */ }
        }
        dialog = new Dialog(a, android.R.style.Theme_Material_NoActionBar);
        LinearLayout page = layout(true);
        page.setBackgroundColor(skin.BG);
        int edge = dp(16), gap = dp(6);
        page.setPadding(edge, gap, edge, gap);
        page.setOnApplyWindowInsetsListener((v, in) -> {
            v.setPadding(edge + in.getSystemWindowInsetLeft(), gap + in.getSystemWindowInsetTop(),
                    edge + in.getSystemWindowInsetRight(), gap + in.getSystemWindowInsetBottom());
            return in;
        });
        LinearLayout top = layout(false);
        top.addView(skin.link("‹ 返回", dialog::dismiss));
        TextView heading = skin.text("联机合作", 20, Skin.TEXT);
        heading.setPadding(edge, 0, 0, 0);
        heading.setTypeface(Skin.HEAD);
        top.addView(heading, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
        top.addView(skin.link("刷新网络", () -> {
            rememberText();
            refresh();
            render();
        }));
        top.setMinimumHeight(dp(48));
        page.addView(top, MATCH_PARENT, WRAP_CONTENT);
        tabs = layout(false);
        page.addView(tabs, MATCH_PARENT, WRAP_CONTENT);
        body = layout(true);
        scroll = new ScrollView(host);
        scroll.addView(body, MATCH_PARENT, WRAP_CONTENT);
        page.addView(scroll, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        dialog.setContentView(page);
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }

    private void open() {
        refresh();
        render();
        dialog.show();
        dialog.getWindow().setLayout(MATCH_PARENT, MATCH_PARENT);
    }

    private void refresh() {
        networks = LanNetwork.list(host);
        String keep = selectedIp != null ? selectedIp : prefs.getString("network", null);
        selectedIp = networks.isEmpty() ? null : networks.get(0).ip;
        for (LanNetwork network : networks) if (network.ip.equals(keep)) selectedIp = keep;
    }

    private void notice(String text) { Toast.makeText(host, text, Toast.LENGTH_SHORT).show(); }

    private void section(String text) {
        TextView h = skin.text(text, 16, skin.accent);
        h.setTypeface(Skin.HEAD);
        h.setPadding(0, dp(18), 0, dp(4));
        body.addView(h);
    }

    private void hint(String text) {
        TextView h = skin.text(text, 14, Skin.MUTED);
        h.setPadding(0, dp(8), 0, dp(6));
        body.addView(h);
    }

    private void button(LinearLayout row, String text, boolean primary, Runnable click) {
        Button b = primary ? skin.primary(text, click) : skin.secondary(text, click);
        b.setTextSize(16);
        b.setMinHeight(dp(48));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1);
        p.setMargins(row.getChildCount() == 0 ? 0 : dp(8), dp(8), 0, 0);
        row.addView(b, p);
    }

    private LinearLayout actions() {
        LinearLayout bar = layout(false);
        body.addView(bar, MATCH_PARENT, WRAP_CONTENT);
        return bar;
    }

    private void rememberText() {
        if (address != null) inviteText = address.getText().toString();
    }

    private void tab(boolean choice) {
        if (choice == hosting) return;
        rememberText();
        hosting = choice;
        prefs.edit().putBoolean("hosting", hosting).apply();
        render();
    }

    private void render() {
        body.removeAllViews();
        tabs.removeAllViews();
        address = null;
        button(tabs, "创建房间", hosting, () -> tab(true));
        button(tabs, "加入房间", !hosting, () -> tab(false));
        if (hosting) hostPage(); else joinPage();
        scroll.scrollTo(0, 0);
    }

    private void hostPage() {
        section("房主地址");
        LanNetwork current = null;
        for (LanNetwork n : networks) if (n.ip.equals(selectedIp)) current = n;
        final LanNetwork active = current;
        body.addView(skin.row(active == null ? "未发现网络地址" : active.ip + ":27015",
                active == null ? "连接 Wi-Fi、热点或组网后刷新" : active.label,
                skin.tag(active == null ? "刷新" : "切换", skin.accent), this::chooseNetwork));
        hint(active != null && active.vpn
                ? "异地联机请确认组网地址。同一 Wi-Fi 或热点的队友可点「切换」选择本地地址。"
                : "同一 Wi-Fi 或热点可直接使用本地地址。异地联机请先加入同一组网。");
        section("起始地图");
        body.addView(skin.row(title, LanMapPicker.officialTitle(map).isEmpty() ? "已安装地图" : "官方战役",
                skin.tag("选图", skin.accent), this::maps));
        hint("先分享邀请，等你进图后队友即可加入。");
        LinearLayout bar = actions();
        button(bar, "复制邀请", false, () -> share(false));
        button(bar, "分享邀请", false, () -> share(true));
        button(actions(), "开始游戏", true, this::startHost);
        hint("使用自定义地图时，每位玩家都需要提前安装并启用相同版本。");
    }

    private void chooseNetwork() {
        refresh();
        if (networks.isEmpty()) { render(); notice("未发现可用的网络地址"); return; }
        String[] names = new String[networks.size()];
        for (int i = 0; i < names.length; i++)
            names[i] = networks.get(i).ip + "\n" + networks.get(i).label;
        new AlertDialog.Builder(host).setTitle("选择队友能访问的地址")
                .setItems(names, (d, i) -> {
                    selectedIp = networks.get(i).ip;
                    prefs.edit().putString("network", selectedIp).apply();
                    render();
                })
                .setNegativeButton("取消", null).show();
    }

    private void maps() {
        try {
            File content = Storage.content(host, GameContentProfile.L4D2);
            File user = Storage.user(host, GameContentProfile.L4D2);
            LanMapPicker.show(host, skin, content, user, map, (id, label) -> {
                map = id;
                title = label;
                prefs.edit().putString("map", id).putString("caption", label).apply();
                render();
            });
        } catch (IOException e) { notice("无法访问地图目录，请检查游戏文件"); }
    }

    private boolean validNetwork() {
        if (selectedIp != null) for (LanNetwork n : LanNetwork.list(host))
            if (n.ip.equals(selectedIp)) return true;
        refresh();
        render();
        notice("网络地址已变化，请重新选择房主地址");
        return false;
    }

    private ClipboardManager clipboard() {
        return (ClipboardManager)host.getSystemService(Context.CLIPBOARD_SERVICE);
    }

    private void share(boolean system) {
        if (!validNetwork()) return;
        try {
            String invite = new LanRoom(selectedIp, title).invite();
            if (system) {
                Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain");
                send.putExtra(Intent.EXTRA_TEXT, invite);
                host.startActivity(Intent.createChooser(send, "分享联机邀请"));
            } else {
                clipboard().setPrimaryClip(ClipData.newPlainText("联机邀请", invite));
                notice("邀请已复制");
            }
        } catch (RuntimeException e) { notice("无法分享邀请，请检查网络地址或剪贴板"); }
    }

    private void startHost() {
        if (!validNetwork()) return;
        if (!LanMaps.valid(map)) { notice("请重新选择地图"); return; }
        if (!LanMapPicker.officialTitle(map).isEmpty()) { launch("host", map); return; }
        final String requested = map;
        AlertDialog waiting = new AlertDialog.Builder(host).setMessage("正在核对已安装地图…")
                .setNegativeButton("取消", null).show();
        new Thread(() -> {
            boolean ok = false;
            try {
                for (WorkshopMaps.Entry entry : WorkshopMaps.scan(Storage.content(host, GameContentProfile.L4D2),
                        Storage.user(host, GameContentProfile.L4D2), GameContentProfile.L4D2))
                    if (requested.equalsIgnoreCase(entry.map)) { ok = true; break; }
            } catch (IOException | RuntimeException ignored) { /* Do not start an unverified map. */ }
            final boolean found = ok;
            host.runOnUiThread(() -> {
                if (!waiting.isShowing() || !dialog.isShowing() || host.isDestroyed()) return;
                waiting.dismiss();
                if (found) launch("host", requested);
                else notice("未找到这张地图，请确认已启用或重新选图");
            });
        }, "LanMapCheck").start();
    }

    private void joinPage() {
        section("房主地址或邀请");
        hint("连接同一 Wi-Fi、热点或虚拟局域网。可在地址后加端口，默认 27015。");
        address = skin.input("粘贴邀请，或输入 IP / 主机名", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        address.setSingleLine(true);
        address.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(1024)});
        address.setText(inviteText);
        body.addView(address, MATCH_PARENT, WRAP_CONTENT);
        feedback = skin.text("", 15, Skin.TEXT);
        body.addView(feedback, MATCH_PARENT, WRAP_CONTENT);
        address.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence t, int start, int count, int after) {}
            public void onTextChanged(CharSequence t, int start, int before, int count) {}
            public void afterTextChanged(android.text.Editable t) { preview(); }
        });
        preview();
        LinearLayout bar = actions();
        button(bar, "粘贴邀请", false, this::paste);
        button(bar, "加入游戏", true, () -> join(address.getText().toString()));
        section("最近房间");
        hint("发起连接后，最近 8 个地址会保存在这台手机上。");
        for (LanRoom room : rooms)
            body.addView(skin.row(room.mapName.isEmpty() ? room.address : room.mapName,
                    room.mapName.isEmpty() ? "按地址重新加入" : room.address, skin.tag("加入", skin.accent),
                    () -> join(room.invite())));
        if (!rooms.isEmpty()) body.addView(skin.link("清空最近房间", () ->
                new AlertDialog.Builder(host).setTitle("清空最近房间？").setNegativeButton("取消", null)
                        .setPositiveButton("清空", (d, i) -> {
                            rememberText();
                            rooms.clear();
                            saveRooms();
                            render();
                        }).show()));
    }

    private void message(String text, boolean warning) {
        feedback.setTextColor(warning ? 0xffffed38 : Skin.TEXT);
        feedback.setText(text);
        feedback.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
        feedback.setPadding(0, dp(6), 0, 0);
    }

    private void preview() {
        try {
            LanRoom room = LanRoom.parse(address.getText().toString());
            for (LanNetwork n : networks) if (room.address.startsWith(n.ip + ":")) {
                message("这是本机地址，请粘贴其他房主的邀请", true);
                return;
            }
            message("将连接 " + room.address + (room.mapName.isEmpty() ? "" : "\n" + room.mapName), false);
        } catch (IllegalArgumentException ex) { message("", false); }
    }

    private void paste() {
        try {
            ClipData clip = clipboard().getPrimaryClip();
            CharSequence data = clip == null || clip.getItemCount() == 0 ? null : clip.getItemAt(0).getText();
            if (data == null) { notice("剪贴板中没有文字"); return; }
            LanRoom room = LanRoom.parse(data.toString());
            address.setText(room.invite());
            address.setSelection(0);
            preview();
        } catch (IllegalArgumentException e) { message(e.getMessage(), true); }
        catch (RuntimeException e) { notice("请手动粘贴邀请"); }
    }

    private void saveRooms() {
        SharedPreferences.Editor edit = prefs.edit();
        for (int i = 0; i < 8; i++)
            if (i < rooms.size()) edit.putString("room_" + i, rooms.get(i).invite());
            else edit.remove("room_" + i);
        edit.putBoolean("history_cleared", rooms.isEmpty()).apply();
    }

    private void join(String raw) {
        try {
            LanRoom room = LanRoom.parse(raw);
            if (!LaunchArguments.validLanAddress(room.address)) {
                message("请核对房主地址和端口", true);
                return;
            }
            String ip = room.address.split(":")[0];
            for (LanNetwork n : LanNetwork.list(host)) if (ip.equals(n.ip)) {
                message("这是本机地址，请粘贴其他房主的邀请", true);
                return;
            }
            if (launch("connect", room.address)) {
                List<LanRoom> recent = LanRoom.recent(rooms, room);
                rooms.clear();
                rooms.addAll(recent);
                saveRooms();
            }
        } catch (IllegalArgumentException e) { message(e.getMessage(), true); }
    }

    // Version-locked bridge to the app's original private launch method. The main
    // DEX has no spare method IDs for extra wrappers. Never build a command string.
    private boolean launch(String action, String target) {
        try {
            Method running = host.getClass().getDeclaredMethod("gameRunning");
            running.setAccessible(true);
            if (Boolean.TRUE.equals(running.invoke(host))) { notice("请先退出当前游戏再联机"); return false; }
            Method start = host.getClass().getDeclaredMethod("launch", String.class, String.class);
            start.setAccessible(true);
            start.invoke(host, action, target);
            settings.edit().putString("host".equals(action) ? "last_lan_map" : "last_lan_ip", target).apply();
            dialog.dismiss();
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            notice("未能调用原版启动器，请检查游戏文件和版本");
            return false;
        }
    }
}
