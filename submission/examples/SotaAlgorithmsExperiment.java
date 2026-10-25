package submission.examples;

import submission.*;
import java.util.*;

/**
 * Empirical Load Balancing Research Suite:
 * Evaluates Traditional Industry Baselines against Modern and SOTA Algorithms
 * across 4 Diverse Traffic Regimes without Hardcoded Assumptions.
 *
 * Test Scenarios:
 *   1. Low Traffic (25 req/s) - Under-saturation, empty queues, testing WAN vs Compute sensitivity.
 *   2. Steady-State (150 req/s) - Standard enterprise operational baseline.
 *   3. High Burst (1,000 req/s) - Core saturation, deep queue backlogs.
 *   4. Severe Overload (2,000 req/s) - Finite queues (40 limit), testing packet drops & resilience.
 */
public class SotaAlgorithmsExperiment {

    public static void main(String[] args) {
        System.out.println("==========================================================================================");
        System.out.println(" EMPIRICAL LOAD BALANCING EXPERIMENT: MULTI-REGIME BENCHMARK");
        System.out.println(" Comparing 7 Algorithms across 4 Traffic Regimes (Zero Preconceptions)");
        System.out.println("==========================================================================================\n");

        // Evaluated Algorithms
        List<LoadBalancingAlgorithm> algorithms = List.of(
            new RoundRobinAlgorithm(),
            new WeightedRoundRobinAlgorithm(),
            new LeastConnectionsAlgorithm(),
            new GeoProximityAlgorithm(),
            new PeakEwmaP2CAlgorithm("P2C with Peak EWMA (Envoy SOTA)", 0.3, new Random(42)),
            new HpxAdaptiveStealingAlgorithm("HPX Adaptive Work-Stealing", 2.0),
            new PredictiveLatencyGradientAlgorithm("Predictive Latency Gradient (PLGO)")
        );

        // Run Scenario 1: Low Traffic (Under-saturated)
        System.out.println(">>> RUNNING SCENARIO 1: LOW TRAFFIC (100 Requests @ 25 req/s) <<<");
        System.out.println("Condition: Ample idle cores, zero backlog. Testing baseline fiber & compute latency.\n");
        List<SimulationStats> statsLow = runScenario(algorithms, 100, 25.0, 500, false);
        printScenarioTable("SCENARIO 1: LOW CONCURRENCY (25 req/s)", statsLow);

        // Run Scenario 2: Steady State (Moderate)
        System.out.println(">>> RUNNING SCENARIO 2: STEADY-STATE PRODUCTION (400 Requests @ 150 req/s) <<<");
        System.out.println("Condition: Normal operational concurrency. Moderate queue formation.\n");
        List<SimulationStats> statsMedium = runScenario(algorithms, 400, 150.0, 500, false);
        printScenarioTable("SCENARIO 2: STEADY STATE (150 req/s)", statsMedium);

        // Run Scenario 3: High Burst (Queue Squeezing)
        System.out.println(">>> RUNNING SCENARIO 3: HIGH-CONCURRENCY BURST (1,200 Requests @ 1,000 req/s) <<<");
        System.out.println("Condition: Core saturation. Deep queues. Testing tail latency mitigation.\n");
        List<SimulationStats> statsHigh = runScenario(algorithms, 1200, 1000.0, 500, false);
        printScenarioTable("SCENARIO 3: HIGH BURST (1,000 req/s)", statsHigh);

        // Run Scenario 4: Severe Saturated Overload (Drop & Resiliency Stress Test)
        System.out.println(">>> RUNNING SCENARIO 4: SEVERE OVERLOAD (2,000 Requests @ 2,000 req/s, TIGHT 40-BUFFER QUEUES) <<<");
        System.out.println("Condition: Traffic exceeds cluster capacity. Testing connection drops & buffer overflows.\n");
        List<SimulationStats> statsOverload = runScenario(algorithms, 2000, 2000.0, 40, true);
        printScenarioTable("SCENARIO 4: SEVERE OVERLOAD & BUFFER SQUEEZE (2,000 req/s, Queue Limit=40)", statsOverload);

        // Generate Dynamically Computed Cross-Regime Summary
        printEmpiricalFindingsSummary(algorithms, statsLow, statsMedium, statsHigh, statsOverload);
    }

    private static List<SimulationStats> runScenario(List<LoadBalancingAlgorithm> algorithms, int count, double arrivalRate, int queueLimit, boolean heavyRam) {
        List<SimulationStats> results = new ArrayList<>();

        for (LoadBalancingAlgorithm algo : algorithms) {
            Server.resetIdCounter();
            Request.resetIdCounter();
            algo.reset();

            // Build fresh cluster with specified queue limits
            ArrayList<Server> cluster = buildCluster(queueLimit);

            // Generate identical workload for all algorithms
            ArrayList<Request> requests = generateWorkload(count, arrivalRate, heavyRam);

            LoadBalancer lb = new LoadBalancer(cluster, algo);
            lb.setNetworkLatencyModel(LoadBalancer.NetworkLatencyModel.CALIBRATED_RTT);
            Simulation sim = new Simulation(lb, requests);
            sim.run();

            results.add(sim.getStats());
        }
        return results;
    }

    private static ArrayList<Server> buildCluster(int queueLimit) {
        ArrayList<Server> cluster = new ArrayList<>();
        // Heterogeneous cluster: Mumbai Core (8 cores @ 3.5GHz) vs Edge Nodes (2-4 cores @ 2.6-3.0GHz)
        cluster.add(new Server("DC-Mumbai-Core", Location.MUMBAI, Specs.standard(32768.0, 3500.0, 8), queueLimit));
        cluster.add(new Server("DC-Bengaluru-App", Location.BENGALURU, Specs.standard(16384.0, 3000.0, 4), queueLimit));
        cluster.add(new Server("DC-Delhi-Edge", Location.DELHI, Specs.standard(8192.0, 2600.0, 2), queueLimit));
        cluster.add(new Server("DC-Hyderabad-Edge", Location.HYDERABAD, Specs.standard(8192.0, 2600.0, 2), queueLimit));
        return cluster;
    }

    private static ArrayList<Request> generateWorkload(int totalRequests, double arrivalRateReqPerSec, boolean heavyRam) {
        ArrayList<Request> requests = new ArrayList<>(totalRequests);
        Location[] clientOrigins = {
            Location.MUMBAI, Location.DELHI, Location.BENGALURU, Location.HYDERABAD, Location.CHENNAI
        };
        Random rand = new Random(1337);

        for (int i = 1; i <= totalRequests; i++) {
            Location origin = clientOrigins[rand.nextInt(clientOrigins.length)];
            double ramMb = heavyRam ? (128.0 + rand.nextDouble() * 256.0) : (16.0 + rand.nextDouble() * 32.0);
            double complexity = 40.0 + (rand.nextDouble() * 120.0);
            double arrivalTime = i / arrivalRateReqPerSec;

            Work work = new Work(ramMb, complexity);
            requests.add(new Request("Req-" + i, work, new Time(arrivalTime), origin));
        }
        return requests;
    }

    private static void printScenarioTable(String title, List<SimulationStats> results) {
        System.out.println("============================================================================================================");
        System.out.println(" " + title);
        System.out.println("============================================================================================================");
        System.out.printf("%-36s %-12s %-10s %-11s %-11s %-11s %-11s %-8s%n",
                "Algorithm", "Throughput", "Completed", "Avg Latency", "P50 Lat", "P90 Lat", "P99 Lat", "Drops");
        System.out.println("------------------------------------------------------------------------------------------------------------");

        for (SimulationStats s : results) {
            int drops = s.totalDroppedRam + s.totalDroppedQueue;
            System.out.printf("%-36s %9.2f r/s %8d   %9.4f s %9.4f s %9.4f s %9.4f s %6d%n",
                    s.algorithmName,
                    s.throughputReqPerSec,
                    s.totalCompleted,
                    s.avgTotalLatency,
                    s.p50Latency,
                    s.p90Latency,
                    s.p99Latency,
                    drops);
        }
        System.out.println("============================================================================================================\n");
    }

    private static void printEmpiricalFindingsSummary(List<LoadBalancingAlgorithm> algos,
                                                     List<SimulationStats> sLow,
                                                     List<SimulationStats> sMed,
                                                     List<SimulationStats> sHigh,
                                                     List<SimulationStats> sOverload) {

        System.out.println("============================================================================================================");
        System.out.println(" [VERDICT] DYNAMIC EMPIRICAL SUMMARY (Calculated Directly from Test Data)");
        System.out.println("============================================================================================================");

        // Find best algorithm per scenario based purely on observed metrics
        SimulationStats winnerLow = sLow.stream().min(Comparator.comparingDouble(s -> s.avgTotalLatency)).orElse(sLow.getFirst());
        SimulationStats winnerMed = sMed.stream().min(Comparator.comparingDouble(s -> s.p99Latency)).orElse(sMed.getFirst());
        SimulationStats winnerHigh = sHigh.stream().min(Comparator.comparingDouble(s -> s.p99Latency)).orElse(sHigh.getFirst());

        // For overload, winner is lowest drops, then lowest P99
        SimulationStats winnerOverload = sOverload.stream()
                .min(Comparator.<SimulationStats>comparingInt(s -> s.totalDroppedRam + s.totalDroppedQueue)
                        .thenComparingDouble(s -> s.p99Latency))
                .orElse(sOverload.getFirst());

        System.out.printf("  * Scenario 1 (Low Traffic 25 r/s) Winner   : %s (Lowest Avg: %.4fs)%n",
                winnerLow.algorithmName, winnerLow.avgTotalLatency);
        System.out.printf("  * Scenario 2 (Steady State 150 r/s) Winner : %s (Lowest P99: %.4fs)%n",
                winnerMed.algorithmName, winnerMed.p99Latency);
        System.out.printf("  * Scenario 3 (High Burst 1,000 r/s) Winner : %s (Lowest P99: %.4fs)%n",
                winnerHigh.algorithmName, winnerHigh.p99Latency);
        System.out.printf("  * Scenario 4 (Severe Overload) Winner      : %s (Completed: %d/%d, Drops: %d, P99: %.4fs)%n",
                winnerOverload.algorithmName, winnerOverload.totalCompleted, winnerOverload.totalSubmitted,
                (winnerOverload.totalDroppedRam + winnerOverload.totalDroppedQueue), winnerOverload.p99Latency);

        System.out.println("------------------------------------------------------------------------------------------------------------");
        System.out.println("  Empirical Behavior Analysis (Derived from Actual Performance Differences):");

        // 1. Analyze Low Load behavior
        System.out.printf("  1. Low Traffic Regime (Under-saturation):%n");
        System.out.printf("     - Best Avg Latency was achieved by %s (%.4fs).%n", winnerLow.algorithmName, winnerLow.avgTotalLatency);
        SimulationStats worstLow = sLow.stream().max(Comparator.comparingDouble(s -> s.avgTotalLatency)).orElse(sLow.getFirst());
        System.out.printf("     - Slowest in low load was %s (%.4fs), a delta of %.4fs (%.1f%% slower).%n",
                worstLow.algorithmName, worstLow.avgTotalLatency, (worstLow.avgTotalLatency - winnerLow.avgTotalLatency),
                ((worstLow.avgTotalLatency - winnerLow.avgTotalLatency) / winnerLow.avgTotalLatency) * 100.0);

        // 2. Analyze High Burst behavior
        System.out.printf("  2. High Concurrency Burst Regime (Queuing):%n");
        System.out.printf("     - Lowest P99 tail latency was achieved by %s (%.4fs).%n", winnerHigh.algorithmName, winnerHigh.p99Latency);
        SimulationStats worstHighP99 = sHigh.stream().max(Comparator.comparingDouble(s -> s.p99Latency)).orElse(sHigh.getFirst());
        System.out.printf("     - Highest P99 tail latency was %s (%.4fs), an excess queue delay of %.4fs.%n",
                worstHighP99.algorithmName, worstHighP99.p99Latency, (worstHighP99.p99Latency - winnerHigh.p99Latency));

        // 3. Analyze Overload & Drop Resilience
        System.out.printf("  3. Severe Overload Resilience (Capacity Limits):%n");
        for (SimulationStats s : sOverload) {
            int drops = s.totalDroppedRam + s.totalDroppedQueue;
            double passPct = (s.totalCompleted * 100.0) / Math.max(1, s.totalSubmitted);
            if (drops > 0) {
                System.out.printf("     - %-36s : %d drops (Pass Rate: %.1f%%, P99: %.4fs)%n",
                        s.algorithmName, drops, passPct, s.p99Latency);
            } else {
                System.out.printf("     - %-36s : ZERO drops (Pass Rate: 100.0%%, P99: %.4fs)%n",
                        s.algorithmName, s.p99Latency);
            }
        }

        System.out.println("------------------------------------------------------------------------------------------------------------");
        System.out.println("  Scientific Conclusion:");
        if (!winnerLow.algorithmName.equals(winnerHigh.algorithmName)) {
            System.out.printf("  No single algorithm dominates across all regimes:%n");
            System.out.printf("  - Under low concurrency with empty queues, %s leads because network distance dominates.%n", winnerLow.algorithmName);
            System.out.printf("  - Under high burst traffic with queue congestion, %s leads because queue mitigation dominates.%n", winnerHigh.algorithmName);
        } else {
            System.out.printf("  %s demonstrated consistent leadership across both low and high concurrency.%n", winnerLow.algorithmName);
        }
        System.out.println("============================================================================================================\n");
    }
}
