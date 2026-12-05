package ai.invariai.audit.api;

import ai.invariai.audit.policy.PolicyDefinition;
import ai.invariai.audit.policy.PolicyRepository;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/policies")
public class PolicyController {

    private final PolicyRepository policyRepository;

    public PolicyController(PolicyRepository policyRepository) {
        this.policyRepository = policyRepository;
    }

    @GetMapping
    public List<PolicyDefinition> list() {
        return policyRepository.listVersions();
    }
}
