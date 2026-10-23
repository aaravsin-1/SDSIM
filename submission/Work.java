package submission;

/**
 * Represents the computational workload and memory footprint of a Request.
 * Complexity determines CPU duration: duration = complexity / clock_speed.
 * RAM determines the memory allocation on the server during processing.
 */
public class Work {
    public final double ram;         // Memory footprint in MB (e.g. 20.0 MB)
    public final double complexity;  // Compute cycles / complexity units (e.g. 200.0)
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
