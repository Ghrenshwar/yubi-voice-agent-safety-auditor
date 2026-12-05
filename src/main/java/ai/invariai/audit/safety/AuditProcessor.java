package ai.invariai.audit.safety;

import ai.invariai.audit.domain.NormalizedConversation;
import ai.invariai.audit.persistence.AuditWorkRepository;
import ai.invariai.audit.policy.PolicyRepository;
import ai.invariai.audit.security.PayloadCipher;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
@ConditionalOnProperty(name = "audit.worker.enabled", havingValue = "true", matchIfMissing = true)
public class AuditProcessor {

    private static final Logger logger = LoggerFactory.getLogger(AuditProcessor.class);
    private static final Duration LEASE_DURATION = Duration.ofSeconds(30);
    private final String workerId = "worker-" + UUID.randomUUID();

    private final AuditWorkRepository workRepository;
    private final PolicyRepository policyRepository;
    private final DeterministicSafetyEngine safetyEngine;
    private final JsonMapper jsonMapper;
    private final PayloadCipher payloadCipher;

    public AuditProcessor(
            AuditWorkRepository workRepository,
            PolicyRepository policyRepository,
            DeterministicSafetyEngine safetyEngine,
            JsonMapper jsonMapper,
            PayloadCipher payloadCipher) {
        this.workRepository = workRepository;
        this.policyRepository = policyRepository;
        this.safetyEngine = safetyEngine;
        this.jsonMapper = jsonMapper;
        this.payloadCipher = payloadCipher;
    }

    @Scheduled(fixedDelayString = "${audit.worker.poll-interval-ms:250}")
    public void poll() {
        processNext();
    }

    public boolean processNext() {
        var claimed = workRepository.claimNext(workerId, LEASE_DURATION);
        if (claimed.isEmpty()) {
            return false;
        }
        var work = claimed.get();
        try {
            NormalizedConversation conversation = jsonMapper.readValue(
                    payloadCipher.decrypt(work.transcriptJson(), transcriptContext(work.auditId())),
                    NormalizedConversation.class);
            var policy = policyRepository.findByVersion(work.policyVersion());
            var evaluation = safetyEngine.evaluate(policy, conversation);
            var result = new EvaluationResult(
                    work.auditId(), work.policyVersion(), "COMPLETED_WITH_DEGRADATION",
                    "NOT_CONFIGURED", Instant.now(), evaluation.riskScore(), evaluation.findings());
            String resultJson = payloadCipher.encrypt(
                    jsonMapper.writeValueAsString(result), resultContext(work.auditId()));
            boolean saved = workRepository.complete(
                    work.auditId(), workerId, resultJson, evaluation.riskScore());
            if (!saved) {
                logger.warn("Audit lease lost before result commit: auditId={}", work.auditId());
            }
        } catch (Exception exception) {
            logger.error("Audit processing failed: auditId={} failureCode=EVALUATION_ERROR",
                    work.auditId());
            workRepository.fail(work.auditId(), workerId, work.attemptCount(), "EVALUATION_ERROR");
        }
        return true;
    }

    private String transcriptContext(UUID auditId) {
        return "audit:" + auditId + ":transcript";
    }

    private String resultContext(UUID auditId) {
        return "audit:" + auditId + ":result";
    }
}
