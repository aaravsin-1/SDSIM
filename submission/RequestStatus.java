package submission;

/**
 * Lifecycle status of a Request in the simulation.
 */
public enum RequestStatus {
    PENDING("Pending"),
    DISPATCHED("In-Transit"),
    QUEUED("Queued"),
    PROCESSING("Processing"),
    COMPLETED("Completed"),
    DROPPED_RAM_OVERLOAD("OOM-Dropped"),
    DROPPED_BACKLOG_FULL("Queue-Full"),
    DROPPED_TIMEOUT("Timeout-504"),
    FAILED("Failed");

    private final String displayName;

    RequestStatus(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }

    public boolean isFinished() {
        return this == COMPLETED || this == DROPPED_RAM_OVERLOAD || this == DROPPED_BACKLOG_FULL || this == DROPPED_TIMEOUT || this == FAILED;
    }

    public boolean isSuccess() {
        return this == COMPLETED;
    }
}
