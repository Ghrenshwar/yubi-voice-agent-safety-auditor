package ai.invariai.audit.api;

public class AuditNotFoundException extends RuntimeException {

    public AuditNotFoundException() {
        super("No audit was found for the requested tenant and audit ID.");
    }
}
