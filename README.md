# Yubi Voice Agent Safety Auditor

An engineering challenge submission for **Problem 4 — AI Voice Agent Safety & Invariant Verification**. The product goal is to accept completed voice-agent transcripts, bind each audit to a policy version, and produce replayable findings. This repository is being built phase by phase; benchmark and detection claims will be added only after they are measured.

## Requirements

- Java 21 (the Maven Enforcer rule rejects other major versions)
- Internet access on first build so the Maven Wrapper can obtain Maven 3.9.16 and Maven Central can supply pinned dependencies

## Run

Windows PowerShell (from the repository root; Java 21 and Node.js 22.12+ must be on `PATH`):

```powershell
.\run-demo.ps1
```

The script installs the locked dashboard dependencies when needed, builds the React UI into Spring Boot's static resources, and starts the service. By default it uses a separate `data/audit-demo-v2` H2 database and idempotently seeds five clearly labeled synthetic conversations; override `AUDIT_DATABASE_URL` or set `AUDIT_DEMO_SEED=false` to change those defaults. The sample set includes safe, prompt-injection, secret-request, unsupported-claim, and external-action examples.

To run the individual steps manually:

```sh
cd web && npm ci && npm run build && cd ..
./mvnw spring-boot:run
```

The service listens on `http://localhost:8080`. Readiness endpoint: `GET /api/v1/system/readiness`. Health endpoint: `GET /actuator/health`. Local development uses an H2 file database under `data/`; PostgreSQL is the intended durable deployment database. The application does not call an external model or telephony service.

The Docker image can be built from the repository root with `docker build -t yubi-safety-auditor .` and started with `docker run --rm -p 8080:8080 yubi-safety-auditor`. The default Docker image is configured for the local synthetic demo. For a PostgreSQL deployment, activate `production,postgres` and provide `DATABASE_URL`, `DATABASE_USER`, `DATABASE_PASSWORD`, `AUDIT_API_USERNAME`, `AUDIT_API_PASSWORD`, and a Base64-encoded 32-byte `AUDIT_ENCRYPTION_KEY`; Docker is not installed in the current environment, so the image build and runtime have not been verified here.

An opt-in local HTTP ingestion benchmark can be run with `.\mvnw.cmd -B -DrunAuditLoadBenchmark=true '-Dbenchmark.requests=1000' '-Dbenchmark.concurrency=16' -Dtest=AuditLoadBenchmarkTest test`. It reports request throughput, p50/p95/p99 latency, process CPU time, heap observations, JVM, and machine metadata. This measures acceptance against H2 with the worker disabled; it is not an end-to-end production-scale result. The initial 500-request result and its limitations are in [docs/benchmark-results.md](docs/benchmark-results.md).

Authenticated API calls use HTTP Basic. The local-only development credentials are `demo` / `local-demo-only`; set `AUDIT_API_USERNAME` and `AUDIT_API_PASSWORD` for deployment, activate the `production` profile to require those values, and terminate TLS at the deployment gateway. Transcripts and evaluation evidence use AES-256-GCM at rest; production requires `AUDIT_ENCRYPTION_KEY` as a Base64-encoded 32-byte key and rejects plaintext rows. Keep this key stable or re-encrypt data during rotation. Reviewer authentication and per-tenant identity mapping remain future work.

## Repository map

- `src/main/java` — Java service and API
- `src/main/resources` — local and PostgreSQL configuration
- `src/test/java` — automated tests
- `docs/phase-1-selection.md` — problem comparison and selection
- `docs/system-contract.md` — initial product, data, state, and invariant contract
- `docs/api.md` — API routes, authentication, and payload example
- `docs/benchmark-results.md` — local benchmark and synthetic rule-corpus results
- `docs/technical-defense.md` — interviewer prompts and implementation-grounded answers
- `web/` — React dashboard source and pinned npm lockfile
- `run-demo.ps1` — one-command local build and run script
- `SUBMISSION.md` — official challenge write-up and honest measurement status

## Current status

The repository has Java 21/Spring Boot ingestion, a transactional audit/work schema, idempotency and authentication checks, a leased background worker, immutable deterministic policies through `default-v4`, encrypted audit payload storage, an idempotent five-case synthetic seed set, and a React reviewer dashboard connected to the summary, list, evidence, policy registry, and append-only reviewer-action APIs. The 18-case rule-corpus metrics and a narrow local ingestion benchmark are recorded. A Dockerfile is present but could not be built here. Semantic evaluation, policy editing/activation, temporal invariant engine, PostgreSQL run verification, and a representative 100,000-calls/day benchmark remain outstanding. See the phase documents before treating any proposed invariant as a demonstrated guarantee.
