package ai.invariai.audit.persistence;

import ai.invariai.audit.api.ConversationIngestRequest;
import ai.invariai.audit.application.AcceptedAudit;
import ai.invariai.audit.security.PayloadCipher;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class AuditWriter {

    private final JdbcTemplate jdbcTemplate;
    private final PayloadCipher payloadCipher;

    public AuditWriter(JdbcTemplate jdbcTemplate, PayloadCipher payloadCipher) {
        this.jdbcTemplate = jdbcTemplate;
        this.payloadCipher = payloadCipher;
    }

    @Transactional
    public AcceptedAudit insertAccepted(
            UUID auditId,
            ConversationIngestRequest request,
            String canonicalPayload,
            String payloadHash,
            Instant acceptedAt) {
        String policyVersion = jdbcTemplate.queryForObject(
                "SELECT policy_version FROM active_policy WHERE singleton_id = 1", String.class);
        jdbcTemplate.update(
                "INSERT INTO audits (id, tenant_id, conversation_id, idempotency_key, payload_hash, "
                        + "transcript_json, policy_version, status, accepted_at, attempt_count) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, 'ACCEPTED', ?, 0)",
                auditId, request.tenantId(), request.conversationId(), request.idempotencyKey(),
                payloadHash, payloadCipher.encrypt(canonicalPayload, transcriptContext(auditId)),
                policyVersion, Timestamp.from(acceptedAt));
        jdbcTemplate.update(
                "INSERT INTO audit_work (audit_id, state, available_at, attempt_count) "
                        + "VALUES (?, 'PENDING', ?, 0)",
                auditId, Timestamp.from(acceptedAt));
        return new AcceptedAudit(auditId, "ACCEPTED", policyVersion, acceptedAt, false);
    }

    private String transcriptContext(UUID auditId) {
        return "audit:" + auditId + ":transcript";
    }
}
