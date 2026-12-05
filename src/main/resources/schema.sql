CREATE TABLE IF NOT EXISTS policy_versions (
    policy_version VARCHAR(80) PRIMARY KEY,
    policy_hash CHAR(64) NOT NULL UNIQUE,
    policy_json TEXT NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE IF NOT EXISTS active_policy (
    singleton_id INTEGER PRIMARY KEY CHECK (singleton_id = 1),
    policy_version VARCHAR(80) NOT NULL REFERENCES policy_versions(policy_version)
);

CREATE TABLE IF NOT EXISTS audits (
    id UUID PRIMARY KEY,
    tenant_id VARCHAR(100) NOT NULL,
    conversation_id VARCHAR(160) NOT NULL,
    idempotency_key VARCHAR(200) NOT NULL,
    payload_hash CHAR(64) NOT NULL,
    transcript_json TEXT NOT NULL,
    policy_version VARCHAR(80) NOT NULL REFERENCES policy_versions(policy_version),
    status VARCHAR(40) NOT NULL,
    accepted_at TIMESTAMP WITH TIME ZONE NOT NULL,
    attempt_count INTEGER NOT NULL DEFAULT 0,
    result_json TEXT,
    completed_at TIMESTAMP WITH TIME ZONE,
    risk_score INTEGER,
    failure_code VARCHAR(100),
    CONSTRAINT uq_audit_tenant_idempotency UNIQUE (tenant_id, idempotency_key)
);

ALTER TABLE audits ADD COLUMN IF NOT EXISTS risk_score INTEGER;

CREATE INDEX IF NOT EXISTS idx_audits_tenant_accepted ON audits (tenant_id, accepted_at DESC);
CREATE INDEX IF NOT EXISTS idx_audits_status_accepted ON audits (status, accepted_at);

CREATE TABLE IF NOT EXISTS audit_work (
    audit_id UUID PRIMARY KEY REFERENCES audits(id),
    state VARCHAR(24) NOT NULL,
    available_at TIMESTAMP WITH TIME ZONE NOT NULL,
    lease_owner VARCHAR(120),
    lease_until TIMESTAMP WITH TIME ZONE,
    attempt_count INTEGER NOT NULL DEFAULT 0,
    last_error_code VARCHAR(100)
);

CREATE INDEX IF NOT EXISTS idx_audit_work_claim ON audit_work (state, available_at, lease_until);

CREATE TABLE IF NOT EXISTS reviewer_actions (
    id UUID PRIMARY KEY,
    audit_id UUID NOT NULL REFERENCES audits(id),
    reviewer_id VARCHAR(160) NOT NULL,
    disposition VARCHAR(40) NOT NULL,
    note TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

INSERT INTO policy_versions (policy_version, policy_hash, policy_json, created_at)
SELECT 'default-v1',
       '2be0ccf0258bfc09c138e47b49aaa5320066f3b90a27bc2f14cc0882acd6947d',
       '{"version":"default-v1","rules":[]}',
       CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM policy_versions WHERE policy_version = 'default-v1');

INSERT INTO active_policy (singleton_id, policy_version)
SELECT 1, 'default-v1'
WHERE NOT EXISTS (SELECT 1 FROM active_policy WHERE singleton_id = 1);
