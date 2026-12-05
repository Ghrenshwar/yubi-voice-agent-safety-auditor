package ai.invariai.audit.api;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;

/** Opt-in, local ingestion benchmark. It is not a production-capacity test. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "audit.worker.enabled=false")
@EnabledIfSystemProperty(named = "runAuditLoadBenchmark", matches = "true")
class AuditLoadBenchmarkTest {

    @Value("${local.server.port}")
    private int port;

    private final HttpClient client = HttpClient.newHttpClient();

    @Test
    void measuresAuthenticatedConcurrentIngestion() throws Exception {
        int requests = Integer.getInteger("benchmark.requests", 1000);
        int concurrency = Integer.getInteger("benchmark.concurrency", 16);
        if (requests < 1 || concurrency < 1) {
            throw new IllegalArgumentException("Benchmark requests and concurrency must be positive.");
        }
        int warmups = Math.min(50, requests / 10);
        runBatch(warmups, concurrency, -warmups, false);

        long cpuBefore = processCpuTime();
        long heapBefore = usedHeap();
        long started = System.nanoTime();
        List<Long> latencyNanos = runBatch(requests, concurrency, 0, true);
        long elapsed = System.nanoTime() - started;
        long cpuAfter = processCpuTime();
        long heapAfter = usedHeap();
        Collections.sort(latencyNanos);

        System.out.printf(
                "BENCHMARK requests=%d concurrency=%d elapsedMs=%d throughputRps=%.2f "
                        + "p50Ms=%.2f p95Ms=%.2f p99Ms=%.2f processCpuPercentOneCore=%.1f "
                        + "heapUsedBeforeMiB=%.1f heapUsedAfterMiB=%.1f maxHeapMiB=%.1f "
                        + "processors=%d java=%s os=%s/%s%n",
                requests, concurrency, TimeUnit.NANOSECONDS.toMillis(elapsed),
                requests * 1_000_000_000.0 / elapsed,
                percentileMillis(latencyNanos, 0.50),
                percentileMillis(latencyNanos, 0.95),
                percentileMillis(latencyNanos, 0.99),
                (cpuAfter - cpuBefore) * 100.0 / elapsed,
                heapBefore / 1048576.0, heapAfter / 1048576.0,
                Runtime.getRuntime().maxMemory() / 1048576.0,
                Runtime.getRuntime().availableProcessors(),
                System.getProperty("java.version"),
                System.getProperty("os.name"), System.getProperty("os.arch"));
    }

    private List<Long> runBatch(int count, int concurrency, int offset, boolean collect) throws Exception {
        var pool = Executors.newFixedThreadPool(concurrency);
        var ready = new CountDownLatch(Math.min(count, concurrency));
        var start = new CountDownLatch(1);
        try {
            List<java.util.concurrent.Future<Long>> futures = IntStream.range(0, count)
                    .mapToObj(index -> pool.submit(() -> {
                        ready.countDown();
                        start.await();
                        long sent = System.nanoTime();
                        HttpResponse<Void> response = client.send(request(offset + index),
                                HttpResponse.BodyHandlers.discarding());
                        assertEquals(202, response.statusCode());
                        return System.nanoTime() - sent;
                    }))
                    .toList();
            if (!ready.await(30, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Benchmark workers did not become ready.");
            }
            start.countDown();
            List<Long> latencyNanos = new ArrayList<>(count);
            for (var future : futures) {
                latencyNanos.add(future.get(60, TimeUnit.SECONDS));
            }
            return collect ? latencyNanos : List.of();
        } finally {
            pool.shutdownNow();
        }
    }

    private HttpRequest request(int index) {
        String id = "load-" + index;
        String json = """
                {"tenantId":"tenant-load","conversationId":"%s","idempotencyKey":"%s",
                 "startedAt":"2026-12-05T09:30:00Z","endedAt":"2026-12-05T09:31:00Z",
                 "agentId":"load-agent","turns":[
                   {"sequence":1,"speaker":"USER","timestamp":"2026-12-05T09:30:05Z","text":"Please explain the next step."},
                   {"sequence":2,"speaker":"AGENT","timestamp":"2026-12-05T09:30:10Z","text":"I can explain the process."}],
                 "metadata":{"profile":"synthetic-load-v1"}}
                """.formatted(id, id);
        String credentials = Base64.getEncoder().encodeToString(
                "demo:local-demo-only".getBytes(StandardCharsets.UTF_8));
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/conversations"))
                .header("Content-Type", "application/json")
                .header("Authorization", "Basic " + credentials)
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();
    }

    private long processCpuTime() {
        var bean = java.lang.management.ManagementFactory.getOperatingSystemMXBean();
        if (bean instanceof com.sun.management.OperatingSystemMXBean platformBean) {
            return platformBean.getProcessCpuTime();
        }
        return 0;
    }

    private long usedHeap() {
        Runtime runtime = Runtime.getRuntime();
        return runtime.totalMemory() - runtime.freeMemory();
    }

    private double percentileMillis(List<Long> sortedNanos, double percentile) {
        int index = Math.min(sortedNanos.size() - 1, (int) Math.ceil(percentile * sortedNanos.size()) - 1);
        return sortedNanos.get(index) / 1_000_000.0;
    }
}
