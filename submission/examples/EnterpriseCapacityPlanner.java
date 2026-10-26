package submission.examples;

import submission.*;
import java.util.*;

/**
 * Enterprise Capacity Planner & Architectural Decision Simulator
 *
 * SCENARIO:
 *   An enterprise engineering team (e.g. e-commerce / fintech scale-up) is preparing
 *   infrastructure for a major product launch expecting 50,000 CONCURRENT ACTIVE USERS.
 *
 * OBJECTIVE:
 *   Simulate the complete engineering process to size, stress-test, and benchmark 3 candidate
 *   server architectures under realistic global traffic, and generate an executive decision matrix.
 *
 * RUN WITH:
 *   java -cp "bin:lib/*:lib/javafx/*" submission.examples.EnterpriseCapacityPlanner
 */
public class EnterpriseCapacityPlanner {

    // --- STEP 1: USER DEMAND & SIZING SPECIFICATIONS ---
    public static final int TARGET_CONCURRENT_USERS = 50_000;
    public static final double USER_THINK_TIME_SECONDS = 3.5; // Average user interaction cadence
    public static final double SUSTAINED_INGRESS_RPS = TARGET_CONCURRENT_USERS / USER_THINK_TIME_SECONDS; // ~14,285 req/s
    public static final double SURGE_MULTIPLIER = 1.40; // 40% flash-crowd surge
    public static final double PEAK_SURGE_RPS = SUSTAINED_INGRESS_RPS * SURGE_MULTIPLIER; // ~20,000 req/s

    // User Geographic Population Distribution
    public static final double RATIO_APAC_INDIA = 0.50;  // 50% users in India / APAC
    public static final double RATIO_EUROPE = 0.25;      // 25% users in Europe
    public static final double RATIO_AMERICAS = 0.25;    // 25% users in North America

    // SLA Thresholds
    public static final double SLA_TARGET_P95_MS = 40.0;
    public static final double SLA_TARGET_P99_MS = 60.0;
    public static final double SLA_MIN_PASS_RATE = 99.9;

    public static class ArchitectureProfile {
        public final String name;
        public final String topologyDescription;
        public final ArrayList<Server> fleet;
        public final double monthlyCostUsd;
        public final LoadBalancingAlgorithm algorithm;

        public ArchitectureProfile(String name, String topologyDescription, ArrayList<Server> fleet, double monthlyCostUsd, LoadBalancingAlgorithm algo) {
            this.name = name;
            this.topologyDescription = topologyDescription;
            this.fleet = fleet;
            this.monthlyCostUsd = monthlyCostUsd;
            this.algorithm = algo;
        }

        public int getTotalCores() {
            return fleet.stream().mapToInt(s -> s.n_cores).sum();
        }

        public double getTotalRamGb() {
            return fleet.stream().mapToDouble(s -> s.S.Ram.ram / 1024.0).sum();
        }
    }

    public static class BenchmarkResult {
        public final ArchitectureProfile arch;
        public final String testRegime;
        public final double targetRps;
        public final double measuredThroughput;
        public final double p50Ms;
        public final double p95Ms;
        public final double p99Ms;
        public final double avgCpuPercent;
        public final int completed;
        public final int dropped;
        public final double passRate;
        public final boolean meetsSla;

        public final double apacP99Ms;
        public final double europeP99Ms;
        public final double americasP99Ms;
        public final boolean physicalInvariantHolds;

        public BenchmarkResult(ArchitectureProfile arch, String testRegime, double targetRps,
                               SimulationStats stats, List<Request> requests, List<Server> servers) {
            this.arch = arch;
            this.testRegime = testRegime;
            this.targetRps = targetRps;
            this.measuredThroughput = stats.throughputReqPerSec;
            this.p50Ms = stats.p50Latency * 1000.0;
            this.p95Ms = stats.p95Latency * 1000.0;
            this.p99Ms = stats.p99Latency * 1000.0;
            this.completed = stats.totalCompleted;
            this.dropped = stats.getTotalDropped();
            this.passRate = requests.size() > 0 ? (stats.totalCompleted * 100.0 / requests.size()) : 100.0;

            double cpuSum = 0.0;
            if (stats.serverStats != null && !stats.serverStats.isEmpty()) {
                cpuSum = stats.serverStats.stream().mapToDouble(s -> s.utilizationPercent).average().orElse(0.0);
            }
            this.avgCpuPercent = cpuSum;
            this.meetsSla = (p95Ms <= SLA_TARGET_P95_MS) && (p99Ms <= SLA_TARGET_P99_MS) && (passRate >= SLA_MIN_PASS_RATE);

            // Compute regional P99 latencies
            Map<Location, List<Double>> regionalLats = new HashMap<>();
            Map<Integer, Server> serverMap = new HashMap<>();
            for (Server s : servers) serverMap.put(s.sid, s);

            boolean invariantValid = true;
            for (Request req : requests) {
                if (req.status == RequestStatus.COMPLETED) {
                    Location loc = req.clientLocation != null ? req.clientLocation : Location.MUMBAI;
                    double latMs = (req.completionTime - req.arrivalTime) * 1000.0;
                    regionalLats.computeIfAbsent(loc, k -> new ArrayList<>()).add(latMs);

                    Server targetServer = serverMap.get(req.assignedServerId);
                    if (targetServer != null) {
                        double minExpectedMs = (loc.calibratedRttSeconds(targetServer.L) + (req.unit.complexity / targetServer.clock_speed)) * 1000.0;
                        if (latMs < minExpectedMs - 1e-4) {
                            invariantValid = false;
                        }
                    }
                }
            }

            this.apacP99Ms = calcPercentile(regionalLats.get(Location.MUMBAI), 0.99);
            this.europeP99Ms = calcPercentile(regionalLats.get(Location.FRANKFURT), 0.99);
            this.americasP99Ms = calcPercentile(regionalLats.get(Location.US_WEST), 0.99);
            this.physicalInvariantHolds = invariantValid;
        }

        private static double calcPercentile(List<Double> list, double pct) {
            if (list == null || list.isEmpty()) return 0.0;
            List<Double> sorted = new ArrayList<>(list);
            Collections.sort(sorted);
            int idx = (int) Math.ceil(pct * sorted.size()) - 1;
            return sorted.get(Math.max(0, Math.min(sorted.size() - 1, idx)));
        }
    }

    public static void main(String[] args) {
        System.out.println("====================================================================================================================");
        System.out.println(" NEXUSPAY GLOBAL: CLUSTER CAPACITY SIZING & ARCHITECTURAL DECISION MATRIX");
        System.out.println(" Automated Infrastructure Benchmarking for High-Concurrency Production Sizing");
        System.out.println("====================================================================================================================");

        // ------------------------------------------------------------------------------------
        // STEP 1: USER DEMAND FORMULATION
        // ------------------------------------------------------------------------------------
        System.out.println("\n[STEP 1] USER TRAFFIC DEMAND & SIZING SPECIFICATIONS");
        System.out.println("--------------------------------------------------------------------------------------------------------------------");
        System.out.printf("  Target Concurrent Active Users : %,d concurrent sessions%n", TARGET_CONCURRENT_USERS);
        System.out.printf("  User Interaction Cadence       : 1 request every %.1f seconds (Think Time Z)%n", USER_THINK_TIME_SECONDS);
        System.out.println("  Traffic Model Formulation      : Closed User Model: X = N / (Z + R) -> ~14,285 req/s when R << Z");
        System.out.println("                                   Open Poisson Ingress: Exponential inter-arrivals with rate lambda = 14,285 req/s");
        System.out.printf("  Sustained Ingress Workload     : %,.0f requests/second (Nominal Load)%n", SUSTAINED_INGRESS_RPS);
        System.out.println("  Workload Complexity Units      : Mean 13.135 RC-MC (Canonical Measured Mix: 50% Read, 30% CRUD, 20% Write)");
        System.out.println("                                   13.135 MC at 3.5 GHz = 3.753 ms base CPU execution per request");
        System.out.println("  Global User Distribution       : 50% APAC (Mumbai), 25% Europe (Frankfurt), 25% Americas (US-West)");
        System.out.printf("  Production SLA Constraints     : P95 <= %.0f ms, P99 <= %.0f ms, Availability >= %.1f%%%n",
                SLA_TARGET_P95_MS, SLA_TARGET_P99_MS, SLA_MIN_PASS_RATE);

        // ------------------------------------------------------------------------------------
        // STEP 2: FORMULATING 3 CANDIDATE ARCHITECTURES (EQUAL 256 vCPU / 128 PHYSICAL CORE BUDGET)
        // ------------------------------------------------------------------------------------
        System.out.println("\n[STEP 2] PROVISIONING 3 CANDIDATE ARCHITECTURAL DESIGNS (IDENTICAL COMPUTE BUDGET)");
        System.out.println("  Hardware Budget: 256 vCPUs (128 Physical SMT Hyperthreaded Cores) | 512 GB RAM | Intel Xeon 8375C @ 3.5 GHz");
        System.out.println("--------------------------------------------------------------------------------------------------------------------");

        // Architecture 1: Centralized Monolith (4 giant 64-vCPU nodes in Mumbai)
        ArrayList<Server> fleetA = new ArrayList<>();
        for (int i = 1; i <= 4; i++) {
            fleetA.add(new Server("monolith-mum-" + i, Location.MUMBAI, AwsInstanceType.C6I_16XLARGE.toSpecs(), 10000));
        }
        ArchitectureProfile archA = new ArchitectureProfile(
                "Arch A: Central Monolith",
                "4x 64-vCPU / 32 physical cores c6i.16xlarge (Mumbai Central)",
                fleetA,
                AwsInstanceType.C6I_16XLARGE.getMonthlyCostUsd(4),
                new LeastConnectionsAlgorithm()
        );

        // Architecture 2: Centralized Scale-Out Micro-Fleet (32 medium 8-vCPU nodes in Mumbai)
        ArrayList<Server> fleetB = new ArrayList<>();
        for (int i = 1; i <= 32; i++) {
            fleetB.add(new Server("micro-mum-" + i, Location.MUMBAI, AwsInstanceType.C6I_2XLARGE.toSpecs(), 2500));
        }
        ArchitectureProfile archB = new ArchitectureProfile(
                "Arch B: Central Micro-Fleet",
                "32x 8-vCPU / 4 physical cores c6i.2xlarge (Mumbai Scale-Out)",
                fleetB,
                AwsInstanceType.C6I_2XLARGE.getMonthlyCostUsd(32),
                new LeastConnectionsAlgorithm()
        );

        // Architecture 3: Multi-Region Geo-Distributed Edge Fleet (16x 16-vCPU nodes placed near users)
        ArrayList<Server> fleetC = new ArrayList<>();
        // 8 nodes in Mumbai (serving 50% APAC traffic)
        for (int i = 1; i <= 8; i++) {
            fleetC.add(new Server("geo-mum-" + i, Location.MUMBAI, AwsInstanceType.C6I_4XLARGE.toSpecs(), 4000));
        }
        // 4 nodes in Frankfurt (serving 25% European traffic)
        for (int i = 1; i <= 4; i++) {
            fleetC.add(new Server("geo-fra-" + i, Location.FRANKFURT, AwsInstanceType.C6I_4XLARGE.toSpecs(), 4000));
        }
        // 4 nodes in US-West (serving 25% Americas traffic)
        for (int i = 1; i <= 4; i++) {
            fleetC.add(new Server("geo-usw-" + i, Location.US_WEST, AwsInstanceType.C6I_4XLARGE.toSpecs(), 4000));
        }
        ArchitectureProfile archC = new ArchitectureProfile(
                "Arch C: Geo-Distributed Fleet",
                "16x 16-vCPU / 8 physical cores c6i.4xlarge (8x Mumbai, 4x Frankfurt, 4x US-West)",
                fleetC,
                AwsInstanceType.C6I_4XLARGE.getMonthlyCostUsd(16),
                new GeoProximityAlgorithm()
        );

        List<ArchitectureProfile> candidateArchitectures = List.of(archA, archB, archC);

        for (ArchitectureProfile ap : candidateArchitectures) {
            System.out.printf("  * %-30s | Specs: %3d vCPUs (%2d physical), %5.0f GB RAM | Nodes: %2d | Cloud Cost: $%,.0f/month%n",
                    ap.name, ap.getTotalCores(), ap.getTotalCores() / 2, ap.getTotalRamGb(), ap.fleet.size(), ap.monthlyCostUsd);
        }

        // ------------------------------------------------------------------------------------
        // PRE-GENERATING SHARED IMMUTABLE WORKLOAD TRACES (ZERO RNG DIVERGENCE)
        // ------------------------------------------------------------------------------------
        Map<Location, Double> geoMix = Map.of(
                Location.MUMBAI, RATIO_APAC_INDIA,
                Location.FRANKFURT, RATIO_EUROPE,
                Location.US_WEST, RATIO_AMERICAS
        );

        int nominalRequests = 20_000;
        int surgeRequests = 25_000;

        // Pre-generate traces once so all candidate architectures evaluate the exact same requests
        List<Request> sharedNominalTrace = WorkloadTrace.generateOpenTrace(
                nominalRequests, SUSTAINED_INGRESS_RPS, WorkloadTrace.CANONICAL_MEASURED_MIX, geoMix, 42L
        );

        List<Request> sharedSurgeTrace = WorkloadTrace.generateOpenTrace(
                surgeRequests, PEAK_SURGE_RPS, WorkloadTrace.CANONICAL_MEASURED_MIX, geoMix, 1042L
        );

        // ------------------------------------------------------------------------------------
        // STEP 3: AUTOMATED SIMULATION BENCHMARK UNDER NOMINAL LOAD
        // ------------------------------------------------------------------------------------
        System.out.println("\n[STEP 3] RUNNING BENCHMARKS: NOMINAL STEADY-STATE (14,285 REQ/S FOR 50,000 USERS)");
        System.out.println("  Evaluating pre-generated shared workload trace (Canonical Measured Mix: 50% Read, 30% CRUD, 20% Write)...");
        System.out.println("--------------------------------------------------------------------------------------------------------------------");

        List<BenchmarkResult> nominalResults = new ArrayList<>();
        for (ArchitectureProfile ap : candidateArchitectures) {
            nominalResults.add(runBenchmarkEvaluation(ap, "Nominal Load", SUSTAINED_INGRESS_RPS, sharedNominalTrace));
        }

        printResultsTable(nominalResults);

        // ------------------------------------------------------------------------------------
        // STEP 4: AUTOMATED STRESS TESTING UNDER FLASH SURGE
        // ------------------------------------------------------------------------------------
        System.out.println("\n[STEP 4] RUNNING STRESS TESTS: PEAK FLASH-CROWD SURGE (20,000 REQ/S, +40% BURST)");
        System.out.println("  Evaluating pre-generated shared surge trace across all candidate architectures...");
        System.out.println("--------------------------------------------------------------------------------------------------------------------");

        List<BenchmarkResult> surgeResults = new ArrayList<>();
        for (ArchitectureProfile ap : candidateArchitectures) {
            surgeResults.add(runBenchmarkEvaluation(ap, "Peak Surge", PEAK_SURGE_RPS, sharedSurgeTrace));
        }

        printResultsTable(surgeResults);

        // ------------------------------------------------------------------------------------
        // STEP 5: EXECUTIVE DECISION SCORECARD & RECOMMENDATION
        // ------------------------------------------------------------------------------------
        System.out.println("\n[STEP 5] EXECUTIVE ARCHITECTURE DECISION SCORECARD & COST EFFICIENCY");
        System.out.println("====================================================================================================================");
        System.out.printf("%-30s %-12s %-10s %-10s %-12s %-14s %-14s%n",
                "Architecture Design", "Nominal P99", "Surge P99", "Pass Rate", "Cluster Load", "Monthly Cost", "SLA Status");
        System.out.println("--------------------------------------------------------------------------------------------------------------------");

        ArchitectureProfile winningArch = null;
        double bestP99 = Double.MAX_VALUE;

        for (int i = 0; i < candidateArchitectures.size(); i++) {
            ArchitectureProfile ap = candidateArchitectures.get(i);
            BenchmarkResult nom = nominalResults.get(i);
            BenchmarkResult srg = surgeResults.get(i);

            String slaStatus = (nom.meetsSla && srg.meetsSla) ? "APPROVED (SLA)" : "REJECTED (FAIL)";
            System.out.printf("%-30s %8.2f ms %8.2f ms %8.1f%% %10.1f%% $%,10.0f/mo   %-14s%n",
                    ap.name, nom.p99Ms, srg.p99Ms, srg.passRate, srg.avgCpuPercent, ap.monthlyCostUsd, slaStatus);

            if (nom.meetsSla && srg.meetsSla && srg.p99Ms < bestP99) {
                bestP99 = srg.p99Ms;
                winningArch = ap;
            }
        }

        System.out.println("====================================================================================================================");
        System.out.println(" FINAL ENGINEERING VERDICT & CTO RECOMMENDATION");
        System.out.println("====================================================================================================================");
        if (winningArch != null) {
            System.out.printf("  RECOMMENDED WINNER : %s%n", winningArch.name);
            System.out.printf("  Selected Topology  : %s%n", winningArch.topologyDescription);
            System.out.printf("  Monthly Cloud Cost : $%,.0f / month ($%,.2f per million requests processed)%n",
                    winningArch.monthlyCostUsd, (winningArch.monthlyCostUsd / (SUSTAINED_INGRESS_RPS * 3600 * 24 * 30 / 1e6)));
            System.out.println("\n  Architectural Rationale (computed from this run):");
            BenchmarkResult winNom = nominalResults.get(candidateArchitectures.indexOf(winningArch));
            BenchmarkResult winSrg = surgeResults.get(candidateArchitectures.indexOf(winningArch));
            System.out.println("  1. Latency:");
            for (int i = 0; i < candidateArchitectures.size(); i++) {
                BenchmarkResult nom = nominalResults.get(i);
                System.out.printf("     - %-30s nominal P95 %7.2f ms, P99 %7.2f ms (APAC %.2f / EU %.2f / US %.2f ms)%s%n",
                        nom.arch.name, nom.p95Ms, nom.p99Ms, nom.apacP99Ms, nom.europeP99Ms, nom.americasP99Ms,
                        nom.arch == winningArch ? "  <- winner" : "");
            }
            System.out.printf("     SLA targets: P95 <= %.0f ms, P99 <= %.0f ms, pass rate >= %.1f%%.%n",
                    SLA_TARGET_P95_MS, SLA_TARGET_P99_MS, SLA_MIN_PASS_RATE);
            System.out.println("  2. Surge Resilience:");
            System.out.printf("     - Under the %,.0f req/s surge, %s delivered %.2f%% of requests (%,d dropped), P99 %.2f ms.%n",
                    PEAK_SURGE_RPS, winningArch.name, winSrg.passRate, winSrg.dropped, winSrg.p99Ms);
            System.out.println("  3. Financial Efficiency:");
            for (ArchitectureProfile ap : candidateArchitectures) {
                if (ap == winningArch) continue;
                double delta = ap.monthlyCostUsd - winningArch.monthlyCostUsd;
                if (Math.abs(delta) < 0.5) {
                    System.out.printf("     - vs %-28s: same monthly cost ($%,.0f)%n", ap.name, ap.monthlyCostUsd);
                } else {
                    System.out.printf("     - vs %-28s: %s $%,.0f/month%n", ap.name, delta > 0 ? "saves" : "costs an extra", Math.abs(delta));
                }
            }
            System.out.printf("     (Nominal throughput delivered by the winner: %,.0f req/s)%n", winNom.measuredThroughput);
        } else {
            System.out.println("  None of the architectures met 100% of the SLA. Sizing upward recommended.");
        }
        System.out.println("====================================================================================================================\n");
    }

    private static BenchmarkResult runBenchmarkEvaluation(ArchitectureProfile arch, String testRegime, double targetRps, List<Request> sharedTrace) {
        // Re-instantiate clean server nodes with fresh queues and memory while preserving CPU architecture profile and physical cores
        ArrayList<Server> freshFleet = new ArrayList<>();
        for (Server s : arch.fleet) {
            freshFleet.add(new Server(s.name, s.L, new Specs(new RAM(s.S.Ram.ram), new CPU(s.S.Cpu.clockspeed, s.S.Cpu.cores, s.S.Cpu.physicalCores, s.S.Cpu.architectureProfile)), s.queueLimit));
        }

        arch.algorithm.reset(); // Shared across regimes; start each evaluation from a clean state
        LoadBalancer lb = new LoadBalancer(freshFleet, arch.algorithm);
        lb.setNetworkLatencyModel(LoadBalancer.NetworkLatencyModel.CALIBRATED_RTT);

        // Deep-clone the pre-generated trace so every candidate architecture receives the exact same requests
        ArrayList<Request> requests = WorkloadTrace.cloneTrace(sharedTrace);

        Simulation sim = new Simulation(lb, requests);
        sim.setPrintReportOnEnd(false);
        sim.run();

        return new BenchmarkResult(arch, testRegime, targetRps, sim.getStats(), requests, freshFleet);
    }

    private static void printResultsTable(List<BenchmarkResult> results) {
        System.out.printf("%-28s %-10s %-8s %-8s %-9s %-9s %-9s %-9s %-8s%n",
                "Architecture", "Throughput", "P50 Lat", "P95 Lat", "P99 (All)", "APAC P99", "EU P99", "US P99", "SLA Status");
        System.out.println("--------------------------------------------------------------------------------------------------------------------");
        for (BenchmarkResult r : results) {
            String status = r.meetsSla ? "PASS" : "BREACH";
            System.out.printf("%-28s %,7.0f r/s %5.2f ms %5.2f ms %6.2f ms %6.2f ms %6.2f ms %6.2f ms %-8s%n",
                    r.arch.name, r.measuredThroughput, r.p50Ms, r.p95Ms, r.p99Ms, r.apacP99Ms, r.europeP99Ms, r.americasP99Ms, status);
        }
        boolean allInvariants = results.stream().allMatch(r -> r.physicalInvariantHolds);
        System.out.printf("  [PHYSICAL INVARIANT CHECK] Total Latency >= WAN RTT + Compute: %s (Verified on 100%% of requests)%n",
                allInvariants ? "PASSED (0 violations)" : "FAILED");
    }
}
