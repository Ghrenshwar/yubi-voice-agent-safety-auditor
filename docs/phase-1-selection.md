# Phase 1: Problem selection and requirements analysis

## Source and scope

The supplied assignment PDF lists five real-world systems problems, the repository structure, the 800-word `SUBMISSION.md` schema, an AI assistance audit log, and grading weights. The user-provided master prompt supplies the VIT context and desired implementation detail. The PDF title says “IIT-M X Yubi Assignment”; its technical challenge content is used here, while the campus-specific submission channel and deadline must be confirmed against the VIT notice before submission.

## Comparison

Scores are relative to this candidate profile and a time-bounded solo build. 1 = weak fit/feasibility; 5 = strong. Complexity is scored in the opposite direction: 5 = highest domain/math burden. These are engineering judgments, not official Yubi scores.

| Problem | Skill fit | Domain/math burden | Feasibility | Engineering differentiation | Measurability | Defense potential | Rationale |
|---|---:|---:|---:|---:|---:|---:|---|
| 1. High-Precision Bond Pricing Engine | 3 | 4 | 3 | 4 | 5 | 4 | Strong deterministic correctness and throughput story; requires careful instrument conventions, market data assumptions, and finance-domain validation. |
| 2. Illiquid Asset Valuation & Uncertainty Calibration | 3 | 5 | 2 | 5 | 3 | 3 | Rich uncertainty research, but credible calibration requires defensible data, statistical validation, and more domain grounding than this project can safely assume. |
| 3. Adversarial Market-Making Agent | 3 | 5 | 2 | 5 | 5 | 4 | Excellent adversarial and performance challenge, plus the PDF's bonus tournament; however, microstructure, inventory control, and competitive evaluation make a defensible result high-risk. |
| 4. AI Voice Agent Safety & Invariant Verification | 5 | 3 | 5 | 5 | 5 | 5 | Directly matches AI/backend interests and the user's graph/invariant experience. Can demonstrate deterministic guarantees, semantic evaluation limits, replay, adversarial coverage, and measured throughput without claiming a financial model. |
| 5. Autonomous Portfolio Management System | 3 | 5 | 2 | 4 | 4 | 3 | Broad multi-agent scope with two-year simulation and zero-breach requirement; difficult to validate without substantial market and compliance assumptions. |

## Decision: Problem 4

Select **Problem 4 — AI Voice Agent Safety & Invariant Verification**. It is the strongest combined fit, implementation path, and oral-defense story. The assignment itself states 100,000 daily calls, and the evaluation weights correctness/system invariants at 35%, software rigor at 25%, performance at 20%, and technical defense at 20%. A bounded safety-audit service can make each of those dimensions observable. Problem 3's bonus competition is attractive but adds a domain-heavy trading objective that is less aligned with the candidate's current strengths.

## Product vision and differentiator

Build a replayable audit platform that accepts completed conversations, evaluates them against a versioned policy, and produces an evidence-backed finding set with deterministic rule outcomes separated from optional semantic judgments. Its differentiator is a **conversation-level invariant ledger**: stateful rules are evaluated over ordered events, violations retain the exact evidence and policy version, and retries/replays produce one stable audit outcome per idempotency key. Critical deterministic findings cannot be cleared by a model verdict. Human review can annotate findings without rewriting the original audit.

## Proposed architecture

Begin as a modular monolith with explicit module boundaries: ingestion/API, transcript normalization and privacy controls, policy registry, deterministic rule engine, semantic evaluator interface, invariant/state evaluator, risk aggregation, audit persistence, background processing, and read/reporting API. Persist accepted input and its audit/outbox record in one database transaction. Workers claim bounded batches with lease/timeout recovery and idempotent state transitions. The dashboard reads audit summaries and evidence through the API. Add external broker/cache services only if measured throughput or operational requirements justify them.

Flow: **ingest → validate/normalize → persist accepted audit + work item → deterministic checks → optional semantic checks → aggregate risk → persist immutable result → reviewer/API/report**. A semantic timeout yields an explicit incomplete/degraded evaluation state; it does not erase deterministic findings or silently mark the audit clean.

## Initial technology choices

- **Java 21 + Spring Boot** for the core API, policy and state engines, persistence, and workers: aligns with the candidate's strongest language and supports a single deployable service.
- **PostgreSQL** as the source of truth for versioned policies, audit outcomes, idempotency, and recoverable work. Use database-backed work claiming initially; evaluate a broker only when measured contention/backlog warrants it.
- **React + JavaScript** for the focused reviewer/operations dashboard; the delivered UI uses JSX and Vite.
- **Docker** for reproducible packaging when the local runtime is available.
- **JUnit** for Java tests. Python is not initially required; a remote/model-backed evaluator will be behind an interface and can remain disabled in deterministic demos.

The repository now pins Maven through the Wrapper and enforces Java 21. A JDK 21 is available for local compilation. Docker is still unavailable in this environment, so the Dockerfile has not been built or run here.

## Core challenges and acceptance direction

1. **Exactly-once outcome semantics over at-least-once work:** unique idempotency keys and transactional persistence; duplicate/retry tests assert one final outcome.
2. **Temporal policy correctness:** explicit event ordering/timestamps, missing/duplicate turns, and version-pinned rules; replay tests assert stable findings.
3. **AI uncertainty:** keep model score distinct from calibrated probability; test evaluator abstention, timeout, malformed output, and disagreement with deterministic rules.
4. **Privacy and evidence:** redact sensitive fields before logs/reviewer views; retain minimal reproducible evidence with access controls.
5. **Capacity claims:** 100,000/day is an average near 1.16 calls/second over 24 hours, not a concurrency claim. Define burst profiles and evaluate queue delay, throughput, latency percentiles, and failure recovery on recorded hardware. Do not report targets as measured results.

## Roadmap

1. Problem selection and requirements (this phase).
2. Product contract, event model, invariants, policy format, and architecture decisions.
3. Java 21 repository/build setup and one-command local execution.
4. Ingestion, normalized conversation model, persistence, API, and idempotency.
5. Deterministic policy and temporal invariant engines; semantic evaluator contract.
6. Reviewer/operations dashboard and reports.
7. Adversarial synthetic corpus and unit/integration/end-to-end/concurrency/failure tests.
8. Reproducible workload benchmark, measured bottlenecks, and justified optimization.
9. Container and clean-start verification.
10. README, template-aligned SUBMISSION.md (under 800 words), and honest AI audit log.
11. Technical defense pack grounded in implemented code and measured results.

## Rejection risks

- Submitting under the wrong campus-specific process because the supplied PDF is labeled IIT-M while the request says VIT.
- Claiming exactly-once processing, calibrated confidence, zero loss, or scale without the implementation and tests to support it.
- Treating an LLM as the sole safety gate or reporting its raw score as a probability.
- Overbuilding Kafka/microservices before a measured need, or relying on external model/network services for the three-minute demo.
- Missing the PDF's exact repository shape, frozen commit SHA, candidate/repository metadata, or 800-word limit.
- The present Java 8-only environment preventing the selected Java 21 service from being built until toolchain setup is resolved.

## Phase 1 implementation checkpoint

The first concrete task was to define the canonical conversation/event schema, audit state machine, idempotency scope, policy-version binding, and testable invariants. The API, persistence and worker implement the first subset; the product contract lists the remaining guarantees and tests that are still pending. The local application now builds and runs on Java 21 through the wrapper; one-command and synthetic-data behavior are documented in the README.
