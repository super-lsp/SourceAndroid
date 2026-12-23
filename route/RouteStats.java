package com.sourceandroid.route;

import java.util.Locale;
import java.util.regex.Pattern;

/** One download session. The caller serializes updates and reads on the same lock. */
final class RouteStats {
    private static final int STEP_MS = 100;
    private static final int WINDOW_MS = 8000;
    private static final int SLOTS = WINDOW_MS / STEP_MS;
    private static final Pattern HOST = Pattern.compile("[A-Za-z0-9.-]{1,253}");

    // Group simultaneous completions. Timestamps invalidate old slots even after long pauses.
    private final long[] ticks = new long[SLOTS];
    private final long[] compressed = new long[SLOTS];
    private final long[] decoded = new long[SLOTS];
    private long start = -1;
    private long lastActivity = -1;
    private long lastSuccess = -1;
    private String node;

    void started(String host, long nowMs) {
        if (start < 0 || nowMs - lastActivity >= WINDOW_MS) start = nowMs;
        lastActivity = nowMs;
        if (lastSuccess < 0 || nowMs - lastSuccess >= WINDOW_MS) node = shortHost(host);
    }

    void received(String host, int compressedBytes, int decodedBytes, long nowMs) {
        if (compressedBytes <= 0 || decodedBytes <= 0) return;
        if (start < 0) start = nowMs;
        lastSuccess = lastActivity = nowMs;
        node = shortHost(host);
        long tick = nowMs / STEP_MS;
        int slot = (int) (tick % SLOTS);
        if (ticks[slot] != tick) {
            ticks[slot] = tick;
            compressed[slot] = decoded[slot] = 0;
        }
        compressed[slot] += compressedBytes;
        decoded[slot] += decodedBytes;
    }

    String label(long completed, long total, long nowMs) {
        if (start < 0 || completed < 0 || total <= completed) return "";
        String prefix = "节点 " + node + " · ";
        long elapsed = Math.min(WINDOW_MS, nowMs - start);
        if (elapsed < 500) return prefix + "测速中";

        long tick = nowMs / STEP_MS;
        long first = tick;
        long payload = 0;
        long progress = 0;
        for (int i = 0; i < SLOTS; i++) {
            if (compressed[i] == 0 || tick - ticks[i] >= SLOTS) continue;
            first = Math.min(first, ticks[i]);
            payload += compressed[i];
            progress += decoded[i];
        }
        double kib = 1000.0 * payload / elapsed / 1024;
        String rate = kib >= 1024 ? String.format(Locale.ROOT, "%.1f MiB/s", kib / 1024)
                : (kib > 0 && kib < 1 ? "<1" : Long.toString(Math.round(kib))) + " KiB/s";
        // Do not extrapolate from a single burst, a stale transfer, or old verified files.
        if (elapsed < 2000 || progress == 0 || nowMs - lastSuccess >= WINDOW_MS / 2
                || (lastSuccess / STEP_MS - first) * STEP_MS < 1000) return prefix + rate;

        long seconds = (long) Math.ceil((double) (total - completed) * elapsed / progress / 1000);
        String eta = seconds >= 3600 ? seconds / 3600 + "小时" + seconds / 60 % 60 + "分"
                : seconds >= 60 ? seconds / 60 + "分" + seconds % 60 + "秒" : seconds + "秒";
        return prefix + rate + " · 约剩 " + eta;
    }

    private static String shortHost(String host) {
        if (host == null || !HOST.matcher(host).matches()) return "未知";
        return host.length() <= 18 ? host : host.substring(0, 17) + "…";
    }
}
