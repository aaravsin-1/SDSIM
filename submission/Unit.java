package submission;

import java.util.*;

/**
 * Example custom test script showing how to build your own cluster topology,
 * configure custom EC2 instances or raw hardware specs, generate tailored request traffic,
 * choose any load balancing algorithm, and inspect the performance report.
 *
 * Run with: java -cp . submission.Unit
 */
public class Unit {
    public static void main(String[] args) {
        System.out.println("=== RUNNING CUSTOM USER SIMULATION SCRIPT ===");

        // -------------------------------------------------------------
        // STEP 1: DEFINE HARDWARE & SERVERS
        // -------------------------------------------------------------
        // Option A: Build custom CPU and RAM from scratch (like your original Unit.java)
        CPU cpu1 = new CPU(3500, 16);  // 3.5 GHz, 16 cores
        RAM ram1 = new RAM(32768);    // 32 GB RAM
        SPECS specs1 = new SPECS(ram1, cpu1);
        Server s1 = new Server("DC-Mumbai-Custom", Location.MUMBAI, specs1, 5000);

        // Option B: Use real AWS EC2 instance presets (c6i, m6i, r6i)
        Server s2 = new Server("AWS-Delhi-C6i", Location.DELHI, AwsInstanceType.C6I_16XLARGE.toSpecs(), 5000);
        Server s3 = new Server("AWS-Bengaluru-M6i", Location.BENGALURU, AwsInstanceType.M6I_16XLARGE.toSpecs(), 5000);

        ArrayList<Server> serverCluster = new ArrayList<>(List.of(s1, s2, s3));

        // -------------------------------------------------------------
        // STEP 2: DEFINE WORKLOAD & REQUESTS
        // -------------------------------------------------------------
        // Work defines resource demand: 25 MB RAM, 100 complexity units
        // Duration on 3500 MHz CPU = 100 / 3500 = ~0.0285s
        Work normalWork = new Work(25.0, 100.0);
        Work heavyAiWork = new Work(120.0, 450.0); // Heavy AI request

        ArrayList<Request> requests = new ArrayList<>();

        // Add individual bespoke requests arriving at specific times
        requests.add(new Request("GET /home", normalWork, new Time(0.0), Location.MUMBAI));
        requests.add(new Request("POST /checkout", normalWork, new Time(0.02), Location.DELHI));
        requests.add(new Request("POST /ai/infer", heavyAiWork, new Time(0.05), Location.BENGALURU));

        // Use RequestHelper to create a batch of 50 requests arriving at t = 0.10s
        RequestHelper batchHelper = new RequestHelper(normalWork, 50, new Time(0.10), Location.DELHI);
        requests.addAll(batchHelper.createRequests());

        // Add a burst of 50 requests arriving at t = 0.25s from Mumbai
        requests.addAll(RequestHelper.createBurst(normalWork, 50, 0.25, Location.MUMBAI));

        // -------------------------------------------------------------
        // STEP 3: PICK A LOAD BALANCING ALGORITHM
        // -------------------------------------------------------------
        // Try any of:
        //  - new LeastConnectionsAlgorithm()
        //  - new GeoProximityAlgorithm()
        //  - new WeightedRoundRobinAlgorithm()
        //  - new ResourceAwareAlgorithm()
        //  - new RoundRobinAlgorithm()
        LoadBalancingAlgorithm selectedAlgo = new RoundRobinAlgorithm();
        LoadBalancer lb = new LoadBalancer(serverCluster, selectedAlgo);

        // -------------------------------------------------------------
        // STEP 4: (OPTIONAL) CONFIGURE RELIABILITY POLICY
        // -------------------------------------------------------------
        // Users can easily customize or disable failure behaviors:
        //  - ReliabilityPolicy.disabled() -> ideal queue model (no timeouts, no retries)
        //  - ReliabilityPolicy.standard() -> 3.0s timeout, 2 retries, 50ms backoff
        //  - ReliabilityPolicy.strict()   -> 1.0s timeout, 0 retries
        // Or build your own custom policy:
        ReliabilityPolicy customPolicy = ReliabilityPolicy.builder()
                .withTimeout(2.0)                // Abort if queued longer than 2.0s (HTTP 504)
                .withRetries(2, 0.05)            // Retry up to 2 times with 50ms backoff
                .withRandomExceptionRate(0.001)  // 0.1% baseline internal error (HTTP 500)
                .build();

        // -------------------------------------------------------------
        // STEP 5: RUN SIMULATION & VIEW REPORT
        // -------------------------------------------------------------
        Simulation sim = new Simulation(lb, requests, customPolicy);
        sim.run();

        // Access results programmatically if you want to assert or test:
        SimulationStats stats = sim.getStats();
        System.out.printf("Completed: %d/%d requests (P99: %.4fs, Timeout Drops: %d, Retries: %d)%n",
                stats.totalCompleted, stats.totalSubmitted, stats.p99Latency,
                stats.totalDroppedTimeout, stats.totalRetriesAttempted);
    }
}
