package submission.examples;

import submission.*;
import java.util.*;

/**
 * Example 2: AWS Multi-Region Cloud Fleet & Geo-Aware Routing
 *
 * Demonstrates:
 *  - Building an Amazon AWS multi-region fleet using EC2 instance type presets (c6i, r6i).
 *  - Simulating cross-continental network latency via Haversine great-circle fiber optics.
 *  - Comparing Geo-Proximity (pinning users to nearest AWS Region) against Least Connections.
 *
 * Run with: java -cp bin submission.examples.AwsMultiRegionExample
 */
public class AwsMultiRegionExample {
    public static void main(String[] args) {
        System.out.println("==========================================================================================");
        System.out.println(" EXAMPLE 2: AWS MULTI-REGION CLUSTER & GEO-AWARE ROUTING");
        System.out.println("==========================================================================================");

        // 1. Provision EC2 instances across 4 global AWS regions
        ArrayList<Server> fleet = new ArrayList<>();
        // us-east-1 (N. Virginia): 64-vCPU / 32 physical core compute-optimized instance
        fleet.add(new Server("aws-use1-c6i", Location.US_EAST, AwsInstanceType.C6I_16XLARGE.toSpecs(), 5000));
        // eu-central-1 (Frankfurt): 64-vCPU / 32 physical core compute-optimized instance
        fleet.add(new Server("aws-euc1-c6i", Location.FRANKFURT, AwsInstanceType.C6I_16XLARGE.toSpecs(), 5000));
        // ap-south-1 (Mumbai): 128-vCPU / 64 physical core memory-optimized instance (1 TB RAM)
        fleet.add(new Server("aws-aps1-r6i", Location.MUMBAI, AwsInstanceType.R6I_32XLARGE.toSpecs(), 5000));
        // ap-northeast-1 (Tokyo): 64-vCPU / 32 physical core compute-optimized instance
        fleet.add(new Server("aws-apne1-c6i", Location.TOKYO, AwsInstanceType.C6I_16XLARGE.toSpecs(), 5000));

        System.out.println("Provisioned AWS Multi-Region Fleet:");
        for (Server s : fleet) {
            System.out.printf("  %-16s Region: %-15s vCPUs: %3d (physical: %2d)  RAM: %,8.0f MB  SMT: %s%n",
                    s.name, s.L.awsRegionCode, s.n_cores, s.S.Cpu.physicalCores, s.S.Ram.ram, s.S.Cpu.architectureProfile.architectureName);
        }
        System.out.println();

        // 2. Generate requests originating from clients worldwide
        Work queryWork = new Work(20.0, 14.0); // 20 MB RAM, 14 RC-MC (~4.0ms on 3.5 GHz core)
        ArrayList<Request> geoWorkload = new ArrayList<>();

        // Clients in North America, Europe, India, and East Asia
        for (int i = 1; i <= 25; i++) {
            geoWorkload.add(new Request("US-User-" + i, queryWork, new Time(i * 0.005), Location.US_EAST));
            geoWorkload.add(new Request("EU-User-" + i, queryWork, new Time(i * 0.005), Location.FRANKFURT));
            geoWorkload.add(new Request("IN-User-" + i, queryWork, new Time(i * 0.005), Location.MUMBAI));
            geoWorkload.add(new Request("JP-User-" + i, queryWork, new Time(i * 0.005), Location.TOKYO));
        }

        // 3. Test with Geo-Proximity (Latency-Aware) Algorithm with Calibrated Regional WAN RTT
        System.out.println("--- RUNNING GEO-PROXIMITY (LATENCY-AWARE) ROUTING ---");
        LoadBalancer geoLb = new LoadBalancer(fleet, new GeoProximityAlgorithm());
        geoLb.setNetworkLatencyModel(LoadBalancer.NetworkLatencyModel.CALIBRATED_RTT);
        Simulation geoSim = new Simulation(geoLb, new ArrayList<>(geoWorkload));
        geoSim.run();

        // 4. Test with Least Connections Algorithm on fresh fleet with Calibrated Regional WAN RTT
        System.out.println("--- RUNNING LEAST CONNECTIONS (QUEUE BALANCING) ROUTING ---");
        for (Server s : fleet) s.reset();
        LoadBalancer lcLb = new LoadBalancer(fleet, new LeastConnectionsAlgorithm());
        lcLb.setNetworkLatencyModel(LoadBalancer.NetworkLatencyModel.CALIBRATED_RTT);
        Simulation lcSim = new Simulation(lcLb, new ArrayList<>(geoWorkload));
        lcSim.run();

        System.out.println("--- COMPARISON SUMMARY ---");
        System.out.printf("Geo-Proximity Avg Network Latency: %.4f s (Routes locally to lowest ping)%n",
                geoSim.getStats().avgNetworkLatency);
        System.out.printf("Least Connections Avg Network Lat: %.4f s (Distributes evenly across globe)%n",
                lcSim.getStats().avgNetworkLatency);
    }
}
