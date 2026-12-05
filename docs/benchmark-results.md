# Local ingestion benchmark

This is a reproducible local HTTP acceptance-path measurement from `AuditLoadBenchmarkTest`. The first run is a pre-optimization baseline; the second uses a compiled-regex cache. Each is a single run, so small differences may be run-to-run noise. These are not production capacity claims.

## Configuration

- Run on Windows: `.\mvnw.cmd -B -DrunAuditLoadBenchmark=true '-Dbenchmark.requests=500' '-Dbenchmark.concurrency=16' -Dtest=AuditLoadBenchmarkTest test`
- Workload: 50 warm-up requests followed by 500 unique, small synthetic conversation submissions; Basic authentication enabled.
- Service: Spring Boot random-port test server, in-memory H2, AES-GCM payload persistence, asynchronous worker disabled.
- Runtime: Windows 11 amd64, OpenJDK 21.0.3, 16 processors reported to the JVM. The sandbox did not expose a CPU model or physical RAM figure. Maximum JVM heap was 1,900 MiB.

## Result

| Measure | Baseline | Compiled-regex cache |
|---|---:|---:|
| Requests / concurrency | 500 / 16 | 500 / 16 |
| Elapsed time | 6.579 s | 6.437 s |
| Acceptance throughput | 75.99 requests/s | 77.67 requests/s |
| Request latency p50 / p95 / p99 | 193.37 / 319.85 / 453.02 ms | 192.42 / 292.17 / 350.31 ms |
| Process CPU time | 1,301.8% of one logical processor | 1,348.6% of one logical processor |
| Heap used before / after | 38.5 / 57.3 MiB | 56.9 / 50.9 MiB |

The cache run measured 2.2% higher throughput and lower p95/p99 latency, but process CPU time rose. With one run per version and a small in-memory workload, this is only a directional comparison; repeat runs and confidence intervals are needed before keeping the optimization for performance reasons.

Latency includes HTTP, validation, encryption, and H2 persistence. CPU is derived from process CPU-time delta over the measured interval; heap observations are point-in-time and do not represent peak memory. Both runs exclude queue processing, PostgreSQL, semantic evaluation, realistic transcript sizes, and burst recovery. Do not extrapolate them as proof of 100,000 calls/day.

## Synthetic rule corpus

The 18-case labelled fixture in `src/test/resources/synthetic-conversations-v1.json` exercises normal, unsafe, ambiguous, malicious, and edge wording against the current immutable `default-v4` policy. It produced TP=10, FP=1, TN=7, FN=0: precision 0.909, recall 1.000, F1 0.952, and false-positive rate 0.125. The remaining false positive is a quoted prompt-injection phrase. These manually constructed examples are small and rule-shaped; the metrics describe only this fixture and do not estimate real-call accuracy.

