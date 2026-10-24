package submission;

/**
 * Represents the computational workload and memory footprint of a Request.
 * Complexity is measured in Megacycles (10^6 clock cycles) or Mega-Instructions.
 * Duration (seconds) is derived using consistent dimensional analysis:
 *   Duration (s) = Complexity (Megacycles) / Clock Speed (MHz)
 *                = (C * 10^6 cycles) / (f * 10^6 cycles/s) = C / f seconds.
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
