package submission;

import java.util.ArrayList;

/**
 * Constructs Amazon AWS-scale multi-region fleet topologies using EC2 instance types.
 * Models Auto-Scaling Groups (ASGs), Elastic Load Balancers (ALB/NLB), and high-capacity
 * multi-AZ clusters with thousands of vCPUs and Terabytes of RAM.
 */
public class AwsFleetBuilder {

    /**
     * Builds a massive global multi-region Amazon EC2 fleet:
     * - us-east-1 (N. Virginia): Primary Compute & In-Memory Cache (c6i.32xlarge + r6i.32xlarge)
     * - us-west-2 (Oregon): West Coast Compute Cluster (c6i.32xlarge)
     * - eu-central-1 (Frankfurt): European Core Hub (c6i.32xlarge)
     * - ap-south-1 (Mumbai): Indian Subcontinent Core (c6i.32xlarge + m6i.32xlarge)
     * - ap-southeast-1 (Singapore): ASEAN Gateway (c6i.32xlarge)
     * - ap-northeast-1 (Tokyo): East Asia Compute Hub (c6i.32xlarge)
     *
     * Total Fleet: 28 instances, 3,584 vCPUs (1,792 physical cores) and 9 TiB (9,216 GiB) of RAM.
     */
    public static ArrayList<Server> buildHyperscaleFleet() {
        ArrayList<Server> fleet = new ArrayList<>();

        // US-East-1 (N. Virginia)
        fleet.addAll(buildAutoScalingGroup("aws-use1-c6i", Location.US_EAST, AwsInstanceType.C6I_32XLARGE, 4, 100000));
        fleet.addAll(buildAutoScalingGroup("aws-use1-r6i", Location.US_EAST, AwsInstanceType.R6I_32XLARGE, 2, 100000));

        // US-West-2 (Oregon)
        fleet.addAll(buildAutoScalingGroup("aws-usw2-c6i", Location.US_WEST, AwsInstanceType.C6I_32XLARGE, 4, 100000));

        // EU-Central-1 (Frankfurt)
        fleet.addAll(buildAutoScalingGroup("aws-euc1-c6i", Location.FRANKFURT, AwsInstanceType.C6I_32XLARGE, 4, 100000));

        // AP-South-1 (Mumbai)
        fleet.addAll(buildAutoScalingGroup("aws-aps1-c6i", Location.MUMBAI, AwsInstanceType.C6I_32XLARGE, 4, 100000));
        fleet.addAll(buildAutoScalingGroup("aws-aps1-m6i", Location.MUMBAI, AwsInstanceType.M6I_32XLARGE, 2, 100000));

        // AP-Southeast-1 (Singapore)
        fleet.addAll(buildAutoScalingGroup("aws-apse1-c6i", Location.SINGAPORE, AwsInstanceType.C6I_32XLARGE, 4, 100000));

        // AP-Northeast-1 (Tokyo)
        fleet.addAll(buildAutoScalingGroup("aws-apne1-c6i", Location.TOKYO, AwsInstanceType.C6I_32XLARGE, 4, 100000));

        return fleet;
    }

    /**
     * Builds an Auto Scaling Group (ASG) of N identical EC2 instances in a specific region.
     */
    public static ArrayList<Server> buildAutoScalingGroup(String prefix, Location location, AwsInstanceType instanceType, int count, int queueLimit) {
        ArrayList<Server> group = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            String name = String.format("%s-%02d", prefix, i);
            group.add(new Server(name, location, instanceType.toSpecs(), queueLimit));
        }
        return group;
    }

    /**
     * Prints fleet overview statistics (Total nodes, total vCPUs, total RAM).
     */
    public static void printFleetSummary(ArrayList<Server> fleet) {
        int totalCores = 0;
        int totalPhysicalCores = 0;
        double totalRamMb = 0.0;
        for (Server s : fleet) {
            totalCores += s.n_cores;
            totalPhysicalCores += s.S.Cpu.physicalCores;
            totalRamMb += s.S.Ram.ram;
        }

        System.out.println("==========================================================================================");
        System.out.println(" AMAZON HYPERSCALE MULTI-REGION FLEET INITIALIZED");
        System.out.println("==========================================================================================");
        System.out.printf("  Total EC2 Instances     : %10d nodes%n", fleet.size());
        System.out.printf("  Total Compute Capacity  : %10d vCPUs (%d physical cores, Intel Ice Lake SMT)%n", totalCores, totalPhysicalCores);
        System.out.printf("  Total Memory Capacity   : %10.1f GB (%.2f TB) RAM%n", totalRamMb / 1024.0, totalRamMb / (1024.0 * 1024.0));
        System.out.printf("  Global Availability     : 6 AWS Regions (us-east-1, us-west-2, eu-central-1,%n" +
                          "                                           ap-south-1, ap-southeast-1, ap-northeast-1)%n");
        System.out.println("==========================================================================================\n");
    }
}
