package com.sourceandroid.route;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.FutureTask;

/** Exercise the same signatures used from the two SteamSession callbacks. */
public final class RouteBridgeTest {
    static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static void fallback() {
        Object key = new Object();
        List<Integer> nodes = Arrays.asList(0, 1, 2, 3, 4, 5, 6, 7);
        check(RouteBridge.order(key, nodes).get(0) == 0);
        RouteBridge.start(key, nodes.get(0), "working", 65536);
        RouteBridge.success(65536);
        List<Integer> ordered = RouteBridge.order(key, nodes);
        check(ordered.get(0) == 1 && ordered.get(1) == 0 && nodes.get(0) == 0);
        check(ordered.size() == nodes.size() && ordered.containsAll(nodes));
        boolean reachable = false;
        for (int i = 0; i < 6; ++i) {
            if (ordered.get(i) == 0) reachable = true;
        }
        if (!reachable) throw new AssertionError("Working CDN omitted from all six attempts");
        RouteBridge.close(key);
    }

    public static void main(String[] args) throws Exception {
        fallback();
        Object session = new Object();
        List<String> hosts = Arrays.asList("cache1.test", "cache2.test", "cache3.test", "cache4.test");
        check(RouteBridge.label(0, 100, true).isEmpty());
        RouteBridge.resetProgress();
        check(RouteBridge.order(session, hosts).get(0) == hosts.get(0));
        RouteBridge.start(session, hosts.get(0), hosts.get(0), 512);
        RouteBridge.cancel(); // in-place authorization refresh
        RouteBridge.start(session, hosts.get(0), hosts.get(0), 512);
        RouteBridge.success(1024);
        check(RouteBridge.label(1, 2048, true).contains("cache1.test"));
        check(RouteBridge.label(1, 2048, false).isEmpty());
        check(RouteBridge.label(2048, 2048, true).isEmpty());
        RouteBridge.resetProgress();
        check(RouteBridge.label(1, 2048, true).isEmpty());
        RouteBridge.start(session, hosts.get(0), hosts.get(0), 4096);
        RouteBridge.failed();
        check(RouteBridge.order(session, hosts).get(0) != hosts.get(0));
        RouteBridge.close(session);
        check(RouteBridge.label(1, 2048, true).isEmpty());

        CyclicBarrier allStarted = new CyclicBarrier(4);
        java.util.ArrayList<FutureTask<Integer>> tasks = new java.util.ArrayList<>();
        for (int i = 0; i < 4; i++) {
            FutureTask<Integer> f = new FutureTask<>(() -> {
                int index = hosts.indexOf(RouteBridge.order(session, hosts).get(0));
                String host = hosts.get(index);
                RouteBridge.start(session, host, host, 1048576);
                allStarted.await(5, java.util.concurrent.TimeUnit.SECONDS);
                RouteBridge.success(2097152);
                return index;
            });
            tasks.add(f);
            new Thread(f).start();
        }
        java.util.HashSet<Integer> seen = new java.util.HashSet<>();
        for (FutureTask<Integer> f : tasks) seen.add(f.get());
        check(seen.size() == 4);
        check(RouteBridge.label(0, 100, true).contains("cache"));
        RouteBridge.start(session, hosts.get(0), hosts.get(0), 100);
        RouteBridge.cancel();
        RouteBridge.close(session);
        RouteBridge.success(100);
        check(RouteBridge.label(0, 100, true).isEmpty());
        System.out.println("PASS: four workers, stats, retry, reset, cancellation, close");
    }
}
