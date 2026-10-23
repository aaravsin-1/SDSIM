package submission.examples;

import submission.*;
import java.util.*;

/**
 * Example 4: Capacity Planning & Breaking Point Stress Testing
 *
 * Demonstrates:
 *  - Using the CapacityLoadTester to automatically stress-test a cluster.
 *  - Stepping up arrival rate from 25% to 150% of nominal capacity.
 *  - Enforcing strict SLA thresholds (e.g. Max P99 Latency <= 0.5s, Pass Rate >= 99.0%).
 *  - Identifying the exact maximum sustainable throughput and breaking point.
 *
 * Run with: java -cp bin submission.examples.CapacityPlanningExample
 */
public class CapacityPlanningExample {
    public static void main(String[] args) {
        System.out.println("==========================================================================================");
        System.out.println(" EXAMPLE 4: AUTOMATED CAPACITY PLANNING & RAMP-UP STRESS TEST");
        System.out.println("==========================================================================================");

        // 1. Define a 3-node enterprise cluster
        ArrayList<Server> cluster = new ArrayList<>();
        cluster.add(new Server("Primary-Mumbai", Location.MUMBAI, Specs.standard(32768.0, 3500.0, 16), 5000));
        cluster.add(new Server("Secondary-Delhi", Location.DELHI, Specs.standard(16384.0, 3200.0, 8), 2500));
        cluster.add(new Server("Secondary-Bengaluru", Location.BENGALURU, Specs.standard(16384.0, 3200.0, 8), 2500));

        // Total Cores = 16 + 8 + 8 = 32 cores

        // 2. Define SLA Thresholds:
        //  - Maximum allowable P99 tail latency: 0.50 seconds
        //  - Minimum allowable request completion pass rate: 99.0%
        double slaMaxP99 = 0.50;
        double slaMinPassRate = 99.0;

        // 3. Run automated ramp-up stress test
        CapacityLoadTester.CapacityReport report = CapacityLoadTester.runRampUpTest(
            cluster,
            new LeastConnectionsAlgorithm(),
            slaMaxP99,
            slaMinPassRate
        );

        // 4. Print capacity recommendations for devops / SRE teams
        System.out.println("--- DEVOPS CAPACITY SIZING VERDICT ---");
        System.out.printf("Theoretical Maximum Capacity : %,10.1f req/sec%n", report.theoreticalMaxReqPerSec);
        System.out.printf("Safe Production Throughput   : %,10.1f req/sec (SLA compliant)%n", report.maxSafeOperatingThroughput);
        System.out.printf("Cluster Breaking Point       : %,10.1f req/sec (SLA violated)%n", report.breakingPointArrivalRate);
        System.out.printf("Recommended Auto-Scale Trigger: %,10.1f req/sec (70%% threshold)%n",
                report.maxSafeOperatingThroughput * 0.70);
    }
}
