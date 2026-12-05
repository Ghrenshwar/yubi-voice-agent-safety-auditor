package ai.invariai.audit.persistence;

import ai.invariai.audit.api.AuditNotFoundException;
import ai.invariai.audit.api.ReviewerActionItem;
import ai.invariai.audit.api.ReviewerActionRequest;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class ReviewerActionRepository {

    private final JdbcTemplate jdbcTemplate;

    public ReviewerActionRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public ReviewerActionItem append(
            UUID auditId, String tenantId, String reviewerId, ReviewerActionRequest request) {
        if (!belongsToTenant(auditId, tenantId)) {
            throw new AuditNotFoundException();
        }
        UUID actionId = UUID.randomUUID();
        Instant createdAt = Instant.now();
        jdbcTemplate.update(
                "INSERT INTO reviewer_actions (id, audit_id, reviewer_id, disposition, note, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?)",
                actionId, auditId, reviewerId, request.disposition().name(), request.note(), Timestamp.from(createdAt));
        return new ReviewerActionItem(actionId, auditId, reviewerId, request.disposition(), request.note(), createdAt);
    }

    public List<ReviewerActionItem> list(UUID auditId, String tenantId) {
        if (!belongsToTenant(auditId, tenantId)) {
            throw new AuditNotFoundException();
        }
        return jdbcTemplate.query(
                "SELECT ra.id, ra.audit_id, ra.reviewer_id, ra.disposition, ra.note, ra.created_at "
                        + "FROM reviewer_actions ra JOIN audits a ON a.id = ra.audit_id "
                        + "WHERE ra.audit_id = ? AND a.tenant_id = ? ORDER BY ra.created_at, ra.id",
                (rs, rowNum) -> new ReviewerActionItem(
                        rs.getObject("id", UUID.class), rs.getObject("audit_id", UUID.class),
                        rs.getString("reviewer_id"),
                        ReviewerActionRequest.Disposition.valueOf(rs.getString("disposition")),
                        rs.getString("note"), rs.getTimestamp("created_at").toInstant()),
                auditId, tenantId);
    }

    private boolean belongsToTenant(UUID auditId, String tenantId) {
        Boolean exists = jdbcTemplate.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM audits WHERE id = ? AND tenant_id = ?)",
                Boolean.class, auditId, tenantId);
        return Boolean.TRUE.equals(exists);
    }
}
