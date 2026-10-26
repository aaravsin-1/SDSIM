package submission;

import java.util.*;

/**
 * Executes hyperscale benchmark simulations on an Amazon-scale EC2 multi-region architecture
 * under heavy arrival traffic (modeled at 1,000,000 requests/sec arrival rate).
 * Evaluates performance, passed vs failed requests (OOM drops vs queue overflows),
 * throughput, and P99 tail latency across all major load balancing strategies.
 */
public class AwsHyperScaleBenchmark {

    public static void main(String[] args) {
        int requestCount = (args.length > 0) ? Integer.parseInt(args[0]) : 50000;
        run(requestCount);
    }

    public static void run(int requestCount) {
        runHyperscaleBenchmark(requestCount, false);
    }

    public static void runStressTest(int requestCount) {
        runHyperscaleBenchmark(requestCount, true);
    }

    private static void runHyperscaleBenchmark(int requestCount, boolean stressTestMode) {
        System.out.println("============================================================================================================");
        if (stressTestMode) {
            System.out.println("  AMAZON AWS STRESS TEST: FINITE QUEUE & RAM CAPACITY SATURATION (OVERLOAD BENCHMARK)");
        } else {
            System.out.println("  AMAZON AWS HYPERSCALE LOAD BALANCER BENCHMARK (1,000,000 REQ/SEC ARRIVAL RATE)");
        }
        System.out.println("============================================================================================================");
        System.out.printf("  Target Arrival Rate     : 1,000,000 requests/sec%n");
        System.out.printf("  Total Benchmark Workload: %,d requests%n", requestCount);
        System.out.printf("  Workload Window Duration: %.4f seconds (burst arrival across global regions)%n", (requestCount / 1000000.0));
        System.out.printf("  Stress Test Saturated   : %s%n%n", stressTestMode ? "YES (Enforcing tight queue buffers & memory limits)" : "NO (Enterprise provisioned)");

        // Display Amazon Fleet Overview
        ArrayList<Server> fleetPreview = stressTestMode ? buildConstrainedFleet() : AwsFleetBuilder.buildHyperscaleFleet();
        AwsFleetBuilder.printFleetSummary(fleetPreview);

        // Define load balancing algorithms to evaluate
        List<LoadBalancingAlgorithm> algorithms = List.of(
            new GeoProximityAlgorithm(),
            new PeakEwmaP2CAlgorithm("P2C with Peak EWMA (SOTA)", 0.3, new Random(42)),
            new LeastConnectionsAlgorithm(),
            new WeightedRoundRobinAlgorithm(),
            new ResourceAwareAlgorithm(),
            new RoundRobinAlgorithm(),
            new RandomAlgorithm(42)
        );

        List<SimulationStats> results = new ArrayList<>();

        for (LoadBalancingAlgorithm algo : algorithms) {
            System.out.printf(">>> Simulating Algorithm: %-30s ... ", algo.getName());
            long wallClockStart = System.currentTimeMillis();

            Server.resetIdCounter();
            Request.resetIdCounter();

            // Rebuild fresh fleet with clean state
            ArrayList<Server> fleet = stressTestMode ? buildConstrainedFleet() : AwsFleetBuilder.buildHyperscaleFleet();

            // Generate identical heavy 1M req/s workload
            ArrayList<Request> workload = generateHeavyWorkload(requestCount, 1000000.0, stressTestMode);

            LoadBalancer lb = new LoadBalancer(fleet, algo);
            lb.setNetworkLatencyModel(LoadBalancer.NetworkLatencyModel.CALIBRATED_RTT);
            Simulation sim = new Simulation(lb, workload);

            // Execute Discrete Event Simulation
            sim.run();

            long wallClockMs = System.currentTimeMillis() - wallClockStart;
            SimulationStats stats = sim.getStats();
            results.add(stats);

            int drops = stats.getTotalDropped();
            System.out.printf("Done in %d ms (Virtual Time: %.4fs, P99: %.4fs, Completed: %d, Drops: %d)%n",
                    wallClockMs, stats.totalSimTimeSeconds, stats.p99Latency, stats.totalCompleted, drops);
        }

        printComprehensiveAwsMatrix(results, stressTestMode);
    }

    private static ArrayList<Server> buildConstrainedFleet() {
        ArrayList<Server> fleet = new ArrayList<>();
        // 6 AWS regions with small buffer queue limits (e.g. 150 requests per server) and tighter RAM
        Location[] regions = { Location.US_EAST, Location.US_WEST, Location.FRANKFURT, Location.MUMBAI, Location.SINGAPORE, Location.TOKYO };
        for (Location loc : regions) {
            Specs specs = AwsInstanceType.C6I_4XLARGE.toSpecs(); // 16 vCPUs (8 physical cores), 32GB RAM, Intel Ice Lake SMT
            fleet.add(new Server("aws-" + loc.name().toLowerCase() + "-edge-01", loc, specs, 150));
            fleet.add(new Server("aws-" + loc.name().toLowerCase() + "-edge-02", loc, specs, 150));
        }
        return fleet;
    }

    public static ArrayList<Request> generateHeavyWorkload(int totalRequests, double arrivalRateReqPerSec, boolean heavyMemory) {
        ArrayList<Request> requests = new ArrayList<>(totalRequests);
        Location[] clientOrigins = {
            Location.US_EAST, Location.US_WEST, Location.FRANKFURT, Location.IRELAND,
            Location.MUMBAI, Location.DELHI, Location.BENGALURU, Location.SINGAPORE, Location.TOKYO
        };

        Random rand = new Random(1337);

        for (int i = 1; i <= totalRequests; i++) {
            Location origin = clientOrigins[rand.nextInt(clientOrigins.length)];

            // Work profile: heavier RAM if stress mode to test OOM handling
            double ramMb = heavyMemory ? (128.0 + rand.nextDouble() * 256.0) : (8.0 + rand.nextDouble() * 56.0);
            double complexity = 40.0 + (rand.nextDouble() * 180.0);
            double arrivalTime = i / arrivalRateReqPerSec;

            Work work = new Work(ramMb, complexity);
            requests.add(new Request("AwsReq-" + i, work, new Time(arrivalTime), origin));
        }

        return requests;
    }

    private static void printComprehensiveAwsMatrix(List<SimulationStats> results, boolean stressMode) {
        System.out.println("\n==========================================================================================================================================");
        System.out.printf(" AMAZON AWS HYPERSCALE BENCHMARK MATRIX (%s)%n", stressMode ? "CAPACITY SATURATION & DROP BENCHMARK" : "1,000,000 REQ/S WORKLOAD");
        System.out.println("==========================================================================================================================================");
        System.out.printf("%-30s %-12s %-10s %-12s %-10s %-10s %-12s %-11s %-11s %-8s%n",
                "Load Balancing Algorithm", "Throughput", "Submitted", "Passed (OK)", "OOM Drops", "Q Drops", "Avg Latency", "P50 Lat", "P99 Lat", "Pass Rate");
        System.out.println("------------------------------------------------------------------------------------------------------------------------------------------");

        for (SimulationStats s : results) {
            double passRate = (s.totalCompleted * 100.0) / Math.max(1, s.totalSubmitted);

            System.out.printf("%-30s %10.1f r/s %9d %10d   %8d   %8d   %10.4f s %9.4f s %9.4f s %7.1f%%%n",
                    s.algorithmName,
                    s.throughputReqPerSec,
                    s.totalSubmitted,
                    s.totalCompleted,
                    s.totalDroppedRam,
                    s.totalDroppedQueue,
                    s.avgTotalLatency,
                    s.p50Latency,
                    s.p99Latency,
                    passRate);
        }
        System.out.println("==========================================================================================================================================\n");

        // Compute Best Overall Metrics
        SimulationStats bestP99 = results.stream().min(Comparator.comparingDouble(s -> s.p99Latency)).orElse(results.getFirst());
        SimulationStats bestAvg = results.stream().min(Comparator.comparingDouble(s -> s.avgTotalLatency)).orElse(results.getFirst());
        SimulationStats bestThroughput = results.stream().max(Comparator.comparingDouble(s -> s.throughputReqPerSec)).orElse(results.getFirst());
        SimulationStats bestCompleted = results.stream().max(Comparator.comparingInt(s -> s.totalCompleted)).orElse(results.getFirst());

        double minAvgVal = bestAvg.avgTotalLatency > 0 ? bestAvg.avgTotalLatency : 0.001;
        double minP99Val = bestP99.p99Latency > 0 ? bestP99.p99Latency : 0.001;
        double maxTputVal = bestThroughput.throughputReqPerSec > 0 ? bestThroughput.throughputReqPerSec : 1.0;

        // Composite scoring out of 100: Pass Rate (40%) + P99 Latency (30%) + Avg Latency (20%) + Throughput (10%)
        record ScoredAlgorithm(SimulationStats stats, double score) {}
        List<ScoredAlgorithm> ranked = new ArrayList<>();
        for (SimulationStats s : results) {
            double passRate = s.totalSubmitted > 0 ? ((double) s.totalCompleted / s.totalSubmitted) : 1.0;
            double p99Score = s.p99Latency > 0 ? (minP99Val / s.p99Latency) : 1.0;
            double avgScore = s.avgTotalLatency > 0 ? (minAvgVal / s.avgTotalLatency) : 1.0;
            double tputScore = maxTputVal > 0 ? (s.throughputReqPerSec / maxTputVal) : 1.0;

            double composite = (passRate * 40.0) + (p99Score * 30.0) + (avgScore * 20.0) + (tputScore * 10.0);
            ranked.add(new ScoredAlgorithm(s, composite));
        }
        ranked.sort((a, b) -> Double.compare(b.score(), a.score()));
        ScoredAlgorithm winner = ranked.getFirst();

        System.out.println("==========================================================================================================================================");
        System.out.println(" [VERDICT] FINAL AWS BENCHMARK VERDICT & BEST OVERALL RESULT");
        System.out.println("==========================================================================================================================================");
        System.out.printf("  * Best Overall Algorithm   : %s (Composite Score: %.1f / 100)%n", winner.stats().algorithmName, winner.score());
        System.out.printf("  * Lowest P99 Tail Latency  : %s (%.4f s)%n", bestP99.algorithmName, bestP99.p99Latency);
        System.out.printf("  * Lowest Average Latency   : %s (%.4f s)%n", bestAvg.algorithmName, bestAvg.avgTotalLatency);
        System.out.printf("  * Highest Throughput       : %s (%.1f req/s)%n", bestThroughput.algorithmName, bestThroughput.throughputReqPerSec);
        System.out.printf("  * Highest Completion Rate  : %s (%d / %d completed, %.1f%%)%n",
                bestCompleted.algorithmName, bestCompleted.totalCompleted, bestCompleted.totalSubmitted,
                (bestCompleted.totalCompleted * 100.0) / Math.max(1, bestCompleted.totalSubmitted));
        System.out.println("------------------------------------------------------------------------------------------------------------------------------------------");
        System.out.println("  Rankings Across All Algorithms (Ranked by Production SLA Composite Score):");
        for (int i = 0; i < ranked.size(); i++) {
            ScoredAlgorithm sa = ranked.get(i);
            int drops = sa.stats().getTotalDropped();
            System.out.printf("    #%d %-32s Score: %5.1f/100 | P99: %7.4fs | Avg: %7.4fs | Drops: %d%n",
                    (i + 1),
                    sa.stats().algorithmName,
                    sa.score(),
                    sa.stats().p99Latency,
                    sa.stats().avgTotalLatency,
                    drops);
        }
        System.out.println("------------------------------------------------------------------------------------------------------------------------------------------");
        SimulationStats fewestDrops = results.stream().min(Comparator.comparingInt(SimulationStats::getTotalDropped)).orElse(results.getFirst());
        SimulationStats worstP99 = results.stream().max(Comparator.comparingDouble(s -> s.p99Latency)).orElse(results.getFirst());
        System.out.println("  Key Takeaways (computed from this run):");
        System.out.printf("    1. Lowest P99 tail latency : %s (%.4f s)%n", bestP99.algorithmName, bestP99.p99Latency);
        System.out.printf("    2. Lowest average latency  : %s (%.4f s)%n", bestAvg.algorithmName, bestAvg.avgTotalLatency);
        System.out.printf("    3. Fewest dropped requests : %s (%,d drops)%n", fewestDrops.algorithmName, fewestDrops.getTotalDropped());
        System.out.printf("    4. Highest P99 tail latency: %s (%.4f s, %.1fx the best)%n",
                worstP99.algorithmName, worstP99.p99Latency, worstP99.p99Latency / Math.max(1e-9, bestP99.p99Latency));
        System.out.println("==========================================================================================================================================\n");
    }
}
