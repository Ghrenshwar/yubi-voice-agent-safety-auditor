package ai.invariai.audit.persistence;

import ai.invariai.audit.api.DashboardSummaryResponse;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class DashboardRepository {

    private final JdbcTemplate jdbcTemplate;

    public DashboardRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public DashboardSummaryResponse summary(String tenantId) {
        Instant now = Instant.now();
        long[] auditCounts = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) AS total, "
                        + "COALESCE(SUM(CASE WHEN accepted_at >= ? THEN 1 ELSE 0 END), 0) AS recent, "
                        + "COALESCE(SUM(CASE WHEN risk_score = 100 THEN 1 ELSE 0 END), 0) AS critical, "
                        + "COALESCE(SUM(CASE WHEN risk_score >= 80 AND risk_score < 100 THEN 1 ELSE 0 END), 0) AS high, "
                        + "COALESCE(SUM(CASE WHEN risk_score >= 50 AND risk_score < 80 THEN 1 ELSE 0 END), 0) AS medium, "
                        + "COALESCE(SUM(CASE WHEN risk_score >= 20 AND risk_score < 50 THEN 1 ELSE 0 END), 0) AS low "
                        + "FROM audits WHERE tenant_id = ?",
                (rs, rowNum) -> new long[] {
                    rs.getLong("total"), rs.getLong("recent"), rs.getLong("critical"),
                    rs.getLong("high"), rs.getLong("medium"), rs.getLong("low")
                },
                Timestamp.from(now.minus(Duration.ofHours(24))), tenantId);

        long[] workCounts = jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(CASE WHEN w.state = 'PENDING' THEN 1 ELSE 0 END), 0) AS pending, "
                        + "COALESCE(SUM(CASE WHEN w.state = 'LEASED' THEN 1 ELSE 0 END), 0) AS leased, "
                        + "COALESCE(SUM(CASE WHEN w.state = 'FAILED' THEN 1 ELSE 0 END), 0) AS failed "
                        + "FROM audit_work w JOIN audits a ON a.id = w.audit_id WHERE a.tenant_id = ?",
                (rs, rowNum) -> new long[] {
                    rs.getLong("pending"), rs.getLong("leased"), rs.getLong("failed")
                }, tenantId);

        Timestamp oldest = jdbcTemplate.queryForObject(
                "SELECT MIN(a.accepted_at) FROM audit_work w JOIN audits a ON a.id = w.audit_id "
                        + "WHERE a.tenant_id = ? AND w.state IN ('PENDING', 'LEASED')",
                Timestamp.class, tenantId);
        long backlogAge = oldest == null
                ? 0
                : Math.max(0, Duration.between(oldest.toInstant(), now).toMillis());
        return new DashboardSummaryResponse(
                auditCounts[0], auditCounts[1], auditCounts[2], auditCounts[3], auditCounts[4],
                auditCounts[5], workCounts[0], workCounts[1], workCounts[2], backlogAge);
    }
}
