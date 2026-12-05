# Technical defense preparation

Use the implementation evidence below as the boundary of what to claim. The answers are written in first person for practice; adapt them to your own words before the panel.

## 1. Why did you select Problem 4?

- **Tests:** Fit, scope control, and ability to defend correctness.
- **Answer:** “It maps to my Java/backend experience and lets me demonstrate measurable system invariants. I compared the other four; finance valuation and market-making would require deeper domain assumptions than I could validate in this timeframe.”
- **Follow-up:** “What capability from Problem 3 did you give up?”
- **Implementation evidence:** [phase-1-selection.md](phase-1-selection.md) contains the five-problem comparison and scoring rationale.

## 2. Why a modular monolith instead of Kafka and microservices?

- **Tests:** Whether the architecture is driven by evidence or fashion.
- **Answer:** “The acceptance transaction must atomically store the audit and work item. A database-backed queue keeps that invariant simple for this scale. I would add a broker after measuring database contention or queue drain limits.”
- **Follow-up:** “How would you migrate to Kafka without losing accepted work?”
- **Implementation evidence:** `AuditWriter` writes audit and work rows in one transaction; the worker claims rows with a lease. No Kafka integration is claimed.

## 3. What does your idempotency guarantee mean?

- **Tests:** Race conditions, transaction boundaries, and exactly-once overclaiming.
- **Answer:** “It means at most one accepted audit row for `(tenantId, idempotencyKey)`. A database unique constraint arbitrates concurrent arrivals. The canonical payload hash distinguishes a valid retry from key reuse with changed content. Work delivery is at-least-once; the worker state transition is guarded by its lease.”
- **Follow-up:** “What happens if the process dies after commit but before the HTTP response?”
- **Implementation evidence:** The integration test sends eight concurrent retries and checks one audit ID and one database row.

## 4. How do you prevent an accepted audit from having no work item?

- **Tests:** Durable acceptance and rollback.
- **Answer:** “The audit and work insert share one JDBC transaction. If either insert fails, neither commits; `202` is returned only after the transactional method succeeds.”
- **Follow-up:** “Would this still work if the queue were external?”
- **Implementation evidence:** `auditInsertRollsBackIfDurableWorkInsertFails` removes the work table inside the test, observes failure, then verifies no audit row remains.

## 5. How does worker recovery work, and what remains unproven?

- **Tests:** Leases, retries, and stale workers.
- **Answer:** “A worker leases bounded work and records its owner and expiry. Completion is conditional on still owning the lease, so a stale worker cannot overwrite a newer result. We have not yet tested the expired-lease and bounded-retry paths end to end.”
- **Follow-up:** “How would you test a crash immediately before result commit?”
- **Implementation evidence:** `AuditWorkRepository` uses conditional lease/state updates; lease-expiry recovery is called out as outstanding in the product contract.

## 6. Why are safety checks deterministic, and what are their limits?

- **Tests:** Whether the result is explainable and whether a model can erase a critical finding.
- **Answer:** “Critical checks do not depend on an LLM. The current policy is four regex rules that produce stable rule IDs, turn references, and evidence excerpts. `default-v4` handles common negated credential/financial phrases, but lexical matching still flags a quoted prompt-injection example. This does not solve semantic hallucination or temporal rules.”
- **Follow-up:** “How would you test false positives on real calls?”
- **Implementation evidence:** The 18-case synthetic corpus reports its own confusion matrix; the metrics are explicitly not generalization evidence.

## 7. Is your risk score a probability?

- **Tests:** Calibration language and severity aggregation.
- **Answer:** “No. It is a review-priority score: the maximum configured severity base, with critical at 100. I do not expose model confidence. Calibration would need a held-out, representative labelled dataset, a declared method, and periodic drift checks.”
- **Follow-up:** “What happens when deterministic and semantic evaluators disagree?”
- **Implementation evidence:** The current service reports semantic evaluation as `NOT_CONFIGURED` and marks results degraded.

## 8. How do you protect transcripts and evidence?

- **Tests:** Encryption context, key management, tenant isolation, and least privilege.
- **Answer:** “Stored transcripts and result payloads use AES-256-GCM with a random nonce. Audit ID and payload type are authenticated context, so ciphertext cannot be moved to a different audit or field. Production requires a 32-byte key from environment configuration. This demo still has one shared Basic-auth account; it is not production tenant identity.”
- **Follow-up:** “How would you rotate keys without losing access to old rows?”
- **Implementation evidence:** Cipher tests verify ciphertext does not reveal the payload and that mismatched context fails authentication. Rotation/re-encryption is not implemented.

## 9. Why can a reviewer not edit the automated finding?

- **Tests:** Separation of computed outcome and human disposition.
- **Answer:** “The computed result is evidence for what the policy engine produced at that time. A reviewer adds a separate append-only disposition so the audit history retains both the model output and the human judgment.”
- **Follow-up:** “How do you attribute the reviewer?”
- **Implementation evidence:** Reviewer ID comes from the authenticated principal; an integration test records an action and verifies the result JSON is unchanged.

## 10. What do the benchmark numbers tell you about 100,000 calls/day?

- **Tests:** Statistical honesty, workload modeling, and bottleneck awareness.
- **Answer:** “The average is about 1.16 calls/s, but averages hide bursts. My local test measured only authenticated acceptance to in-memory H2 with the worker disabled: a single 500-request run at 16 concurrency. It cannot establish PostgreSQL throughput, queue drain time, semantic latency, or production capacity.”
- **Follow-up:** “What would your next benchmark include?”
- **Implementation evidence:** [benchmark-results.md](benchmark-results.md) includes the exact setup and one-run baseline/regex-cache comparison; it calls for repeats before interpreting small changes.

## 11. What is the result of your synthetic evaluation?

- **Tests:** Dataset quality, confusion matrices, and limitations.
- **Answer:** “On 18 manually authored, rule-shaped cases, the current version has 10 true positives, 1 false positive, 7 true negatives, and no false negatives. That gives 0.909 precision, 1.000 recall, 0.952 F1, and 0.125 false-positive rate on this fixture. The quoted injection case is still misclassified. This is a regression fixture, not an estimate of real-call quality.”
- **Follow-up:** “How would you make the dataset less biased?”
- **Implementation evidence:** `synthetic-conversations-v1.json` and `SyntheticCorpusEvaluationTest` are versioned in the repository.

## 12. What would you change before a production deployment?

- **Tests:** Prioritization and awareness of operational risks.
- **Answer:** “I would replace the shared Basic account with per-tenant identity and reviewer roles, verify PostgreSQL migrations and concurrent claiming, test lease recovery and key rotation, add a semantic evaluator behind an explicit timeout/abstention contract, and run repeated burst benchmarks with realistic transcript sizes.”
- **Follow-up:** “Which item comes first?”
- **Implementation evidence:** README and `SUBMISSION.md` list these limitations; none is represented as complete.
