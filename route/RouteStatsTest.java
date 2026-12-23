package com.sourceandroid.route;

/** Runs on a plain JDK. All times are simulated monotonic milliseconds. */
public final class RouteStatsTest {
    private static final int MIB = 1024 * 1024;

    public static void main(String[] args) {
        coldStart();
        concurrentDownloads();
        expirationAndResume();
        hostSafety();
        largeCounters();
        System.out.println("RouteStatsTest: 5 scenarios passed");
    }

    private static void coldStart() {
        RouteStats stats = new RouteStats();
        equal("", stats.label(0, MIB, 0));
        stats.started("edge-1", 0);
        equal("", stats.label(0, -1, 1));
        equal("", stats.label(0, 0, 1));
        contains(stats.label(0, MIB, 1), "edge-1");
        stats.received("edge-1", 1024, 2048, 1);
        excludes(stats.label(2048, MIB, 1), "约");
        contains(stats.label(2048, MIB, 1000), "· 1 KiB/s");
        excludes(stats.label(2048, MIB, 3000), "约");
        equal("", stats.label(MIB, MIB, 3000));
        equal("", stats.label(MIB + 1, MIB, 3000));
    }

    private static void concurrentDownloads() {
        RouteStats stats = new RouteStats();
        stats.started("edge-a", 100);
        stats.started("edge-b", 350);
        stats.started("edge-c", 400);
        stats.received("edge-a", MIB, 2 * MIB, 1100);
        stats.received("edge-b", MIB, 2 * MIB, 1100);
        excludes(stats.label(4 * MIB, 40 * MIB, 1100), "约");
        stats.received("edge-c", MIB, 2 * MIB, 2100);
        stats.started("retry", 2100);
        // A previous session verified 10 GiB. This session adds 6 MiB in 2 s.
        long verified = 10L * 1024 * MIB;
        String label = stats.label(verified + 6 * MIB, verified + 37 * MIB, 2100);
        contains(label, "edge-c");
        excludes(label, "retry");
        contains(label, "1.5 MiB/s");
        contains(label, "约剩 11秒");
        contains(stats.label(0, 183 * MIB, 2100), "约剩 1分1秒");
        contains(stats.label(0, 10980L * MIB, 2100), "约剩 1小时1分");
        // A new attempt with no validated data must not keep the old ETA alive.
        stats.started("retry", 6100);
        stats.received("retry", MIB, 0, 6100);
        String stalled = stats.label(verified + 6 * MIB, verified + 37 * MIB, 6100);
        contains(stalled, "· 512 KiB/s");
        excludes(stalled, "约");
    }

    private static void expirationAndResume() {
        RouteStats stats = new RouteStats();
        stats.started("old", 0);
        stats.received("old", 8 * MIB, 12 * MIB, 1000);
        stats.started("old", 2000);
        stats.received("old", 2 * MIB, 4 * MIB, 3000);
        // Only the second completion is in the last 8 s at t=9 s.
        contains(stats.label(16 * MIB, 80 * MIB, 9000), "256 KiB/s");
        String idle = stats.label(16 * MIB, 80 * MIB, 12000);
        contains(idle, "· 0 KiB/s");
        excludes(idle, "约");
        stats.started("new", 50000);
        contains(stats.label(16 * MIB, 80 * MIB, 50000), "new");
        stats.received("new", MIB / 2, MIB, 51000);
        String resumed = stats.label(17 * MIB, 80 * MIB, 51000);
        contains(resumed, "512 KiB/s");
        excludes(resumed, "约");
    }

    private static void hostSafety() {
        RouteStats stats = new RouteStats();
        stats.started("https://user:secret@cdn.example/path?ticket=abc", 0);
        excludes(stats.label(0, MIB, 50), "secret");
        stats.received("host\nsecret", 512, 1024, 500);
        String malformed = stats.label(1024, MIB, 1000);
        excludes(malformed, "secret");
        excludes(malformed, "\n");
        stats.received(null, 512, 1024, 1000);
        contains(stats.label(2048, MIB, 1000), "1 KiB/s");
        stats.received("cache01-long-node-name.example.invalid", 512, 1024, 2000);
        String cropped = stats.label(3072, MIB, 2000);
        contains(cropped, "cache01");
        excludes(cropped, ".invalid");
    }

    private static void largeCounters() {
        RouteStats stats = new RouteStats();
        stats.started("edge", 0);
        for (int i = 0; i < 2048; i++) stats.received("edge", MIB, MIB, 1000);
        stats.received("edge", 2 * MIB, 2 * MIB, 2000);
        String label = stats.label(2050L * MIB, 4100L * MIB, 2000);
        contains(label, "1025.0 MiB/s");
        contains(label, "约剩 2秒");
    }

    private static void equal(String expected, String actual) {
        if (!expected.equals(actual)) throw new AssertionError(expected + " != " + actual);
    }

    private static void contains(String label, String text) {
        if (!label.contains(text)) throw new AssertionError("Missing " + text + " in " + label);
    }

    private static void excludes(String label, String text) {
        if (label.contains(text)) throw new AssertionError("Unexpected " + text + " in " + label);
    }
}
