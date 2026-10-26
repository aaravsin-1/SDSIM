package submission;

import java.util.*;

/**
 * Aggregates and prints comprehensive performance metrics from a simulation run.
 */
public class SimulationStats {
    public final String algorithmName;
    public final int totalSubmitted;
    public int totalCompleted;
    public int totalDroppedRam;
    public int totalDroppedQueue;
    public int totalDroppedTimeout;
    public int totalFailed;
    public int totalInFlight;
    public int totalRetriesAttempted;
    public int totalOriginalRequests; // Client requests excluding retry attempts
    public double totalSimTimeSeconds;
    public double throughputReqPerSec;

    public double avgTotalLatency;
    public double minTotalLatency;
    public double maxTotalLatency;
    public double p50Latency;
    public double p90Latency;
    public double p95Latency;
    public double p99Latency;

    public double avgNetworkLatency;
    public double avgQueueLatency;
    public double avgProcessingLatency;
    public double p50QueueLatency;
    public double p90QueueLatency;
    public double p95QueueLatency;
    public double p99QueueLatency;
    public int peakQueueDepth;

    public final List<ServerStat> serverStats = new ArrayList<>();

    public static class ServerStat {
        public final String name;
        public final int sid;
        public final Location location;
        public final int completed;
        public final int droppedRam;
        public final int droppedQueue;
        public final double utilizationPercent;
        public final int peakQueueDepth;

        public ServerStat(String name, int sid, Location location, int completed, int droppedRam, int droppedQueue, double utilizationPercent, int peakQueueDepth) {
            this.name = name;
            this.sid = sid;
            this.location = location;
            this.completed = completed;
            this.droppedRam = droppedRam;
            this.droppedQueue = droppedQueue;
            this.utilizationPercent = utilizationPercent;
            this.peakQueueDepth = peakQueueDepth;
        }

        public ServerStat(String name, int sid, Location location, int completed, int droppedRam, int droppedQueue, double utilizationPercent) {
            this(name, sid, location, completed, droppedRam, droppedQueue, utilizationPercent, 0);
        }
    }

    public SimulationStats(String algorithmName, List<Request> requests, List<Server> servers, double totalSimTime) {
        this.algorithmName = algorithmName;
        this.totalSubmitted = requests.size();
        this.totalSimTimeSeconds = Math.max(0.0001, totalSimTime);

        List<Double> totalLatencies = new ArrayList<>();
        List<Double> queueLatencies = new ArrayList<>();
        double sumTotalLat = 0.0;
        double sumNetLat = 0.0;
        double sumQueueLat = 0.0;
        double sumProcLat = 0.0;

        for (Request r : requests) {
            if (r.status == RequestStatus.COMPLETED) {
                totalCompleted++;
                double lat = r.getTotalLatency();
                double qLat = r.getQueueLatency();
                totalLatencies.add(lat);
                queueLatencies.add(qLat);
                sumTotalLat += lat;
                sumNetLat += r.getNetworkLatency();
                sumQueueLat += qLat;
                sumProcLat += r.getProcessingLatency();
            } else if (r.status == RequestStatus.DROPPED_RAM_OVERLOAD) {
                totalDroppedRam++;
            } else if (r.status == RequestStatus.DROPPED_BACKLOG_FULL) {
                totalDroppedQueue++;
            } else if (r.status == RequestStatus.DROPPED_TIMEOUT) {
                totalDroppedTimeout++;
            } else if (r.status == RequestStatus.FAILED) {
                totalFailed++;
            } else {
                totalInFlight++;
            }
            if (r.retryCount > 0) {
                totalRetriesAttempted++;
            } else {
                totalOriginalRequests++;
            }
        }

        this.throughputReqPerSec = totalCompleted / this.totalSimTimeSeconds;

        if (!totalLatencies.isEmpty()) {
            Collections.sort(totalLatencies);
            Collections.sort(queueLatencies);
            int n = totalLatencies.size();
            this.minTotalLatency = totalLatencies.get(0);
            this.maxTotalLatency = totalLatencies.get(n - 1);
            this.avgTotalLatency = sumTotalLat / n;
            this.avgNetworkLatency = sumNetLat / n;
            this.avgQueueLatency = sumQueueLat / n;
            this.avgProcessingLatency = sumProcLat / n;

            this.p50Latency = percentile(totalLatencies, 0.50);
            this.p90Latency = percentile(totalLatencies, 0.90);
            this.p95Latency = percentile(totalLatencies, 0.95);
            this.p99Latency = percentile(totalLatencies, 0.99);

            this.p50QueueLatency = percentile(queueLatencies, 0.50);
            this.p90QueueLatency = percentile(queueLatencies, 0.90);
            this.p95QueueLatency = percentile(queueLatencies, 0.95);
            this.p99QueueLatency = percentile(queueLatencies, 0.99);
        }

        // Collect server metrics
        int maxQ = 0;
        for (Server s : servers) {
            double totalCapacityTime = s.n_cores * this.totalSimTimeSeconds;
            double util = (totalCapacityTime > 0) ? Math.min(100.0, (s.totalCoreBusyTime / totalCapacityTime) * 100.0) : 0.0;
            serverStats.add(new ServerStat(s.name, s.sid, s.L, s.totalCompleted, s.totalFailedRam, s.totalFailedQueue, util, s.peakQueueDepth));
            if (s.peakQueueDepth > maxQ) {
                maxQ = s.peakQueueDepth;
            }
        }
        this.peakQueueDepth = maxQ;
    }

    /**
     * Nearest-rank percentile of an ascending-sorted list: the smallest value such that at least
     * p * n samples are less than or equal to it (e.g. P99 of 1..100 is 99, not the maximum).
     */
    public static double percentile(List<Double> sortedAscending, double p) {
        int n = sortedAscending.size();
        if (n == 0) return 0.0;
        int rank = (int) Math.ceil(p * n);
        return sortedAscending.get(Math.max(0, Math.min(n - 1, rank - 1)));
    }

    /**
     * Fraction of original client requests that eventually succeeded (each retry chain completes at most once).
     */
    public double getLogicalSuccessRatePercent() {
        return totalCompleted * 100.0 / Math.max(1, totalOriginalRequests);
    }

    public int getTotalDropped() {
        return totalDroppedRam + totalDroppedQueue + totalDroppedTimeout + totalFailed;
    }

    public int getAccountedTotal() {
        return totalCompleted + totalDroppedRam + totalDroppedQueue + totalDroppedTimeout + totalFailed + totalInFlight;
    }

    public boolean isAccountingConserved() {
        return totalSubmitted == getAccountedTotal();
    }

    /**
     * Prints a beautifully formatted ASCII table summarizing performance.
     */
    public void printReport() {
        System.out.println("==========================================================================================");
        System.out.printf(" SIMULATION PERFORMANCE REPORT: %s%n", algorithmName);
        System.out.println("==========================================================================================");
        System.out.printf("  Total Simulated Time : %10.4f s     Throughput       : %10.2f req/s%n", totalSimTimeSeconds, throughputReqPerSec);
        System.out.printf("  Total Attempts       : %10d       Completed        : %10d (%.1f%%)%n",
                totalSubmitted, totalCompleted, (totalCompleted * 100.0 / Math.max(1, totalSubmitted)));
        System.out.printf("  RAM Overload Drops   : %10d       Queue Full Drops : %10d%n", totalDroppedRam, totalDroppedQueue);
        if (totalDroppedTimeout > 0 || totalRetriesAttempted > 0 || totalFailed > 0) {
            System.out.printf("  Timeout Drops (504)  : %10d       Client Retries   : %10d%n", totalDroppedTimeout, totalRetriesAttempted);
            System.out.printf("  App Failures (500)   : %10d       Logical Success  : %9.1f%% (%d of %d original requests)%n",
                    totalFailed, getLogicalSuccessRatePercent(), totalCompleted, totalOriginalRequests);
        }
        System.out.println("------------------------------------------------------------------------------------------");
        System.out.println(" LATENCY BREAKDOWN (Seconds):");
        System.out.printf("  Avg Total Latency    : %10.4f s     Min / Max Latency: %8.4f s / %.4f s%n", avgTotalLatency, minTotalLatency, maxTotalLatency);
        System.out.printf("  Avg Network Latency  : %10.4f s     P50 (Median)     : %8.4f s%n", avgNetworkLatency, p50Latency);
        System.out.printf("  Avg Queue Wait Time  : %10.4f s     P90 Latency      : %8.4f s%n", avgQueueLatency, p90Latency);
        System.out.printf("  Avg CPU Compute Time : %10.4f s     P99 Latency      : %8.4f s%n", avgProcessingLatency, p99Latency);
        System.out.println("------------------------------------------------------------------------------------------");
        System.out.println(" SERVER BREAKDOWN:");
        System.out.printf("  %-18s %-12s %-10s %-10s %-12s %-12s%n",
                "Server Name", "Location", "Completed", "OOM Drops", "Queue Drops", "Utilization");
        for (ServerStat stat : serverStats) {
            System.out.printf("  %-18s %-12s %-10d %-10d %-10d %10.1f%%%n",
                    stat.name, stat.location, stat.completed, stat.droppedRam, stat.droppedQueue, stat.utilizationPercent);
        }
        System.out.println("==========================================================================================\n");
    }
}
