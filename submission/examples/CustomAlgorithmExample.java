package submission.examples;

import submission.*;
import java.util.*;

/**
 * Example 6: Implementing a Custom Load Balancing Strategy
 *
 * Demonstrates:
 *  - How to implement the LoadBalancingAlgorithm interface to create your own algorithm.
 *  - Implements the famous "Power of Two Random Choices" (P2C) algorithm
 *    (used in production by Envoy, NGINX, and Twitter/Finagle to avoid thundering herds).
 *  - P2C picks 2 random servers and routes to the one with the lower queue load.
 *  - Benchmarks your custom algorithm against standard Round Robin!
 *
 * Run with: java -cp bin submission.examples.CustomAlgorithmExample
 */
public class CustomAlgorithmExample {

    /**
     * Custom Implementation: Power of Two Random Choices (P2C)
     */
    public static class PowerOfTwoChoicesAlgorithm implements LoadBalancingAlgorithm {
        private final Random random = new Random(42);

        @Override
        public String getName() {
            return "Power of Two Choices (P2C Custom)";
        }

        @Override
        public Server selectServer(Request request, List<Server> servers, double currentTime) {
            if (servers == null || servers.isEmpty()) return null;
            if (servers.size() == 1) return servers.get(0);

            // 1. Pick two distinct server candidates at random
            int idx1 = random.nextInt(servers.size());
            int idx2 = random.nextInt(servers.size());
            while (idx2 == idx1 && servers.size() > 1) {
                idx2 = random.nextInt(servers.size());
            }

            Server s1 = servers.get(idx1);
            Server s2 = servers.get(idx2);

            // 2. Compare their current loads (in-flight + backlog)
            int load1 = s1.inFlightRequests + s1.backlog();
            int load2 = s2.inFlightRequests + s2.backlog();

            // 3. Return the candidate with lower load that can accept the request
            if (s1.canAccept(request) && (!s2.canAccept(request) || load1 <= load2)) {
                return s1;
            } else if (s2.canAccept(request)) {
                return s2;
            }

            return s1; // Fallback
        }
    }

    public static void main(String[] args) {
        System.out.println("==========================================================================================");
        System.out.println(" EXAMPLE 6: EXTENDING SDSim WITH A CUSTOM LOAD BALANCING ALGORITHM (P2C)");
        System.out.println("==========================================================================================");

        // 1. Build a 5-node cluster
        ArrayList<Server> cluster = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            cluster.add(new Server("Node-0" + i, Location.MUMBAI, Specs.entryTier(), 1000));
        }

        // 2. Generate a heavy burst of 100 requests (80 RC-MC reference-clock megacycles)
        Work work = new Work(15.0, 80.0);
        ArrayList<Request> requests = RequestHelper.createBurst(work, 100, 0.0, Location.MUMBAI);

        // 3. Benchmark Custom P2C Algorithm
        System.out.println("--- BENCHMARKING CUSTOM P2C ALGORITHM ---");
        LoadBalancer customLb = new LoadBalancer(cluster, new PowerOfTwoChoicesAlgorithm());
        customLb.setNetworkLatencyModel(LoadBalancer.NetworkLatencyModel.CALIBRATED_RTT);
        Simulation customSim = new Simulation(customLb, new ArrayList<>(requests));
        customSim.run();

        // 4. Benchmark Standard Round Robin on fresh cluster
        System.out.println("--- BENCHMARKING STANDARD ROUND ROBIN ---");
        for (Server s : cluster) s.reset();
        LoadBalancer rrLb = new LoadBalancer(cluster, new RoundRobinAlgorithm());
        rrLb.setNetworkLatencyModel(LoadBalancer.NetworkLatencyModel.CALIBRATED_RTT);
        Simulation rrSim = new Simulation(rrLb, new ArrayList<>(requests));
        rrSim.run();

        // 5. Compare performance
        System.out.println("--- ALGORITHM COMPARISON ---");
        System.out.printf("Custom P2C P99 Tail Latency   : %.4f seconds (Avg: %.4fs)%n",
                customSim.getStats().p99Latency, customSim.getStats().avgTotalLatency);
        System.out.printf("Round Robin P99 Tail Latency : %.4f seconds (Avg: %.4fs)%n",
                rrSim.getStats().p99Latency, rrSim.getStats().avgTotalLatency);
        System.out.println("\nConclusion: Writing custom algorithms in SDSim is as simple as implementing selectServer()!");
    }
}
