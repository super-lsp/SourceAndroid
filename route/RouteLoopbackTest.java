package com.sourceandroid.route;

import com.sun.net.httpserver.HttpServer;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicIntegerArray;

/** Host-side integration test. No Steam account, Internet traffic or external data. */
public final class RouteLoopbackTest {
    private static final int COUNT = 48;
    private static final byte[] BLOCK = new byte[64 * 1024];

    private static long transfer(ExecutorService workers, List<URL> urls, boolean adaptive) throws Exception {
        Object session = new Object();
        AtomicIntegerArray counts = new AtomicIntegerArray(2);
        List<Future<Integer>> tasks = new ArrayList<>();
        long start = System.nanoTime();
        for (int i = 0; i < COUNT; ++i) {
            tasks.add(workers.submit(() -> {
                URL url = (adaptive ? RouteBridge.order(session, urls) : urls).get(0);
                int index = url == urls.get(0) ? 0 : 1;
                HttpURLConnection c = (HttpURLConnection) url.openConnection(java.net.Proxy.NO_PROXY);
                c.setConnectTimeout(3000);
                c.setReadTimeout(4000);
                c.setRequestProperty("Connection", "close");
                if (adaptive) RouteBridge.start(session, url, "node" + index + ".test", BLOCK.length);
                try (InputStream in = c.getInputStream()) {
                    int n, received = 0;
                    byte[] buffer = new byte[8192];
                    while ((n = in.read(buffer)) != -1) received += n;
                    if (received != BLOCK.length) throw new AssertionError("Truncated block");
                    counts.incrementAndGet(index);
                    if (adaptive) RouteBridge.success(received);
                    return received;
                } finally {
                    c.disconnect();
                    if (adaptive) RouteBridge.cancel();
                }
            }));
        }
        int received = 0;
        for (Future<Integer> f : tasks) received += f.get();
        long ms = (System.nanoTime() - start) / 1_000_000;
        if (received != COUNT * BLOCK.length) throw new AssertionError("Missing payload");
        System.out.println((adaptive ? "adaptive " : "first    ") + ms + " ms, node requests "
                + counts + ", " + received + " bytes, " + RouteBridge.label(received, 2L * received, true));
        RouteBridge.close(session);
        int fast = urls.get(0).getPath().equals("/slow") ? 1 : 0;
        if (adaptive && counts.get(fast) < COUNT * 3 / 4) throw new AssertionError("No migration");
        return ms;
    }

    public static void main(String[] args) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        ExecutorService http = Executors.newFixedThreadPool(4);
        ExecutorService workers = Executors.newFixedThreadPool(4);
        server.setExecutor(http);
        server.createContext("/", exchange -> {
            try {
                Thread.sleep(exchange.getRequestURI().getPath().equals("/slow") ? 320 : 40);
                exchange.sendResponseHeaders(200, BLOCK.length);
                exchange.getResponseBody().write(BLOCK);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                exchange.close();
            }
        });
        server.start();
        try {
            String address = "http://127.0.0.1:" + server.getAddress().getPort();
            URL a = new URL(address + "/slow"), b = new URL(address + "/fast");
            for (List<URL> order : Arrays.asList(Arrays.asList(a, b), Arrays.asList(b, a))) {
                System.out.println("First endpoint " + order.get(0).getPath());
                long fixed = transfer(workers, order, false);
                long chosen = transfer(workers, order, true);
                if (order.get(0) == a && chosen * 2 >= fixed) throw new AssertionError("Slow node still dominates");
            }
        } finally {
            server.stop(0);
            workers.shutdownNow();
            http.shutdownNow();
        }
    }
}
