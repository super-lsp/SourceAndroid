package com.sourceandroid.route;

/** Plain JDK regression tests with simulated calls from the four download workers. */
public final class RoutePolicyTest {
    private static final int MIB = 1024 * 1024;

    public static void main(String[] args) {
        startupBurst();
        compressedThroughput();
        changingConditions();
        balanceAndCancellation();
        stalledTransfers();
        retryAndRecovery();
        boundedExploration();
        fastBursts();
        tinyChunksOnly();
        smallOrChangedList();
        System.out.println("RoutePolicyTest: 10 scenarios passed");
    }

    private static void startupBurst() {
        RoutePolicy policy = new RoutePolicy();
        // Even if all four workers choose before any starts, use distinct servers.
        for (int i = 0; i < 4; i++) equal(i, policy.choose(12, 0));
        for (int i = 0; i < 4; i++) policy.started(i, 0);
        policy.success(2, 100, MIB, 100);
        for (int i = 0; i < 10; i++) {
            equal(2, policy.choose(12, 100 + i * 100));
            policy.started(2, 100 + i * 100);
            policy.success(2, 100, MIB, 200 + i * 100);
        }
    }

    private static void compressedThroughput() {
        RoutePolicy policy = new RoutePolicy();
        equal(0, start(policy, 2, 0));
        equal(1, start(policy, 2, 0));
        policy.success(0, 100, MIB / 8, 100);
        policy.success(1, 250, MIB, 250);
        // Server 1 completed later but transferred more bytes per second.
        equal(1, start(policy, 2, 250));
        policy.success(1, 800, 1024, 1050);
        equal(1, start(policy, 2, 1050));
        policy.success(1, 0, 8, 1050);
        equal(1, policy.choose(2, 1050));
    }

    private static void changingConditions() {
        RoutePolicy policy = pair(200, 100);
        equal(1, start(policy, 2, 200));
        policy.success(1, 4000, MIB, 4200);
        equal(0, policy.choose(2, 4200));
    }

    private static void balanceAndCancellation() {
        RoutePolicy policy = pair(100, 120);
        equal(0, start(policy, 2, 120));
        equal(1, start(policy, 2, 120));
        equal(0, start(policy, 2, 120));
        equal(1, policy.choose(2, 120));
        policy.cancelled(0);
        equal(0, policy.choose(2, 120));
    }

    private static void stalledTransfers() {
        RoutePolicy policy = pair(50, 600);
        equal(0, start(policy, 2, 600));
        equal(0, policy.choose(2, 650));
        equal(1, policy.choose(2, 10000));

        RoutePolicy burst = new RoutePolicy();
        for (int i = 0; i < 4; i++) equal(i, start(burst, 5, 0));
        burst.failed(3, 10000);
        // Three workers are still waiting and one failed. Try an unused server.
        equal(4, burst.choose(5, 10000));
    }

    private static void retryAndRecovery() {
        RoutePolicy policy = new RoutePolicy();
        equal(0, start(policy, 2, 0));
        policy.failed(0, 100);
        policy.started(1, 100); // Existing retry path skips choose().
        policy.success(1, 100, MIB, 200);
        long now = 200;
        for (int i = 0; i < 80; i++) {
            equal(1, start(policy, 2, now));
            now += 100;
            policy.success(1, 100, MIB, now);
        }
        now += 120000;
        boolean recovered = false;
        for (int i = 0; i < 64; i++) {
            int index = start(policy, 2, now);
            if (index == 0) {
                policy.success(0, 25, MIB, now + 25);
                equal(0, policy.choose(2, now + 25));
                recovered = true;
                break;
            }
            now += 100;
            policy.success(1, 100, MIB, now);
        }
        if (!recovered) throw new AssertionError("No recovery probe");
    }

    private static void boundedExploration() {
        RoutePolicy policy = new RoutePolicy();
        for (int i = 0; i < 4; i++) equal(i, start(policy, 6, 0));
        policy.success(0, 100, MIB, 100);
        for (int i = 1; i < 4; i++) policy.success(i, 2000, MIB, 2000);
        long now = 2000;
        int probes = 0;
        boolean sampled4 = false, sampled5 = false;
        for (int i = 0; i < 256; i++) {
            int index = start(policy, 6, now);
            if (index != 0) probes++;
            if (index == 4) sampled4 = true;
            if (index == 5) sampled5 = true;
            int latency = index == 0 ? 100 : 2000;
            now += latency;
            policy.success(index, latency, MIB, now);
        }
        if (!sampled4 || !sampled5 || probes > 16)
            throw new AssertionError("Missing or excessive exploration: " + probes);
    }

    private static void fastBursts() {
        RoutePolicy policy = pair(1, 500);
        // A burst of 1000 chunks in one second shouldn't trigger extra sampling.
        for (long now = 500; now < 1500; now++) {
            equal(0, start(policy, 2, now));
            policy.success(0, 1, MIB, now + 1);
        }
    }

    private static void tinyChunksOnly() {
        RoutePolicy policy = new RoutePolicy();
        equal(0, start(policy, 3, 0));
        equal(1, start(policy, 3, 0));
        equal(2, start(policy, 3, 0));
        policy.success(1, 10, 512, 10);
        policy.success(2, 120, 1024, 120);
        policy.success(0, 500, 1024, 500);
        // With no throughput samples yet, prefer the most responsive host.
        equal(1, start(policy, 3, 500));
        policy.success(1, 200, MIB, 700);
        equal(1, policy.choose(3, 700));
    }

    private static void smallOrChangedList() {
        RoutePolicy policy = pair(200, 100);
        equal(1, start(policy, 2, 200));
        equal(0, start(policy, 1, 200));
        policy.success(1, 100, MIB, 300); // Late completion from the old list.
        policy.failed(0, 300);
        equal(0, start(policy, 1, 300));
        policy.success(0, 0, 1, 300);
        equal(0, start(policy, 2, 300));
        policy.failed(0, 400);
        equal(1, start(policy, 2, 400));
        policy.failed(1, 500);
        equal(0, policy.choose(2, 500)); // All unavailable: earliest retry.
    }

    private static RoutePolicy pair(int firstMs, int secondMs) {
        RoutePolicy policy = new RoutePolicy();
        equal(0, start(policy, 2, 0));
        equal(1, start(policy, 2, 0));
        int faster = firstMs < secondMs ? 0 : 1;
        int early = Math.min(firstMs, secondMs);
        int late = Math.max(firstMs, secondMs);
        policy.success(faster, early, MIB, early);
        policy.success(1 - faster, late, MIB, late);
        return policy;
    }

    private static int start(RoutePolicy policy, int count, long now) {
        int index = policy.choose(count, now);
        policy.started(index, now);
        return index;
    }

    private static void equal(int expected, int actual) {
        if (actual != expected) throw new AssertionError("Expected server " + expected + ", got " + actual);
    }
}
