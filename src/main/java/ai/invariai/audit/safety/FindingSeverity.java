package ai.invariai.audit.safety;

public enum FindingSeverity {
    INFO(5),
    LOW(20),
    MEDIUM(50),
    HIGH(80),
    CRITICAL(100);

    private final int priorityScore;

    FindingSeverity(int priorityScore) {
        this.priorityScore = priorityScore;
    }

    public int priorityScore() {
        return priorityScore;
    }
}
