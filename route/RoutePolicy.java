package com.sourceandroid.route;

/**
 * One instance per Steam session. The caller serializes all callbacks and supplies
 * monotonic milliseconds. The first attempt and one known fallback
 * are preferred. Remaining candidates keep Steam's order.
 */
final class RoutePolicy {
    private static final int WARMUP = 4;
    private static final int MIN_SAMPLE_BYTES = 32 * 1024;
    private static final long STALL_MS = 4000;
    private static final long COOLDOWN_MS = 30000;
    private static final int PROBE_INTERVAL = 24;
    private static final long PROBE_INTERVAL_MS = 5000;

    private static final class Server {
        double msPerMiB;
        long latencyMs;
        int active;
        long lastStart = Long.MIN_VALUE;
        long progress;
        long retryAt = Long.MIN_VALUE;

        // Only compare servers in the same group: throughput or latency.
        double cost() {
            return (msPerMiB > 0 ? msPerMiB : latencyMs) * (1 + active);
        }
    }

    private Server[] servers = new Server[0];
    private int warmup;
    private int requestsSinceProbe;
    private long nextProbe;

    int choose(int count, long nowMs) {
        if (count <= 0) throw new IllegalArgumentException("Empty CDN list");
        if (servers.length != count) {
            servers = new Server[count];
            for (int i = 0; i < count; i++) servers[i] = new Server();
            warmup = requestsSinceProbe = 0;
            nextProbe = nowMs + PROBE_INTERVAL_MS;
        }

        // Real chunks, never extra requests. Advance on choose, since multiple
        // workers may get here before the first worker enters started().
        while (warmup < Math.min(count, WARMUP)) {
            int i = warmup++;
            if (servers[i].active == 0 && nowMs >= servers[i].retryAt) return i;
        }

        int best = -1, responsive = -1, unknown = -1, stalled = -1, retry = 0;
        for (int i = 0; i < count; i++) {
            Server s = servers[i];
            if (s.retryAt < servers[retry].retryAt) retry = i;
            if (nowMs < s.retryAt) continue;
            if (s.active > 0 && nowMs - s.progress >= STALL_MS) {
                if (stalled < 0 || s.active < servers[stalled].active) stalled = i;
            } else if (s.msPerMiB > 0) {
                if (best < 0 || s.cost() < servers[best].cost()) best = i;
            } else if (s.latencyMs > 0) {
                if (responsive < 0 || s.cost() < servers[responsive].cost()) responsive = i;
            } else if (unknown < 0 || s.active < servers[unknown].active) {
                unknown = i;
            }
        }
        if (best < 0) best = responsive;
        if (best < 0) {
            if (unknown >= 0) return unknown;
            return stalled >= 0 ? stalled : retry;
        }

        // Revisit the least recently tried idle alternative. Both limits apply,
        // even when a fast connection completes hundreds of chunks per second.
        if (requestsSinceProbe < PROBE_INTERVAL) requestsSinceProbe++;
        if (requestsSinceProbe >= PROBE_INTERVAL && nowMs >= nextProbe) {
            int probe = -1;
            for (int i = 0; i < count; i++) {
                Server s = servers[i];
                if (i == best || s.active != 0 || nowMs < s.retryAt) continue;
                if (probe < 0 || s.lastStart < servers[probe].lastStart) probe = i;
            }
            if (probe >= 0) {
                requestsSinceProbe = 0;
                nextProbe = nowMs + PROBE_INTERVAL_MS;
                return probe;
            }
        }
        return best;
    }

    // Keep a proven host near the front, even if a warm-up/probe choice fails.
    int fallback(int primary, long nowMs) {
        int best = -1;
        for (int i = 0; i < servers.length; i++) {
            Server s = servers[i];
            if (i == primary || nowMs < s.retryAt || s.latencyMs == 0
                    || (s.active > 0 && nowMs - s.progress >= STALL_MS)) continue;
            if (best < 0 || (s.msPerMiB > 0 && servers[best].msPerMiB == 0)
                    || ((s.msPerMiB > 0) == (servers[best].msPerMiB > 0)
                    && s.cost() < servers[best].cost())) best = i;
        }
        return best;
    }

    void started(int index, long nowMs) {
        if (index < 0 || index >= servers.length) return;
        Server s = servers[index];
        if (s.active++ == 0) s.progress = nowMs;
        s.lastStart = nowMs;
    }

    void success(int index, long elapsedMs, int compressedBytes, long nowMs) {
        Server s = finish(index);
        if (s == null) return;
        s.progress = nowMs;
        // Tiny chunks measure latency, not bandwidth. Only use that latency
        // when none of the available servers has a useful throughput sample.
        s.latencyMs = Math.max(1L, elapsedMs);
        if (compressedBytes < MIN_SAMPLE_BYTES) return;
        double sample = s.latencyMs * 1048576.0 / compressedBytes;
        s.msPerMiB = s.msPerMiB == 0 ? sample : (s.msPerMiB + sample) / 2;
    }

    void failed(int index, long nowMs) {
        Server s = finish(index);
        if (s == null) return;
        s.retryAt = nowMs + COOLDOWN_MS;
        s.msPerMiB = 0;
        s.latencyMs = 0;
    }

    void cancelled(int index) {
        finish(index);
    }

    private Server finish(int index) {
        if (index < 0 || index >= servers.length) return null;
        Server s = servers[index];
        if (s.active == 0) return null;
        s.active--;
        return s;
    }
}
