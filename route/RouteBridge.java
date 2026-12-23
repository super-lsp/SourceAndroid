package com.sourceandroid.route;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Called only for real Steam chunks. Never holds a lock while a network call runs.
 * SteamSession owns one stable list of CDN servers and closes it with the session.
 */
public final class RouteBridge {
    private static final long EPOCH = System.nanoTime();
    private static final Map<Object, RouteBridge> SESSIONS = new WeakHashMap<>();
    private static final ThreadLocal<Attempt> ATTEMPT = new ThreadLocal<>();
    private static RouteBridge visible;

    private final List<?> servers;
    private final RoutePolicy policy = new RoutePolicy();
    private RouteStats stats = new RouteStats();

    private RouteBridge(List<?> servers) {
        this.servers = servers;
    }

    private static long now() {
        return (System.nanoTime() - EPOCH) / 1_000_000L;
    }

    private static final class Attempt {
        final RouteBridge owner;
        final RouteStats display;
        final int index;
        final String host;
        final int bytes;
        final long start;

        Attempt(RouteBridge owner, int index, String host, int bytes, long start) {
            this.owner = owner;
            this.display = owner.stats;
            this.index = index;
            this.host = host;
            this.bytes = bytes;
            this.start = start;
        }
    }

    /** Give each chunk its own order without reordering the shared Steam list. */
    public static synchronized <T> List<T> order(Object session, List<T> servers) {
        if (servers == null || servers.isEmpty()) return servers;
        RouteBridge state = SESSIONS.get(session);
        if (state == null || state.servers != servers) {
            state = new RouteBridge(servers);
            SESSIONS.put(session, state);
        }
        long ms = now();
        int first = state.policy.choose(servers.size(), ms);
        int next = state.policy.fallback(first, ms);
        if (first == 0 && next <= 1) return servers;
        List<T> result = new ArrayList<>(servers.size());
        result.add(servers.get(first));
        if (next >= 0) result.add(servers.get(next));
        for (int i = 0; i < servers.size(); i++) {
            if (i != first && i != next) result.add(servers.get(i));
        }
        return result;
    }

    public static synchronized void start(Object session, Object server, String host, int bytes) {
        cancel();
        RouteBridge state = SESSIONS.get(session);
        if (state == null) return;
        for (int i = 0; i < state.servers.size(); ++i) {
            if (state.servers.get(i) != server) continue;
            long ms = now();
            visible = state;
            state.policy.started(i, ms);
            state.stats.started(host, ms);
            ATTEMPT.set(new Attempt(state, i, host, bytes, ms));
            return;
        }
    }

    public static synchronized void success(int decodedBytes) {
        Attempt a = ATTEMPT.get();
        if (a == null) return;
        ATTEMPT.remove();
        long ms = now();
        a.owner.policy.success(a.index, ms - a.start, a.bytes, ms);
        a.display.received(a.host, a.bytes, decodedBytes, ms);
    }

    /** Called only when Steam actually advances to a different CDN candidate. */
    public static synchronized void failed() {
        Attempt a = ATTEMPT.get();
        if (a == null) return;
        ATTEMPT.remove();
        a.owner.policy.failed(a.index, now());
    }

    public static synchronized void cancel() {
        Attempt a = ATTEMPT.get();
        if (a != null) {
            ATTEMPT.remove();
            a.owner.policy.cancelled(a.index);
        }
    }

    public static synchronized void resetProgress() {
        if (visible != null) visible.stats = new RouteStats();
        visible = null;
    }

    public static synchronized void close(Object session) {
        RouteBridge state = SESSIONS.remove(session);
        if (visible == state) visible = null;
    }

    public static synchronized String label(long done, long total, boolean active) {
        if (!active || visible == null) return "";
        String info = visible.stats.label(done, total, now());
        return info.isEmpty() ? "" : "\n" + info;
    }
}
