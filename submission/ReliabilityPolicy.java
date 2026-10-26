package submission;

/**
 * Configurable policy defining realistic failure, timeout, and retry semantics.
 * Users can toggle this on or off, adjust gateway timeout thresholds (HTTP 504),
 * configure client retry attempts with backoff (modeling retry storms), and set
 * baseline exception rates (HTTP 500).
 */
public class ReliabilityPolicy {
    public final boolean enableTimeouts;
    public final double timeoutSeconds;         // End-to-end client deadline from send to response receipt (HTTP 504)
    public final boolean enableRetries;
    public final int maxRetries;               // Max retry attempts per request
    public final double retryBackoffSeconds;   // Delay between a failure and the retried request being sent
    public final double baselineExceptionRate; // Random application failure probability (0.0 to 1.0)

    public ReliabilityPolicy(boolean enableTimeouts, double timeoutSeconds,
                             boolean enableRetries, int maxRetries,
                             double retryBackoffSeconds, double baselineExceptionRate) {
        this.enableTimeouts = enableTimeouts;
        this.timeoutSeconds = Math.max(0.001, timeoutSeconds);
        this.enableRetries = enableRetries;
        this.maxRetries = Math.max(0, maxRetries);
        this.retryBackoffSeconds = Math.max(0.0, retryBackoffSeconds);
        this.baselineExceptionRate = Math.max(0.0, Math.min(1.0, baselineExceptionRate));
    }

    /**
     * Default disabled mode: ideal queue model with infinite patience and no retries.
     */
    public static ReliabilityPolicy disabled() {
        return new ReliabilityPolicy(false, Double.MAX_VALUE, false, 0, 0.0, 0.0);
    }

    /**
     * Standard enterprise cloud policy: 3.0s timeout, up to 2 retries with 50ms backoff.
     */
    public static ReliabilityPolicy standard() {
        return new ReliabilityPolicy(true, 3.0, true, 2, 0.05, 0.001);
    }

    /**
     * Strict SLA policy: 1.0s aggressive timeout, no retries.
     */
    public static ReliabilityPolicy strict() {
        return new ReliabilityPolicy(true, 1.0, false, 0, 0.0, 0.0);
    }

    /**
     * Builder for custom reliability policies.
     */
    public static class Builder {
        private boolean enableTimeouts = false;
        private double timeoutSeconds = 3.0;
        private boolean enableRetries = false;
        private int maxRetries = 2;
        private double retryBackoffSeconds = 0.05;
        private double baselineExceptionRate = 0.0;

        public Builder withTimeout(double seconds) {
            this.enableTimeouts = true;
            this.timeoutSeconds = seconds;
            return this;
        }

        public Builder withRetries(int maxRetries, double backoffSeconds) {
            this.enableRetries = true;
            this.maxRetries = maxRetries;
            this.retryBackoffSeconds = backoffSeconds;
            return this;
        }

        public Builder withRandomExceptionRate(double rate) {
            this.baselineExceptionRate = rate;
            return this;
        }

        public ReliabilityPolicy build() {
            return new ReliabilityPolicy(enableTimeouts, timeoutSeconds, enableRetries, maxRetries, retryBackoffSeconds, baselineExceptionRate);
        }
    }

    public static Builder builder() {
        return new Builder();
    }

    @Override
    public String toString() {
        if (!enableTimeouts && !enableRetries && baselineExceptionRate == 0.0) {
            return "ReliabilityPolicy[DISABLED]";
        }
        return String.format("ReliabilityPolicy[Timeouts=%s (%.2fs), Retries=%s (max=%d, backoff=%.3fs), ErrorRate=%.2f%%]",
                enableTimeouts, timeoutSeconds, enableRetries, maxRetries, retryBackoffSeconds, baselineExceptionRate * 100.0);
    }
}
