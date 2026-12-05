package ai.invariai.audit.policy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Component
public class PolicyBootstrapper implements ApplicationRunner {

    private final JdbcTemplate jdbcTemplate;
    private final JsonMapper jsonMapper;

    public PolicyBootstrapper(JdbcTemplate jdbcTemplate, JsonMapper jsonMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.jsonMapper = jsonMapper;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) throws IOException {
        byte[] policyBytes = new ClassPathResource("policy/default-v4.json").getContentAsByteArray();
        PolicyDefinition policy = jsonMapper.readValue(policyBytes, PolicyDefinition.class);
        String policyJson = new String(policyBytes, StandardCharsets.UTF_8);
        String hash = HexFormat.of().formatHex(MessageDigestHolder.sha256(policyBytes));
        String existingHash = jdbcTemplate.query(
                "SELECT policy_hash FROM policy_versions WHERE policy_version = ?",
                (rs, rowNum) -> rs.getString("policy_hash"), policy.policyVersion())
                .stream().findFirst().orElse(null);
        if (existingHash == null) {
            jdbcTemplate.update(
                    "INSERT INTO policy_versions (policy_version, policy_hash, policy_json, created_at) "
                            + "VALUES (?, ?, ?, CURRENT_TIMESTAMP)",
                    policy.policyVersion(), hash, policyJson);
        } else if (!existingHash.equals(hash)) {
            throw new IllegalStateException(
                    "Policy version " + policy.policyVersion() + " already exists with different content.");
        }
        Integer activeExists = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM active_policy WHERE singleton_id = 1", Integer.class);
        if (activeExists == null || activeExists == 0) {
            jdbcTemplate.update(
                    "INSERT INTO active_policy (singleton_id, policy_version) VALUES (1, ?)",
                    policy.policyVersion());
        } else {
            jdbcTemplate.update(
                    "UPDATE active_policy SET policy_version = ? "
                            + "WHERE singleton_id = 1 AND policy_version IN ('default-v1', 'default-v2', 'default-v3')",
                    policy.policyVersion());
        }
    }

    private static final class MessageDigestHolder {
        private static byte[] sha256(byte[] input) {
            try {
                return java.security.MessageDigest.getInstance("SHA-256").digest(input);
            } catch (java.security.NoSuchAlgorithmException exception) {
                throw new IllegalStateException("SHA-256 is not available.", exception);
            }
        }
    }
}
