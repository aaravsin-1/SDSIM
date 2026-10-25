package submission.examples;

import submission.*;
import java.util.*;

/**
 * Example 1: Basic Cluster & Discrete Event Simulation
 *
 * Demonstrates:
 *  - Creating custom physical servers with specific CPU and RAM specs.
 *  - Assigning servers to geographical locations (Mumbai, Delhi).
 *  - Generating sequential client requests with computational complexity and RAM footprints.
 *  - Running the Discrete Event Simulator and reading the performance report.
 *
 * Run with: java -cp bin submission.examples.BasicClusterExample
 */
public class BasicClusterExample {
    public static void main(String[] args) {
        System.out.println("==========================================================================================");
        System.out.println(" EXAMPLE 1: BASIC CLUSTER & DISCRETE EVENT SIMULATION");
        System.out.println("==========================================================================================");

        // 1. Build hardware specifications for servers
        Specs webServerSpecs = Specs.standard(16384.0, 3200.0, 8); // 16GB RAM, 8 cores @ 3.2 GHz
        Specs appServerSpecs = Specs.standard(32768.0, 3600.0, 16); // 32GB RAM, 16 cores @ 3.6 GHz

        // 2. Instantiate servers in specific geographic locations
        Server webNode = new Server("Web-Mumbai-01", Location.MUMBAI, webServerSpecs, 1000);
        Server appNode = new Server("App-Delhi-01", Location.DELHI, appServerSpecs, 2000);

        ArrayList<Server> cluster = new ArrayList<>(List.of(webNode, appNode));

        // 3. Define workload demands (Reference-Clock Megacycles, RC-MC)
        Work smallWork = new Work(15.0, 60.0);   // 15 MB RAM, 60 RC-MC (~0.0188s duration on 3.2 GHz core)
        Work heavyWork = new Work(50.0, 200.0);  // 50 MB RAM, 200 RC-MC (~0.0625s duration on 3.2 GHz core)

        // 4. Create requests arriving over time
        ArrayList<Request> requests = new ArrayList<>();
        requests.add(new Request("GET /index.html", smallWork, new Time(0.0), Location.MUMBAI));
        requests.add(new Request("GET /api/user/profile", smallWork, new Time(0.01), Location.DELHI));
        requests.add(new Request("POST /api/reports/generate", heavyWork, new Time(0.03), Location.MUMBAI));

        // Generate a batch of 20 additional requests arriving at t = 0.05s
        RequestHelper helper = new RequestHelper(smallWork, 20, new Time(0.05), Location.MUMBAI);
        requests.addAll(helper.createRequests());

        // 5. Select a load balancing algorithm and create the Load Balancer
        LoadBalancer lb = new LoadBalancer(cluster, new RoundRobinAlgorithm());
        lb.setNetworkLatencyModel(LoadBalancer.NetworkLatencyModel.CALIBRATED_RTT);

        // 6. Execute Discrete Event Simulation
        Simulation sim = new Simulation(lb, requests);
        sim.run();

        // 7. Inspect stats programmatically
        SimulationStats stats = sim.getStats();
        System.out.println("--- SCRIPT SUMMARY ---");
        System.out.printf("Total Requests Processed: %d%n", stats.totalCompleted);
        System.out.printf("Virtual Simulation Time : %.4f seconds%n", stats.totalSimTimeSeconds);
        System.out.printf("Median Latency (P50)    : %.4f seconds%n", stats.p50Latency);
        System.out.printf("Tail Latency (P99)      : %.4f seconds%n", stats.p99Latency);
    }
}
