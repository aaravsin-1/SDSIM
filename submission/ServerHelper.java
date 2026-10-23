package submission;

import java.util.ArrayList;
import java.util.List;

/**
 * Helper to easily construct server clusters with diverse locations and hardware specs.
 */
public class ServerHelper {

    /**
     * Creates N identical servers at a specific location.
     */
    public static ArrayList<Server> createCluster(int count, Location location, Specs specs) {
        ArrayList<Server> servers = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            String name = String.format("Srv-%s-%d", location.name().substring(0, 3), i);
            // Create independent RAM and CPU copies for each server
            Specs serverSpecs = Specs.standard(specs.Ram.ram, specs.Cpu.clockspeed, specs.Cpu.cores);
            servers.add(new Server(name, location, serverSpecs, 5000));
        }
        return servers;
    }

    /**
     * Creates a standard heterogeneous cluster across Indian tech hubs:
     * - Mumbai: High-performance primary data center (32 cores, 64GB RAM)
     * - Bengaluru: Mid-tier data center (16 cores, 32GB RAM)
     * - Delhi: Mid-tier data center (8 cores, 16GB RAM)
     * - Hyderabad: Entry-tier edge server (4 cores, 8GB RAM)
     */
    public static ArrayList<Server> createStandardCluster() {
        ArrayList<Server> cluster = new ArrayList<>();
        cluster.add(new Server("DC-Mumbai-Core", Location.MUMBAI, Specs.standard(65536.0, 3800.0, 32), 10000));
        cluster.add(new Server("DC-Bengaluru-App", Location.BENGALURU, Specs.standard(32768.0, 3400.0, 16), 5000));
        cluster.add(new Server("DC-Delhi-Edge", Location.DELHI, Specs.standard(16384.0, 3000.0, 8), 2500));
        cluster.add(new Server("DC-Hyderabad-Edge", Location.HYDERABAD, Specs.standard(8192.0, 2600.0, 4), 1000));
        return cluster;
    }

    /**
     * Creates a globally distributed multi-region cluster.
     */
    public static ArrayList<Server> createGlobalCluster() {
        ArrayList<Server> cluster = new ArrayList<>();
        cluster.add(new Server("APAC-Mumbai", Location.MUMBAI, Specs.highPerformance(), 10000));
        cluster.add(new Server("APAC-Singapore", Location.SINGAPORE, Specs.highPerformance(), 10000));
        cluster.add(new Server("EU-Frankfurt", Location.FRANKFURT, Specs.highPerformance(), 10000));
        cluster.add(new Server("US-Virginia", Location.US_EAST, Specs.highPerformance(), 10000));
        return cluster;
    }
}
