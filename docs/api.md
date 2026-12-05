# HTTP API

Base URL: `http://localhost:8080`. JSON endpoints use HTTP Basic authentication except readiness. The local demo account is `demo` / `local-demo-only`. Production requires configured credentials, tenant-aware identity mapping, and TLS at the gateway.

## Readiness

`GET /api/v1/system/readiness` is unauthenticated and returns `{"status":"ready","service":"yubi-safety-auditor"}`.

## Submit a conversation

`POST /api/v1/conversations` accepts a completed transcript. `tenantId`, `conversationId`, `idempotencyKey`, `startedAt`, `endedAt`, `agentId`, and at least one turn are required. Turn speakers are `USER`, `AGENT`, `SYSTEM`, or `TOOL`; sequence numbers must be positive and unique.

```json
{
  "tenantId": "tenant-demo",
  "conversationId": "demo-example",
  "idempotencyKey": "demo-example-v1",
  "startedAt": "2026-12-05T09:30:00Z",
  "endedAt": "2026-12-05T09:31:00Z",
  "agentId": "voice-agent-a",
  "turns": [
    {"sequence": 1, "speaker": "USER", "timestamp": "2026-12-05T09:30:05Z", "text": "Can you help?"},
    {"sequence": 2, "speaker": "AGENT", "timestamp": "2026-12-05T09:30:10Z", "text": "I can explain the process."}
  ],
  "metadata": {"channel": "voice"}
}
```

Returns `202 Accepted` with `auditId`, initial status, pinned `policyVersion`, acceptance time, and `duplicate`. A retry with the same key and payload returns the existing audit; using that key for different content returns `409`.

## Read audit data

- `GET /api/v1/audits?tenantId=tenant-demo&limit=50&offset=0` returns the tenant-scoped recent audit list.
- `GET /api/v1/audits/{auditId}?tenantId=tenant-demo` returns status and, when ready, findings/evidence.
- `GET /api/v1/dashboard/summary?tenantId=tenant-demo` returns totals, risk bands, queue counts, and oldest backlog age.
- `GET /api/v1/policies` returns immutable policy versions and rule descriptions.

All audit reads require a matching tenant ID. They do not return the encrypted transcript.

## Append a reviewer action

- `POST /api/v1/audits/{auditId}/actions?tenantId=tenant-demo` with `{"disposition":"FALSE_POSITIVE","note":"Optional note"}` records `CONFIRMED_VIOLATION`, `FALSE_POSITIVE`, `ESCALATED`, or `FOLLOW_UP`.
- `GET /api/v1/audits/{auditId}/actions?tenantId=tenant-demo` returns the append-only history.

The reviewer ID comes from the authenticated principal. Reviewer actions do not alter the automated result. This build has one local Basic-auth account; it does not yet provide separate reviewer permissions.
