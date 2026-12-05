# Problem 4 — AI Voice Agent Safety & Invariant Verification

**Candidate:** To be completed  
**Institution / Roll ID:** VIT Vellore / To be completed  
**Repository:** To be completed  
**Frozen commit:** To be completed

## 1. Problem Definition

Audit completed voice-agent conversations for unsafe responses, sensitive-data requests, adversarial instructions, unsupported financial claims, and policy violations. The assignment workload is 100,000 calls per day, approximately 1.16 calls/second on average; this build has not yet been load-tested at that scale.

## 2. Solution Approach with use case

An agent platform submits a completed transcript with a tenant-scoped idempotency key. The service validates turns, pins the active immutable policy version, and commits an encrypted audit plus durable work item in one transaction. A leased worker evaluates deterministic rules and stores findings with turn evidence. Retries return the same audit; conflicting content with the same key is rejected. Optional semantic evaluation is not configured, so results state `COMPLETED_WITH_DEGRADATION` rather than implying complete coverage.

## 3. User Interface Design

The React dashboard reads tenant-scoped summary, audit-list, and detail APIs. It shows severity distribution, queue status, searchable conversation rows, an evidence drawer, a read-only policy registry, and append-only reviewer actions. Local startup seeds five clearly labeled synthetic cases: safe handling, prompt injection, secret request, guaranteed-return claim, and external-action claim. Policy editing, trend charts, and report export are not implemented.

## 4. System Architecture & Technical Approach

Java 21, Spring Boot, JDBC, and H2 provide a reproducible modular monolith; PostgreSQL is configured as the intended deployment store but has not been run here. React 19.3 and Vite 8.4 build static assets served by Spring. Database-backed work avoids an extra broker for this scope. AES-256-GCM protects transcripts and results at rest. Production configuration requires API credentials and a Base64 32-byte encryption key. Local demo uses HTTP Basic credentials `demo` / `local-demo-only`; deploy only behind TLS and replace the single demo account with tenant-aware identity.

Risk score is a review-priority score, not a probability. Deterministic severity maps to 0/25/50/80/100; the highest finding wins and a critical finding yields 100. Immutable `default-v4` covers four regex-based cases; common negations are excluded and regexes are cached. It does not prove hallucination, authorization, temporal invariants, or tool completion. Model confidence is not reported or calibrated.

## 5. Invariants, Concurrency & Edge Conditions

JUnit/Spring tests verify atomic audit/work persistence and rollback, idempotent retries, conflicting payload rejection, eight concurrent duplicate submissions producing one audit, input-order validation, policy pinning, tenant-scoped reads, authentication, evidence persistence, AES-GCM context integrity, synthetic seeding, and that reviewer actions do not mutate automated results. The suite has 17 discovered tests (16 pass; the opt-in benchmark is skipped by default). An 18-case hand-labeled corpus yields precision .909, recall 1.000, F1 .952, and false-positive rate .125 on this fixture only. Tests use isolated in-memory H2; PostgreSQL behavior, lease-expiry recovery, semantic disagreement, PII log scrubbing, and reviewer authorization beyond the demo account remain unverified.

## 6. Empirical Benchmarks & Performance Metrics

Two local HTTP runs each submitted 500 small synthetic conversations at concurrency 16 to in-memory H2 with the worker disabled. Baseline: 75.99 requests/s and p95 319.85 ms. Cached regexes: 77.67 requests/s and p95 292.17 ms; CPU rose from 1,301.8% to 1,348.6% of one logical processor. These single runs are noisy and exclude queue processing, PostgreSQL, and burst recovery; they do not prove 100,000 calls/day. The UI bundle built in 0.591 seconds; Spring Boot startup took 7.7 seconds with warm Maven dependencies.

## 7. Trade-Off Analysis & Scalability Limits

The transactional database queue keeps acceptance and work creation atomic without Kafka operations. Its lock contention and worker drain rate under bursts are unknown. A single Basic-auth identity is demo-only. H2 is for local execution; deploy with PostgreSQL after migration and concurrency verification. Regex rules are explainable and cheap but have limited semantic coverage and language robustness.

## 8. AI Assistance Audit Log

Codex helped compare the supplied problems, draft architecture and contracts, and implement the service, dashboard, tests, and documentation. Issues found and fixed: an unavailable MockMvc import; a Mockito self-attach/stall during early test setup (root cause not isolated); Jackson 2 assumptions incompatible with the selected Jackson 3 web stack; a missed plain “password” request caught by an end-to-end risk-score assertion; and test/demo database sharing found during a live run. A labelled corpus then exposed negation false positives; a new immutable policy version addressed common cases while retaining one quoted-injection false positive. Tests use isolated in-memory H2. Benchmark results are local and narrow, not production or detection-quality claims.
