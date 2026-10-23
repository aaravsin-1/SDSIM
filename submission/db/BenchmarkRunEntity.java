package submission.db;

import submission.SimulationStats;

import java.util.Objects;

/**
 * Entity representing an executed simulation benchmark run.
 * Maps to the 'benchmark_runs' table in the relational database.
 */
public class BenchmarkRunEntity {
    private String id;
    private long timestamp;
    private String algorithmName;
    private int totalRequests;
    private int completedRequests;
    private int droppedRequests;
    private double throughputRps;
    private double p50LatencyMs;
    private double p90LatencyMs;
    private double p99LatencyMs;
    private double avgCpuUtil;

    public BenchmarkRunEntity() {
    }

    public BenchmarkRunEntity(String id, long timestamp, String algorithmName, int totalRequests,
                              int completedRequests, int droppedRequests, double throughputRps,
                              double p50LatencyMs, double p90LatencyMs, double p99LatencyMs,
                              double avgCpuUtil) {
        this.id = id;
        this.timestamp = timestamp;
        this.algorithmName = algorithmName;
        this.totalRequests = totalRequests;
        this.completedRequests = completedRequests;
        this.droppedRequests = droppedRequests;
        this.throughputRps = throughputRps;
        this.p50LatencyMs = p50LatencyMs;
        this.p90LatencyMs = p90LatencyMs;
        this.p99LatencyMs = p99LatencyMs;
        this.avgCpuUtil = avgCpuUtil;
    }

    /**
     * Creates an entity from an executed simulation's statistics.
     */
    public static BenchmarkRunEntity fromStats(String id, String algorithmName, SimulationStats stats) {
        int dropped = stats.totalDroppedRam + stats.totalDroppedQueue + stats.totalDroppedTimeout;
        double avgCpu = 0.0;
        if (stats.serverStats != null && !stats.serverStats.isEmpty()) {
            double sum = 0.0;
            for (SimulationStats.ServerStat s : stats.serverStats) {
                sum += s.utilizationPercent;
            }
            avgCpu = sum / stats.serverStats.size();
        }
        return new BenchmarkRunEntity(
                id,
                System.currentTimeMillis(),
                algorithmName,
                stats.totalSubmitted,
                stats.totalCompleted,
                dropped,
                stats.throughputReqPerSec,
                stats.p50Latency * 1000.0,
                stats.p90Latency * 1000.0,
                stats.p99Latency * 1000.0,
                avgCpu
        );
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public long getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(long timestamp) {
        this.timestamp = timestamp;
    }

    public String getAlgorithmName() {
        return algorithmName;
    }

    public void setAlgorithmName(String algorithmName) {
        this.algorithmName = algorithmName;
    }

    public int getTotalRequests() {
        return totalRequests;
    }

    public void setTotalRequests(int totalRequests) {
        this.totalRequests = totalRequests;
    }

    public int getCompletedRequests() {
        return completedRequests;
    }

    public void setCompletedRequests(int completedRequests) {
        this.completedRequests = completedRequests;
    }

    public int getDroppedRequests() {
        return droppedRequests;
    }

    public void setDroppedRequests(int droppedRequests) {
        this.droppedRequests = droppedRequests;
    }

    public double getThroughputRps() {
        return throughputRps;
    }

    public void setThroughputRps(double throughputRps) {
        this.throughputRps = throughputRps;
    }

    public double getP50LatencyMs() {
        return p50LatencyMs;
    }

    public void setP50LatencyMs(double p50LatencyMs) {
        this.p50LatencyMs = p50LatencyMs;
    }

    public double getP90LatencyMs() {
        return p90LatencyMs;
    }

    public void setP90LatencyMs(double p90LatencyMs) {
        this.p90LatencyMs = p90LatencyMs;
    }

    public double getP99LatencyMs() {
        return p99LatencyMs;
    }

    public void setP99LatencyMs(double p99LatencyMs) {
        this.p99LatencyMs = p99LatencyMs;
    }

    public double getAvgCpuUtil() {
        return avgCpuUtil;
    }

    public void setAvgCpuUtil(double avgCpuUtil) {
        this.avgCpuUtil = avgCpuUtil;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        BenchmarkRunEntity that = (BenchmarkRunEntity) o;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    @Override
    public String toString() {
        return "BenchmarkRunEntity{" +
                "id='" + id + '\'' +
                ", algorithmName='" + algorithmName + '\'' +
                ", throughputRps=" + throughputRps +
                ", p50LatencyMs=" + p50LatencyMs +
                ", p99LatencyMs=" + p99LatencyMs +
                ", dropped=" + droppedRequests +
                '}';
    }
}
