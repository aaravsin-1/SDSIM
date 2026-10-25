package submission.examples;

import submission.*;
import java.util.*;

/**
 * Example 3: Reliability Policy, Gateway Timeouts (HTTP 504), and Client Retries
 *
 * Demonstrates:
 *  - Configuring ReliabilityPolicy for timeouts and retry storms.
 *  - What happens when a slow request blocks a queue and clients lose patience.
 *  - Automatic request retrying with backoff.
 *  - Detecting OOM (RAM overload) vs Buffer Saturation vs Timeout drops.
 *
 * Run with: java -cp bin submission.examples.ReliabilityAndTimeoutExample
 */
public class ReliabilityAndTimeoutExample {
    public static void main(String[] args) {
        System.out.println("==========================================================================================");
        System.out.println(" EXAMPLE 3: FAULT TOLERANCE, GATEWAY TIMEOUTS (504), AND CLIENT RETRIES");
        System.out.println("==========================================================================================");

        // 1. Create a single constrained edge node (1 CPU core, limited RAM)
        // 1 core @ 1000 MHz, 100 MB RAM, queue buffer capacity of 5 requests
        Specs constrainedSpecs = Specs.standard(100.0, 1000.0, 1);
        Server edgeNode = new Server("Constrained-Edge-01", Location.MUMBAI, constrainedSpecs, 5);
        ArrayList<Server> cluster = new ArrayList<>(List.of(edgeNode));

        // 2. Configure a strict cloud ReliabilityPolicy
        // Client timeout: 1.0 second (if waiting in backlog > 1.0s, abort request)
        // Client retries: retry up to 2 times with 100ms backoff
        ReliabilityPolicy policy = ReliabilityPolicy.builder()
                .withTimeout(1.0)               // 1.0s gateway timeout
                .withRetries(2, 0.10)           // 2 retries with 100ms backoff
                .withRandomExceptionRate(0.0)
                .build();

        System.out.println("Active Reliability Policy: " + policy);

        // 3. Craft an adversarial workload:
        //  - Request 1 is a massive long-running batch job (5,000 RC-MC = 5.0 seconds CPU compute on 1000MHz core)
        //  - Requests 2 to 6 are normal web requests arriving right behind it at t = 0.05s (50 RC-MC = 0.05s compute)
        Work heavyJob = new Work(30.0, 5000.0);
        Work webJob = new Work(20.0, 50.0);

        ArrayList<Request> requests = new ArrayList<>();
        requests.add(new Request("Adversarial-SlowJob", heavyJob, new Time(0.0), Location.MUMBAI));

        for (int i = 1; i <= 5; i++) {
            requests.add(new Request("ClientReq-" + i, webJob, new Time(0.05), Location.MUMBAI));
        }

        // 4. Run simulation with ReliabilityPolicy attached and calibrated WAN RTT
        LoadBalancer lb = new LoadBalancer(cluster, new RoundRobinAlgorithm());
        lb.setNetworkLatencyModel(LoadBalancer.NetworkLatencyModel.CALIBRATED_RTT);
        Simulation sim = new Simulation(lb, requests, policy);
        sim.run();

        // 5. Inspect the telemetry report
        SimulationStats stats = sim.getStats();
        System.out.println("--- RELIABILITY OBSERVATIONS ---");
        System.out.printf("Total Requests Processed (including retries): %d%n", stats.totalSubmitted);
        System.out.printf("Successful Completions                      : %d%n", stats.totalCompleted);
        System.out.printf("Stale Timeout Drops (HTTP 504)              : %d%n", stats.totalDroppedTimeout);
        System.out.printf("Client Retries Attempted                    : %d%n", stats.totalRetriesAttempted);
        System.out.println("Notice: The server did NOT waste CPU crunching requests 2-5 because their");
        System.out.println("wait time in the queue exceeded 1.0s. The server dropped them immediately as stale!");
    }
}
