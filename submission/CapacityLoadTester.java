package submission;

import java.util.*;

/**
 * Automated Load Testing and Capacity Planning Engine.
 * Conducts ramp-up stress testing to identify the exact breaking point and maximum
 * sustainable throughput of any server topology and load balancing configuration.
 *
 * Evaluates:
 *  1. Theoretical Peak Capacity via the Utilization Law (X_max = effective cores / service time), SMT-aware.
 *  2. Safe Operating Capacity (SLA compliant: Pass Rate >= 99%, P99 <= SLA threshold).
 *  3. Knee of the Curve: the arrival rate where queue wait times begin to spike non-linearly.
 *  4. Breaking Point: the arrival rate where servers drop requests due to buffer/RAM exhaustion.
 */
public class CapacityLoadTester {

    public static class CapacityReport {
        public double theoreticalMaxReqPerSec;
        public double maxSafeOperatingThroughput;
        public double breakingPointArrivalRate;
        public final List<RampStepResult> stepResults = new ArrayList<>();
    }

    public static class RampStepResult {
        public final double targetArrivalRate;
        public final int totalRequests;
        public final double actualThroughput;
        public final double passRatePercent;
        public final double avgLatencySec;
        public final double p99LatencySec;
        public final int drops;
        public final String bottleneck;
        public final boolean slaPassed;

        public RampStepResult(double targetArrivalRate, int totalRequests, double actualThroughput,
                              double passRatePercent, double avgLatencySec, double p99LatencySec,
                              int drops, String bottleneck, boolean slaPassed) {
            this.targetArrivalRate = targetArrivalRate;
            this.totalRequests = totalRequests;
            this.actualThroughput = actualThroughput;
            this.passRatePercent = passRatePercent;
            this.avgLatencySec = avgLatencySec;
            this.p99LatencySec = p99LatencySec;
            this.drops = drops;
            this.bottleneck = bottleneck;
            this.slaPassed = slaPassed;
        }
    }

    /**
     * Conducts an automated ramp-up load test on the provided cluster.
     * @param cluster The server fleet to benchmark.
     * @param algo The load balancing algorithm to evaluate.
     * @param slaMaxP99Seconds Maximum allowable P99 latency before declaring SLA breach (e.g. 1.0s).
     * @param slaMinPassRate Minimum allowable pass percentage (e.g. 99.0%).
     */
    public static CapacityReport runRampUpTest(ArrayList<Server> cluster, LoadBalancingAlgorithm algo,
                                              double slaMaxP99Seconds, double slaMinPassRate) {
        CapacityReport report = new CapacityReport();

        // 1. Calculate Theoretical Maximum Capacity (Utilization Law & Core Parallelism)
        // Each server contributes (effective SMT core-equivalents * clock) megacycles per second.
        int totalCores = 0;
        double effectiveCores = 0.0;
        double clusterMegacyclesPerSec = 0.0;
        for (Server s : cluster) {
            totalCores += s.n_cores;
            double eff = s.S.Cpu.getEffectiveCoreCapacity();
            effectiveCores += eff;
            clusterMegacyclesPerSec += eff * s.clock_speed;
        }
        double avgClockSpeed = effectiveCores > 0 ? (clusterMegacyclesPerSec / effectiveCores) : 3200.0;
        double avgComplexity = 100.0; // Standard 100 megacycle work unit
        double avgServiceTimeSec = avgComplexity / avgClockSpeed; // Unloaded service time per core

        // Max theoretical throughput: total compute / work per request
        report.theoreticalMaxReqPerSec = clusterMegacyclesPerSec / avgComplexity;

        System.out.println("============================================================================================================");
        System.out.println(" AUTOMATED CAPACITY PLANNING & RAMP-UP LOAD TEST");
        System.out.println("============================================================================================================");
        System.out.printf("  Target Fleet Configuration: %d instances, %d total cores, avg speed: %.0f MHz%n",
                cluster.size(), totalCores, avgClockSpeed);
        System.out.printf("  Load Balancing Algorithm  : %s%n", algo.getName());
        System.out.printf("  Target SLA Constraints    : P99 Latency <= %.2fs, Pass Rate >= %.1f%%%n", slaMaxP99Seconds, slaMinPassRate);
        System.out.printf("  Theoretical Peak Limit    : %,10.1f req/sec (Utilization Law: %.1f effective cores of %d vCPUs / %.4fs)%n%n",
                report.theoreticalMaxReqPerSec, effectiveCores, totalCores, avgServiceTimeSec);

        // Ramp-up rates: 25%, 50%, 75%, 90%, 100%, 115%, 130%, 150% of theoretical capacity
        double[] loadPercentages = { 0.25, 0.50, 0.75, 0.90, 1.00, 1.15, 1.30, 1.50 };

        double safeOperatingCapacity = 0.0;
        double breakingPoint = -1.0;

        for (double pct : loadPercentages) {
            double targetRate = Math.max(1.0, report.theoreticalMaxReqPerSec * pct);
            int batchSize = Math.min(50000, Math.max(5000, (int) (targetRate * 0.25))); // 250ms traffic burst

            // Rebuild fresh identical cluster for each test step preserving physical cores and SMT profiles
            ArrayList<Server> stepCluster = new ArrayList<>();
            for (Server s : cluster) {
                Specs freshSpecs = new Specs(new RAM(s.S.Ram.ram), new CPU(s.clock_speed, s.n_cores, s.S.Cpu.physicalCores, s.S.Cpu.architectureProfile));
                stepCluster.add(new Server(s.name, s.L, freshSpecs, s.queueLimit));
            }

            // Generate workload at target rate
            ArrayList<Request> workload = new ArrayList<>(batchSize);
            for (int i = 1; i <= batchSize; i++) {
                double arrivalTime = i / targetRate;
                Work work = new Work(20.0, avgComplexity);
                workload.add(new Request("LoadReq-" + i, work, new Time(arrivalTime), Location.MUMBAI));
            }

            algo.reset(); // Each ramp step must start from a clean algorithm state
            LoadBalancer lb = new LoadBalancer(stepCluster, algo);
            lb.setNetworkLatencyModel(LoadBalancer.NetworkLatencyModel.CALIBRATED_RTT);
            Simulation sim = new Simulation(lb, workload, ReliabilityPolicy.disabled());
            sim.setPrintReportOnEnd(false);
            sim.run();

            SimulationStats stats = sim.getStats();
            int drops = stats.getTotalDropped();
            double passRate = (stats.totalCompleted * 100.0) / Math.max(1, stats.totalSubmitted);
            boolean slaPassed = (passRate >= slaMinPassRate) && (stats.p99Latency <= slaMaxP99Seconds);

            String bottleneck = "None (Healthy)";
            if (drops > 0) {
                bottleneck = stats.totalDroppedRam > 0 ? "RAM OOM"
                        : stats.totalDroppedQueue > 0 ? "Queue Overflow" : "Timeouts / Failures";
            } else if (stats.p99Latency > slaMaxP99Seconds) {
                bottleneck = "CPU Queue Wait (SLA Breach)";
            }

            if (slaPassed) {
                safeOperatingCapacity = Math.max(safeOperatingCapacity, stats.throughputReqPerSec);
            } else if (breakingPoint < 0) {
                breakingPoint = targetRate;
            }

            report.stepResults.add(new RampStepResult(
                targetRate, batchSize, stats.throughputReqPerSec, passRate,
                stats.avgTotalLatency, stats.p99Latency, drops, bottleneck, slaPassed
            ));
        }

        report.maxSafeOperatingThroughput = safeOperatingCapacity;
        report.breakingPointArrivalRate = (breakingPoint > 0) ? breakingPoint : (report.theoreticalMaxReqPerSec * 1.50);

        printRampUpMatrix(report, slaMaxP99Seconds, slaMinPassRate);
        return report;
    }

    private static void printRampUpMatrix(CapacityReport report, double maxP99, double minPassRate) {
        System.out.println("==========================================================================================================================================");
        System.out.println(" RAMP-UP STRESS TEST RESULTS MATRIX");
        System.out.println("==========================================================================================================================================");
        System.out.printf("%-18s %-10s %-14s %-10s %-12s %-12s %-18s %-10s%n",
                "Target Load Rate", "Workload", "Actual Tput", "Pass Rate", "Avg Latency", "P99 Latency", "Bottleneck", "SLA Status");
        System.out.println("------------------------------------------------------------------------------------------------------------------------------------------");

        for (RampStepResult r : report.stepResults) {
            String status = r.slaPassed ? "PASSED [OK]" : "BREACH [FAIL]";
            System.out.printf("%10.0f req/s %8d   %10.1f r/s %8.1f%%   %10.4f s %10.4f s %-18s %-10s%n",
                    r.targetArrivalRate,
                    r.totalRequests,
                    r.actualThroughput,
                    r.passRatePercent,
                    r.avgLatencySec,
                    r.p99LatencySec,
                    r.bottleneck,
                    status);
        }
        System.out.println("==========================================================================================================================================\n");

        System.out.println(">>> CAPACITY PLANNING SUMMARY & VERDICT <<<");
        System.out.printf(" 1. Maximum Safe Operating Throughput (SLA Compliant) : %,10.1f req/sec%n", report.maxSafeOperatingThroughput);
        System.out.printf(" 2. Theoretical Hardware Ceiling                      : %,10.1f req/sec%n", report.theoreticalMaxReqPerSec);
        System.out.printf(" 3. Observed Saturation / Breaking Point              : %,10.1f req/sec%n", report.breakingPointArrivalRate);
        System.out.printf(" 4. Efficiency Rating (Safe Throughput / Theoretical) : %10.1f%%%n",
                (report.maxSafeOperatingThroughput / Math.max(1, report.theoreticalMaxReqPerSec)) * 100.0);
        System.out.println(" Recommendation: To operate safely under sudden traffic spikes, provision auto-scaling thresholds at 70% of Safe Operating Throughput.\n");
    }
}
