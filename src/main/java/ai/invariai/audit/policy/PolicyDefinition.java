package ai.invariai.audit.policy;

import java.util.List;

public record PolicyDefinition(String policyVersion, List<PolicyRule> rules) {
}
