package ai.invariai.audit.persistence;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.List;
import ai.invariai.audit.api.AuditListItem;
import ai.invariai.audit.api.AuditStatusResponse;
import ai.invariai.audit.safety.EvaluationResult;
import ai.invariai.audit.security.PayloadCipher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class AuditLookup {

    private final JdbcTemplate jdbcTemplate;
    private final PayloadCipher payloadCipher;
    private final JsonMapper jsonMapper;

    public AuditLookup(JdbcTemplate jdbcTemplate, PayloadCipher payloadCipher, JsonMapper jsonMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.payloadCipher = payloadCipher;
        this.jsonMapper = jsonMapper;
    }

    public Optional<ExistingAudit> findByIdempotencyKey(String tenantId, String idempotencyKey) {
        return jdbcTemplate.query(
                "SELECT id, payload_hash, status, policy_version, accepted_at "
                        + "FROM audits WHERE tenant_id = ? AND idempotency_key = ?",
                (rs, rowNum) -> new ExistingAudit(
                        UUID.fromString(rs.getString("id")), rs.getString("payload_hash"),
                        rs.getString("status"), rs.getString("policy_version"),
                        rs.getTimestamp("accepted_at").toInstant()),
                tenantId, idempotencyKey).stream().findFirst();
    }

    public Optional<AuditStatusResponse> findStatus(UUID auditId, String tenantId) {
        return jdbcTemplate.query(
                "SELECT id, conversation_id, status, policy_version, accepted_at, attempt_count, risk_score, result_json "
                        + "FROM audits WHERE id = ? AND tenant_id = ?",
                (rs, rowNum) -> {
                    UUID id = UUID.fromString(rs.getString("id"));
                    String resultJson = rs.getString("result_json");
                    EvaluationResult result = resultJson == null
                            ? null
                            : jsonMapper.readValue(
                                    payloadCipher.decrypt(resultJson, "audit:" + id + ":result"),
                                    EvaluationResult.class);
                    return new AuditStatusResponse(
                            id, rs.getString("conversation_id"), rs.getString("status"),
                            rs.getString("policy_version"), rs.getTimestamp("accepted_at").toInstant(),
                            rs.getInt("attempt_count"), (Integer) rs.getObject("risk_score"), result);
                },
                auditId, tenantId).stream().findFirst();
    }

    public List<AuditListItem> listByTenant(String tenantId, int limit, int offset) {
        return jdbcTemplate.query(
                "SELECT id, conversation_id, status, policy_version, accepted_at, attempt_count, risk_score "
                        + "FROM audits WHERE tenant_id = ? ORDER BY accepted_at DESC, id DESC LIMIT ? OFFSET ?",
                (rs, rowNum) -> new AuditListItem(
                        UUID.fromString(rs.getString("id")), rs.getString("conversation_id"),
                        rs.getString("status"), rs.getString("policy_version"),
                        rs.getTimestamp("accepted_at").toInstant(), rs.getInt("attempt_count"),
                        (Integer) rs.getObject("risk_score")),
                tenantId, limit, offset);
    }

    public record ExistingAudit(
            UUID auditId,
            String payloadHash,
            String status,
            String policyVersion,
            Instant acceptedAt) {
    }
}
