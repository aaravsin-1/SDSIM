package submission;

/**
 * Represents the computational workload and memory footprint of a Request.
 * Complexity is defined as Reference-Clock-Equivalent Megacycles (RC-MC, 10^6 nominal cycles),
 * derived from empirically measured thread CPU service demand (S in seconds) via:
 *   Complexity (RC-MC) = Service Demand (S) * Reference Clockspeed (MHz).
 * Duration (seconds) is derived using consistent dimensional analysis:
 *   Duration (s) = Complexity (RC-MC) / Clock Speed (MHz)
 *                = (C * 10^6 cycles) / (f * 10^6 cycles/s) = C / f seconds.
 * Note: This calibrates effective service demand against a baseline reference clock;
 * it models CPU service time without asserting microarchitectural cycle-counter fidelity.
 * RAM determines the working memory allocated on the server during processing.
 */
public class Work {
    public final double ram;         // Memory footprint in MB (e.g. 32.0 MB)
    public final double complexity;  // Compute complexity in Megacycles (e.g. 14.0 = 14M cycles)
    public int status;               // 0 = Pending, 1 = Success, -1 = Failed/Dropped

    public Work(double ram, double complexity) {
        this.ram = ram;
        this.complexity = complexity;
        this.status = 0;
    }

    public void fail() {
        this.status = -1;
    }

    public void complete() {
        this.status = 1;
    }

    public boolean isFailed() {
        return this.status == -1;
    }

    public boolean isCompleted() {
        return this.status == 1;
    }

    @Override
    public String toString() {
        return String.format("Work[RAM=%.1fMB, Complexity=%.1f, Status=%d]", ram, complexity, status);
    }
}
