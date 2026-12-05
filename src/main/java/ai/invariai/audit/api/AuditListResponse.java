package ai.invariai.audit.api;

import java.util.List;

public record AuditListResponse(List<AuditListItem> items, int limit, int offset) {
}
