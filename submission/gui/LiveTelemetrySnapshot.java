package submission.gui;

import java.util.ArrayList;
import java.util.List;

/**
 * Immutable snapshot of real-time telemetry emitted during live testing stream.
 * Captures instantaneous rates, sliding latency percentiles, thermal state,
 * and individual server health metrics.
 */
public class LiveTelemetrySnapshot {

    public static class ServerHealth {
        public final String id;
        public final String name;
        public final String region;
        public final int cpuCores;
        public final double ramGb;
        public final double cpuUtilizationPercent;
        public final int currentQueueDepth;
        public final int queueLimit;
        public final double ramUsedMb;
        public final int totalCompleted;
        public final int totalDropped;
        public final String configuredStatus; // ACTIVE, DRAINING, STOPPED
        public final String liveHealth;       // HEALTHY, STRESSED, CRITICAL, OFFLINE
        public final double temperatureC;

        public ServerHealth(String id, String name, String region, int cpuCores, double ramGb,
                            double cpuUtilizationPercent, int currentQueueDepth, int queueLimit,
                            double ramUsedMb, int totalCompleted, int totalDropped,
                            String configuredStatus, String liveHealth, double temperatureC) {
            this.id = id;
            this.name = name;
            this.region = region;
            this.cpuCores = cpuCores;
            this.ramGb = ramGb;
            this.cpuUtilizationPercent = cpuUtilizationPercent;
            this.currentQueueDepth = currentQueueDepth;
            this.queueLimit = queueLimit;
            this.ramUsedMb = ramUsedMb;
            this.totalCompleted = totalCompleted;
            this.totalDropped = totalDropped;
            this.configuredStatus = configuredStatus;
            this.liveHealth = liveHealth;
            this.temperatureC = temperatureC;
        }

        public String getId() { return id; }
        public String getName() { return name; }
        public String getRegion() { return region; }
        public int getCpuCores() { return cpuCores; }
        public double getRamGb() { return ramGb; }
        public double getCpuUtilizationPercent() { return cpuUtilizationPercent; }
        public int getCurrentQueueDepth() { return currentQueueDepth; }
        public int getQueueLimit() { return queueLimit; }
        public double getRamUsedMb() { return ramUsedMb; }
        public int getTotalCompleted() { return totalCompleted; }
        public int getTotalDropped() { return totalDropped; }
        public String getConfiguredStatus() { return configuredStatus; }
        public String getLiveHealth() { return liveHealth; }
        public double getTemperatureC() { return temperatureC; }
    }

    public final long timestampMs;
    public final double elapsedSeconds;
    public final String algorithmName;
    public final double ingressRps;
    public final double throughputRps;
    public final double dropRps;
    public final int totalDispatched;
    public final int totalCompleted;
    public final int totalDropped;
    public final double p50LatencyMs;
    public final double p90LatencyMs;
    public final double p99LatencyMs;
    public final double avgCpuPercent;
    public final double chassisTempC;
    public final int fanRpm;
    public final int activeServers;
    public final int totalServers;
    public final List<ServerHealth> serverHealths;

    public LiveTelemetrySnapshot(long timestampMs, double elapsedSeconds, String algorithmName,
                                 double ingressRps, double throughputRps, double dropRps,
                                 int totalDispatched, int totalCompleted, int totalDropped,
                                 double p50LatencyMs, double p90LatencyMs, double p99LatencyMs,
                                 double avgCpuPercent, double chassisTempC, int fanRpm,
                                 int activeServers, int totalServers, List<ServerHealth> serverHealths) {
        this.timestampMs = timestampMs;
        this.elapsedSeconds = elapsedSeconds;
        this.algorithmName = algorithmName;
        this.ingressRps = ingressRps;
        this.throughputRps = throughputRps;
        this.dropRps = dropRps;
        this.totalDispatched = totalDispatched;
        this.totalCompleted = totalCompleted;
        this.totalDropped = totalDropped;
        this.p50LatencyMs = p50LatencyMs;
        this.p90LatencyMs = p90LatencyMs;
        this.p99LatencyMs = p99LatencyMs;
        this.avgCpuPercent = avgCpuPercent;
        this.chassisTempC = chassisTempC;
        this.fanRpm = fanRpm;
        this.activeServers = activeServers;
        this.totalServers = totalServers;
        this.serverHealths = serverHealths != null ? serverHealths : new ArrayList<>();
    }

    public double getDropRatePercent() {
        return totalDispatched > 0 ? ((double) totalDropped / totalDispatched) * 100.0 : 0.0;
    }
}
