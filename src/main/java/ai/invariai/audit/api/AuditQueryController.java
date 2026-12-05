package ai.invariai.audit.api;

import ai.invariai.audit.persistence.AuditLookup;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/audits")
public class AuditQueryController {

    private final AuditLookup auditLookup;

    public AuditQueryController(AuditLookup auditLookup) {
        this.auditLookup = auditLookup;
    }

    @GetMapping("/{auditId}")
    public AuditStatusResponse status(
            @PathVariable UUID auditId,
            @RequestParam String tenantId) {
        return auditLookup.findStatus(auditId, tenantId)
                .orElseThrow(AuditNotFoundException::new);
    }

    @GetMapping
    public AuditListResponse list(
            @RequestParam String tenantId,
            @RequestParam(defaultValue = "50") int limit,
            @RequestParam(defaultValue = "0") int offset) {
        if (limit < 1 || limit > 100 || offset < 0) {
            throw new InvalidConversationException("limit must be 1-100 and offset must be nonnegative.");
        }
        return new AuditListResponse(auditLookup.listByTenant(tenantId, limit, offset), limit, offset);
    }
}
