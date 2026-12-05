package ai.invariai.audit.persistence;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Repository
public class AuditWorkRepository {

    private static final int MAX_ATTEMPTS = 5;
    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;

    public AuditWorkRepository(JdbcTemplate jdbcTemplate, PlatformTransactionManager transactionManager) {
        this.jdbcTemplate = jdbcTemplate;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public Optional<ClaimedWork> claimNext(String workerId, Duration leaseDuration) {
        Instant now = Instant.now();
        return transactionTemplate.execute(status -> {
            var candidates = jdbcTemplate.query(
                    "SELECT a.id, a.transcript_json, a.policy_version, w.attempt_count "
                            + "FROM audit_work w JOIN audits a ON a.id = w.audit_id "
                            + "WHERE (w.state = 'PENDING' AND w.available_at <= ?) "
                            + "OR (w.state = 'LEASED' AND w.lease_until <= ?) "
                            + "ORDER BY w.available_at FETCH FIRST 1 ROWS ONLY",
                    (rs, rowNum) -> new ClaimedWork(
                            UUID.fromString(rs.getString("id")), rs.getString("transcript_json"),
                            rs.getString("policy_version"), rs.getInt("attempt_count") + 1),
                    Timestamp.from(now), Timestamp.from(now));
            if (candidates.isEmpty()) {
                return Optional.empty();
            }

            ClaimedWork candidate = candidates.getFirst();
            int claimed = jdbcTemplate.update(
                    "UPDATE audit_work SET state = 'LEASED', lease_owner = ?, lease_until = ?, "
                            + "attempt_count = attempt_count + 1 "
                            + "WHERE audit_id = ? AND ((state = 'PENDING' AND available_at <= ?) "
                            + "OR (state = 'LEASED' AND lease_until <= ?))",
                    workerId, Timestamp.from(now.plus(leaseDuration)), candidate.auditId(),
                    Timestamp.from(now), Timestamp.from(now));
            if (claimed != 1) {
                return Optional.empty();
            }
            jdbcTemplate.update(
                    "UPDATE audits SET status = 'PROCESSING', attempt_count = attempt_count + 1 "
                            + "WHERE id = ? AND status IN ('ACCEPTED', 'RETRYABLE_FAILURE', 'PROCESSING')",
                    candidate.auditId());
            return Optional.of(candidate);
        });
    }

    public boolean complete(UUID auditId, String workerId, String resultJson, int riskScore) {
        return transactionTemplate.execute(status -> {
            int workUpdated = jdbcTemplate.update(
                    "UPDATE audit_work SET state = 'DONE', lease_owner = NULL, lease_until = NULL "
                            + "WHERE audit_id = ? AND state = 'LEASED' AND lease_owner = ?",
                    auditId, workerId);
            if (workUpdated != 1) {
                return false;
            }
            int auditUpdated = jdbcTemplate.update(
                    "UPDATE audits SET status = 'COMPLETED_WITH_DEGRADATION', result_json = ?, risk_score = ?, "
                            + "completed_at = ?, failure_code = NULL WHERE id = ? AND status = 'PROCESSING'",
                    resultJson, riskScore, Timestamp.from(Instant.now()), auditId);
            if (auditUpdated != 1) {
                throw new IllegalStateException("Claimed audit was not in PROCESSING state.");
            }
            return true;
        });
    }

    public void fail(UUID auditId, String workerId, int attemptCount, String failureCode) {
        Instant now = Instant.now();
        boolean terminal = attemptCount >= MAX_ATTEMPTS;
        long delaySeconds = Math.min(60, 1L << Math.min(attemptCount, 6));
        transactionTemplate.executeWithoutResult(status -> {
            int workUpdated = terminal
                    ? jdbcTemplate.update(
                            "UPDATE audit_work SET state = 'FAILED', lease_owner = NULL, lease_until = NULL, "
                                    + "last_error_code = ? WHERE audit_id = ? AND state = 'LEASED' AND lease_owner = ?",
                            failureCode, auditId, workerId)
                    : jdbcTemplate.update(
                            "UPDATE audit_work SET state = 'PENDING', available_at = ?, lease_owner = NULL, "
                                    + "lease_until = NULL, last_error_code = ? "
                                    + "WHERE audit_id = ? AND state = 'LEASED' AND lease_owner = ?",
                            Timestamp.from(now.plusSeconds(delaySeconds)), failureCode, auditId, workerId);
            if (workUpdated == 1) {
                jdbcTemplate.update(
                        "UPDATE audits SET status = ?, failure_code = ? WHERE id = ? AND status = 'PROCESSING'",
                        terminal ? "FAILED_TERMINAL" : "RETRYABLE_FAILURE", failureCode, auditId);
            }
        });
    }

    public record ClaimedWork(UUID auditId, String transcriptJson, String policyVersion, int attemptCount) {
    }
}
