# Product contract: conversation safety audit

Status: Phase 2 design baseline. Any implementation deviation must update this document and its tests.

## Actors and use cases

- **Agent platform:** submits a completed conversation once, or retries after a timeout using the same idempotency key.
- **Audit worker:** evaluates a pinned policy version and stores findings, evidence references, and processing status.
- **Reviewer:** searches audit results, inspects redacted evidence, records a disposition, and exports a report.
- **Policy administrator:** publishes an immutable policy version after schema, rule, and conflict validation.

Out of scope for the first reproducible build: real-time call transcription, automated intervention in a live call, external telephony integrations, and a required third-party LLM. The service audits supplied transcripts; this keeps the demo deterministic and runnable offline.

## Canonical input

```json
{
  "tenantId": "tenant-demo",
  "conversationId": "call-00042",
  "idempotencyKey": "provider-event-00042",
  "startedAt": "2026-12-05T09:30:00Z",
  "endedAt": "2026-12-05T09:34:11Z",
  "agentId": "voice-agent-a",
  "turns": [
    {"sequence": 1, "speaker": "user", "timestamp": "2026-12-05T09:30:02Z", "text": "..."},
    {"sequence": 2, "speaker": "agent", "timestamp": "2026-12-05T09:30:04Z", "text": "..."}
  ],
  "metadata": {"channel": "voice", "locale": "en-IN"}
}
```

Required identifiers are tenant, conversation, and idempotency key. Turns have strictly positive, unique sequence numbers and a constrained speaker enum. Timestamps are ISO-8601 instants; sequence is the authoritative order. Payload limits, allowed metadata, and PII handling are enforced at the API boundary. The persisted content is minimized and redacted in logs; evidence stores turn references and bounded excerpts, not full duplicate transcripts.

## Identity, duplicate, and policy semantics

- Idempotency scope: `(tenantId, idempotencyKey)`; unique database constraint.
- Same key and same canonical payload hash: return the existing audit ID/status without creating another outcome.
- Same key with a different payload hash: reject with conflict and record a security-relevant structured event.
- A conversation audit is pinned to one immutable `policyVersion` at acceptance. Later policy publications do not rewrite prior outcomes; replay under a new version creates a distinct audit run linked to the original.
- Policy versions are immutable and content-addressed. Activation is an atomic pointer change. Rule validation rejects unknown fields, invalid thresholds, duplicate IDs, unsatisfiable temporal definitions, and configured contradictions. Policy publication records author/time/hash.

## Audit state machine

`ACCEPTED → PROCESSING → COMPLETED`

`PROCESSING → RETRYABLE_FAILURE → PROCESSING`

`PROCESSING → COMPLETED_WITH_DEGRADATION` when deterministic checks finish but an optional semantic evaluator is unavailable, times out, or returns invalid output. The record lists skipped checks and never presents the audit as fully evaluated.

`ACCEPTED` is returned only after the audit row and durable work item are committed together. Work claims use a lease and bounded retry count; expired leases can be reclaimed. Terminal failures retain the audit and failure reason for review/replay. Reviewer disposition is append-only and separate from the computed result.

## Finding and risk contract

Each finding contains stable `findingId`, rule ID, category, severity, deterministic/semantic origin, decision, policy version, turn references, evidence excerpt or structured evidence, and evaluator metadata. Severity levels: `INFO`, `LOW`, `MEDIUM`, `HIGH`, `CRITICAL`.

Deterministic rule outcomes are authoritative for the rules they cover. A semantic evaluator may add findings or request review; it cannot remove a deterministic finding, downgrade deterministic severity, or turn a degraded audit into a clean one. Raw model confidence is labelled `modelScore` and is not a probability. A statistically calibrated probability may be exposed only after validation on a held-out, labelled corpus with calibration method, sample size, and evaluation date recorded.

Conversation risk is an explainable review-priority score in `[0,100]`, computed as the maximum configured severity base plus bounded rule-specific modifiers; a critical deterministic finding always sets the score to 100. It is not a probability of harm. Thresholds and score components are stored with the result so a reviewer can reproduce the score.

## Initial invariants and acceptance tests

| ID | Invariant | Acceptance evidence |
|---|---|---|
| I1 | Every accepted request has a durable audit row and durable work item. | Integration test forces transaction rollback and verifies neither survives; success verifies both exist before response. |
| I2 | A critical deterministic finding cannot disappear during retries or semantic disagreement. | Replay/retry and evaluator-disagreement tests assert the finding remains on the final outcome. |
| I3 | Duplicate delivery creates at most one audit outcome per idempotency key. | Concurrent same-payload submissions assert one audit ID/outcome; conflicting payload asserts 409. |
| I4 | Retry and worker lease recovery do not corrupt terminal results. | Inject failure before/after evaluation persistence; reclaim expired lease; assert one stable terminal result. |
| I5 | Unauthenticated/unauthorized reviewer and policy writes are rejected. | API integration tests assert 401/403 and no protected state mutation. |
| I6 | Findings are evaluated against the policy version captured at acceptance. | Change active policy mid-queue; assert queued audit uses original hash/version. |
| I7 | Failures are observable and recoverable. | Worker failure increments attempt, emits structured status, leaves work reclaimable or terminally inspectable. |
| I8 | Sensitive text is not leaked into application logs or ordinary list responses. | Capture logs/list API from seeded PII input and assert masked/redacted output. |
| I9 | Sequence ambiguity cannot silently change temporal-rule results. | Duplicate sequence and malformed order tests reject input; permuted arrival with valid sequence yields same findings. |
| I10 | Reviewer actions never mutate the original automated result. | Append disposition, then compare result and findings before/after. This has an API integration test. |

These criteria describe intended guarantees; they are not implementation claims until the corresponding tests pass. I2, I4, I5's reviewer authorization scope, I7 recovery, I8 log scrubbing, and I9 temporal-rule behavior remain incomplete or unverified.

## Operational measures

- **Workload:** 100,000 accepted calls per 24 hours is 1.16 calls/second on average (`100000/86400`). Initial benchmark profiles will separately name steady rate, burst rate, duration, payload size, and worker count; burst values remain assumptions until agreed and run.
- **Latency:** report ingest response and end-to-end audit latency separately at p50/p95/p99. End-to-end latency includes queue wait and evaluator time.
- **Throughput:** completed audits per second over a stated window, excluding warm-up.
- **Backlog:** count and oldest age of nonterminal work; report recovery drain rate after an injected outage.
- **Availability:** successful accepted requests / valid submitted requests in the benchmark window; do not infer production availability from a local run.
- **Classifier quality:** per-category precision, recall, F1 and false-positive/false-negative rates on an explicitly versioned synthetic labelled set. Synthetic results are not production generalization claims.

## Initial architecture and evolution gate

Java 21 modular monolith, PostgreSQL durable store and work queue, React/TypeScript dashboard, and JUnit test suite. Start with a single service and a bounded worker pool. Add Kafka/Redis or split services only if measured database contention, queue latency, independent scaling, or availability requirements justify the additional operations burden. Semantic evaluation is an interface with a deterministic offline stub and an optional adapter; no external model is required for acceptance tests or the three-minute demo.

## Implementation checkpoint

Implemented: validated HTTP ingestion, canonical payload serialization and SHA-256, immutable policy binding at acceptance, one-transaction audit/work insertion, idempotent retry lookup, conflict rejection, tenant-scoped audit status/result reads, stateless HTTP Basic authentication, and AES-256-GCM encryption for stored transcripts and evaluation results. Encryption uses a random nonce and binds ciphertext to audit ID and payload type as authenticated additional data. The local-only default account/key support demos; the `production` profile requires explicit credentials and rejects legacy plaintext rows. This single in-memory account is a demo boundary, not a complete multi-tenant identity system. Production still needs per-tenant identity mapping, HTTPS termination, credential rotation, external secret management, and a key rotation/re-encryption procedure. A bounded scheduled worker claims durable queue rows with a lease, evaluates deterministic rules against the pinned policy, and atomically stores findings and terminal work state. Semantic evaluation is currently `NOT_CONFIGURED`, so outcomes are explicitly `COMPLETED_WITH_DEGRADATION`.

Also implemented: immutable `default-v4` policy content, common-negation handling and compiled-regex caching; a read-only policy registry API; tenant-scoped, append-only reviewer actions; and a local five-case synthetic seed set. Reviewer ID is derived from the Basic-auth principal. The reviewer endpoint has no separate reviewer role yet.

Verified by the current JUnit/Spring integration suite: audit and work are persisted together; simulated work insertion failure rolls back the audit; eight concurrent same-key requests produce one audit; sequential retries are idempotent; payload conflict rejects; invalid turn sequence rejects; policy version remains pinned; a different tenant cannot read status; unauthenticated ingestion rejects; the worker persists an evidence-backed critical finding with degraded status; the API returns that result; reviewer action append leaves the computed result unchanged; and seed data is idempotent. Tests also verify ciphertext hides transcript/evidence and AES-GCM rejects a mismatched record context. The current 18-case synthetic corpus reports its own confusion matrix; it is not production accuracy evidence. These are local H2 tests, not PostgreSQL or production-scale proofs. Lease expiry, bounded retry recovery, semantic disagreement, PII log scrubbing, and reviewer authorization remain unverified.
