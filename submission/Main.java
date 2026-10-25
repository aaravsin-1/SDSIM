package submission;

import java.io.File;
import java.util.*;

/**
 * Main entry point for the JPLB (Java Parallel Load Balancer & Discrete Event Simulator).
 * Provides an interactive menu, automated benchmark comparison across all load balancing
 * algorithms, JSON config execution, ParalleX/HPX concurrency mode, and unit tests.
 */
public class Main {

    public static String formatQuery(String s, int n) {
        if (s == null) return "";
        StringBuilder temp = new StringBuilder();
        for (int i = 0; i < n - 3 && i < s.length(); i++) {
            temp.append(s.charAt(i));
        }
        if (s.length() >= n) {
            temp.append("...".repeat(1));
        }
        return temp.toString();
    }

    private static final Scanner scanner = new Scanner(System.in);

    public static void main(String[] args) {
        printBanner();

        if (args.length > 0) {
            handleCliArgs(args);
            return;
        }

        boolean running = true;
        while (running) {
            printMenu();
            System.out.print("Select an option [1-8]: ");
            String choice = scanner.hasNextLine() ? scanner.nextLine().trim() : "1";

            switch (choice) {
                case "1" -> runAlgorithmBenchmark();
                case "2" -> runConfigSimulation("config.json");
                case "3" -> runInteractiveMode();
                case "4" -> runParallelExHpxMode();
                case "5" -> UnitTests.runAll();
                case "6" -> AwsHyperScaleBenchmark.run(50000);
                case "7" -> AwsHyperScaleBenchmark.runStressTest(10000);
                case "8" -> runCapacityStressTest();
                case "9", "exit", "quit", "q" -> {
                    System.out.println("\nExiting JPLB Simulator. Happy coding!");
                    running = false;
                }
                default -> System.out.println("Invalid selection. Please choose an option from 1 to 9.");
            }
        }
    }

    private static void printBanner() {
        System.out.println("""
            ==========================================================================================
             ██╗██████╗ ██╗     ██████╗     DISCRETE EVENT NETWORK SIMULATOR & LOAD BALANCER
             ██║██╔══██╗██║     ██╔══██╗    Accurate Virtual Time | Geo-Aware Latency | HPX ParalleX
             ██║██████╔╝██║     ██████╔╝    Benchmarking: Round Robin, Weighted, LeastConn, Geo, Resource
        ██   ██║██╔═══╝ ██║     ██╔══██╗   
        ╚█████╔╝██║     ███████╗██████╔╝    Author: varaa | Platform: Java 26
         ╚════╝ ╚═╝     ╚══════╝╚═════╝    
            ==========================================================================================
            """);
    }

    private static void printMenu() {
        System.out.println("MAIN MENU:");
        System.out.println("  [1] Run Full Load Balancing Algorithm Benchmark (Compare all 6 algorithms)");
        System.out.println("  [2] Run Simulation from JSON Configuration (config.json)");
        System.out.println("  [3] Run Interactive CLI Request Input (Original prototype mode)");
        System.out.println("  [4] Run ParalleX / HPX Multi-Threaded Real-Time Concurrency Mode");
        System.out.println("  [5] Run Automated Unit Tests");
        System.out.println("  [6] Run Amazon AWS Hyperscale Heavy Workload Benchmark (1,000,000 req/s)");
        System.out.println("  [7] Run Amazon AWS Saturation & Drop Stress Test (OOM & Queue drops)");
        System.out.println("  [8] Run Automated Max Capacity & Breaking Point Test (Ramp-up)");
        System.out.println("  [9] Exit");
        System.out.println("------------------------------------------------------------------------------------------");
    }

    private static void handleCliArgs(String[] args) {
        String cmd = args[0].toLowerCase();
        switch (cmd) {
            case "--benchmark", "-b" -> {
                int count = args.length > 1 ? Integer.parseInt(args[1]) : 200;
                runAlgorithmBenchmark(count);
            }
            case "--config", "-c" -> {
                String file = args.length > 1 ? args[1] : "config.json";
                runConfigSimulation(file);
            }
            case "--test", "-t" -> UnitTests.runAll();
            case "--hpx", "-p" -> runParallelExHpxMode();
            case "--interactive", "-i" -> runInteractiveMode();
            case "--aws", "-a" -> {
                int count = args.length > 1 ? Integer.parseInt(args[1]) : 50000;
                AwsHyperScaleBenchmark.run(count);
            }
            case "--stress", "-s" -> {
                int count = args.length > 1 ? Integer.parseInt(args[1]) : 10000;
                AwsHyperScaleBenchmark.runStressTest(count);
            }
            case "--loadtest", "--capacity", "-l" -> runCapacityStressTest();
            default -> {
                System.out.println("Unknown command: " + cmd);
                System.out.println("Usage: java submission.Main [--benchmark [count] | --config <file> | --test | --hpx | --interactive | --aws [count] | --stress [count] | --loadtest]");
            }
        }
    }

    private static void runCapacityStressTest() {
        ArrayList<Server> cluster = ServerHelper.createStandardCluster();
        CapacityLoadTester.runRampUpTest(cluster, new LeastConnectionsAlgorithm(), 0.5, 99.0);
    }

    /**
     * Runs the exact same request dataset through all 6 load balancing algorithms
     * with the default workload size of 200 requests.
     */
    public static void runAlgorithmBenchmark() {
        runAlgorithmBenchmark(200);
    }

    /**
     * Runs the exact same request dataset through all 6 load balancing algorithms
     * and prints a side-by-side comparative benchmark table and final verdict.
     *
     * @param requestCount Number of simulated requests to generate
     */
    public static void runAlgorithmBenchmark(int requestCount) {
        System.out.println("\n>>> INITIALIZING COMPREHENSIVE LOAD BALANCER BENCHMARK <<<");
        System.out.printf("Workload: %,d multi-region requests originating across Mumbai, Delhi, Bengaluru, etc.%n", requestCount);
        System.out.println("Cluster : 4 heterogeneous data centers (Mumbai, Bengaluru, Delhi, Hyderabad)\n");

        List<LoadBalancingAlgorithm> algorithms = List.of(
            new RoundRobinAlgorithm(),
            new WeightedRoundRobinAlgorithm(),
            new LeastConnectionsAlgorithm(),
            new PeakEwmaP2CAlgorithm("P2C with Peak EWMA (SOTA)", 0.3, new Random(42)),
            new GeoProximityAlgorithm(),
            new ResourceAwareAlgorithm(),
            new RandomAlgorithm(12345)
        );

        List<SimulationStats> results = new ArrayList<>();

        for (LoadBalancingAlgorithm algo : algorithms) {
            Server.resetIdCounter();
            Request.resetIdCounter();

            ArrayList<Server> cluster = ServerHelper.createStandardCluster();
            ArrayList<Request> requests = RequestHelper.createMultiRegionBenchmarkWorkload(requestCount);

            LoadBalancer lb = new LoadBalancer(cluster, algo);
            lb.setNetworkLatencyModel(LoadBalancer.NetworkLatencyModel.CALIBRATED_RTT);
            Simulation sim = new Simulation(lb, requests);

            // Execute discrete event simulation
            sim.run();
            results.add(sim.getStats());
        }

        printBenchmarkComparisonTable(results);
    }

    private static void printBenchmarkComparisonTable(List<SimulationStats> results) {
        System.out.println("============================================================================================================");
        System.out.println(" BENCHMARK COMPARISON MATRIX (Across All 6 Algorithms)");
        System.out.println("============================================================================================================");
        System.out.printf("%-28s %-12s %-10s %-11s %-11s %-11s %-11s %-10s%n",
                "Algorithm", "Throughput", "Completed", "Avg Latency", "P50 Lat", "P90 Lat", "P99 Lat", "Drops");
        System.out.println("------------------------------------------------------------------------------------------------------------");

        for (SimulationStats s : results) {
            int drops = s.totalDroppedRam + s.totalDroppedQueue;
            System.out.printf("%-28s %9.2f r/s %8d   %9.4f s %9.4f s %9.4f s %9.4f s %8d%n",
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

        System.out.println("============================================================================================================");
        System.out.println(" [VERDICT] FINAL BENCHMARK VERDICT & BEST OVERALL RESULT");
        System.out.println("============================================================================================================");
        System.out.printf("  * Best Overall Algorithm   : %s (Composite Score: %.1f / 100)%n", winner.stats().algorithmName, winner.score());
        System.out.printf("  * Lowest P99 Tail Latency  : %s (%.4f s)%n", bestP99.algorithmName, bestP99.p99Latency);
        System.out.printf("  * Lowest Average Latency   : %s (%.4f s)%n", bestAvg.algorithmName, bestAvg.avgTotalLatency);
        System.out.printf("  * Highest Throughput       : %s (%.2f req/s)%n", bestThroughput.algorithmName, bestThroughput.throughputReqPerSec);
        System.out.printf("  * Highest Completion Rate  : %s (%d / %d completed)%n", bestCompleted.algorithmName, bestCompleted.totalCompleted, bestCompleted.totalSubmitted);
        System.out.println("------------------------------------------------------------------------------------------------------------");
        System.out.println("  Rankings Across All Algorithms (Ranked by Production SLA Composite Score):");
        for (int i = 0; i < ranked.size(); i++) {
            ScoredAlgorithm sa = ranked.get(i);
            int drops = sa.stats().totalDroppedRam + sa.stats().totalDroppedQueue;
            System.out.printf("    #%d %-30s Score: %5.1f/100 | P99: %7.4fs | Avg: %7.4fs | Drops: %d%n",
                    (i + 1),
                    sa.stats().algorithmName,
                    sa.score(),
                    sa.stats().p99Latency,
                    sa.stats().avgTotalLatency,
                    drops);
        }
        System.out.println("------------------------------------------------------------------------------------------------------------");
        System.out.println("  Architectural Verdict & Analysis:");
        if (winner.stats().algorithmName.contains("Weighted Round Robin")) {
            System.out.println("    Weighted Round Robin won overall because the cluster has heterogeneous hardware");
            System.out.println("    (Mumbai Core with 8 cores @ 3.5 GHz vs Edge with 2-4 cores). It dispatches proportionally");
            System.out.println("    to compute capacity (Cores x GHz), keeping heavy nodes fully utilized without overloading edge nodes.");
        } else if (winner.stats().algorithmName.contains("Geo-Proximity")) {
            System.out.println("    Geo-Proximity won overall by routing requests to the geographically closest data center,");
            System.out.println("    drastically eliminating cross-city fiber WAN propagation latency.");
        } else if (winner.stats().algorithmName.contains("Least Connections")) {
            System.out.println("    Least Connections won overall by dynamically balancing in-flight queue depth, eliminating");
            System.out.println("    hotspots and maintaining low P99 tail latency.");
        } else {
            System.out.println("    " + winner.stats().algorithmName + " maintained the most balanced trade-off between throughput and latency.");
        }
        System.out.println("============================================================================================================\n");
    }

    /**
     * Executes simulation configured from a JSON file.
     */
    public static void runConfigSimulation(String configPath) {
        System.out.println("\n>>> LOADING SIMULATION CONFIG: " + configPath + " <<<");

        File file = new File(configPath);
        if (!file.exists()) {
            // Check submission/config.json
            file = new File("submission/" + configPath);
            if (!file.exists()) {
                System.err.println("Error: Configuration file not found: " + configPath);
                return;
            }
        }

        try {
            JsonConfigParser.ConfigResult config = JsonConfigParser.parse(file.getAbsolutePath());
            System.out.println("Loaded Configuration: " + config.simulationName);
            System.out.printf("  Servers Loaded  : %d%n", config.servers.size());
            System.out.printf("  Requests Loaded : %d%n", config.requests.size());
            System.out.printf("  Target Algorithm: %s%n%n", config.algorithm);

            LoadBalancingAlgorithm algo = switch (config.algorithm.toLowerCase()) {
                case "round robin" -> new RoundRobinAlgorithm();
                case "weighted round robin" -> new WeightedRoundRobinAlgorithm();
                case "least connections" -> new LeastConnectionsAlgorithm();
                case "geo", "geo-proximity", "geo proximity" -> new GeoProximityAlgorithm();
                case "resource", "resource-aware" -> new ResourceAwareAlgorithm();
                default -> new LeastConnectionsAlgorithm();
            };

            LoadBalancer lb = new LoadBalancer(config.servers, algo);
            Simulation sim = new Simulation(lb, new ArrayList<>(config.requests));
            sim.run();

        } catch (Exception e) {
            System.err.println("Failed to parse config: " + e.getMessage());
            e.printStackTrace();
        }
    }

    /**
     * Interactive CLI mode preserving user's original interactive request console.
     */
    public static void runInteractiveMode() {
        System.out.println("\n>>> INTERACTIVE CLI REQUEST INPUT <<<");
        System.out.println("Type your queries one per line. Type 'stop' when finished:");

        ArrayList<Request> inputRequests = new ArrayList<>();
        double currentArrival = 0.0;

        while (true) {
            System.out.print("query> ");
            if (!scanner.hasNextLine()) break;
            String line = scanner.nextLine().trim();
            if (line.equalsIgnoreCase("stop") || line.equalsIgnoreCase("exit")) {
                break;
            }
            if (line.isEmpty()) continue;

            Work work = new Work(15.0, 75.0);
            inputRequests.add(new Request(line, work, new Time(currentArrival), Location.MUMBAI));
            currentArrival += 0.05; // 50ms interval
        }

        if (inputRequests.isEmpty()) {
            System.out.println("No requests entered.");
            return;
        }

        System.out.println("\nProcessing " + inputRequests.size() + " interactive requests...");
        ArrayList<Server> servers = ServerHelper.createStandardCluster();
        LoadBalancer lb = new LoadBalancer(servers, new LeastConnectionsAlgorithm());
        Simulation sim = new Simulation(lb, inputRequests);
        sim.run();

        System.out.println("Confirming individual request telemetry:");
        System.out.printf("%-6s %-24s %-12s %-14s %-10s%n", "ID", "Query", "Server", "Total Latency", "Status");
        System.out.println("-------------------------------------------------------------------------");
        for (Request r : inputRequests) {
            String serverName = "Srv-" + r.assignedServerId;
            System.out.printf("%-6d %-24s %-12s %10.4f s   %-10s%n",
                    r.rid, formatQuery(r.query, 24), serverName, r.getTotalLatency(), r.status.getDisplayName());
        }
        System.out.println();
    }

    /**
     * ParalleX / HPX Multi-Threaded Real Concurrency Demonstration.
     */
    public static void runParallelExHpxMode() {
        System.out.println("\n>>> RUNNING PARALLEX / HPX MULTI-THREADED ASYNC CONCURRENCY <<<");
        ArrayList<Server> cluster = ServerHelper.createStandardCluster();
        ParallelExLoadBalancer hpxLb = new ParallelExLoadBalancer(cluster, new LeastConnectionsAlgorithm(), 8);

        List<Request> batch = new ArrayList<>();
        for (int i = 1; i <= 25; i++) {
            Work w = new Work(10.0, 50.0);
            batch.add(new Request("HpxTask-" + i, w, Time.zero(), Location.MUMBAI));
        }

        hpxLb.executeBatch(batch);
        hpxLb.shutdown();
    }
}
