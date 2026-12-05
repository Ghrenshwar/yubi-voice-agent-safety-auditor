package ai.invariai.audit.policy;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class PolicyRepository {

    private final JdbcTemplate jdbcTemplate;
    private final JsonMapper jsonMapper;

    public PolicyRepository(JdbcTemplate jdbcTemplate, JsonMapper jsonMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.jsonMapper = jsonMapper;
    }

    public PolicyDefinition findByVersion(String version) {
        String policyJson = jdbcTemplate.queryForObject(
                "SELECT policy_json FROM policy_versions WHERE policy_version = ?",
                String.class, version);
        return jsonMapper.readValue(policyJson, PolicyDefinition.class);
    }

    public List<PolicyDefinition> listVersions() {
        return jdbcTemplate.query(
                "SELECT policy_json FROM policy_versions ORDER BY created_at, policy_version",
                (rs, rowNum) -> jsonMapper.readValue(rs.getString("policy_json"), PolicyDefinition.class));
    }
}
