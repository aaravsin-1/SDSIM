package submission;

import java.util.*;

/**
 * State-of-the-Art Algorithm: ParalleX / HPX Adaptive Active Work-Stealing.
 *
 * Inspired by High Performance ParalleX (HPX) active-messaging and work-stealing concepts:
 * 1. Tracks queue sojourn saturation ratio: (inFlightRequests / coreCount).
 * 2. If a local edge server begins to accumulate backlog beyond its saturation threshold,
 *    work is proactively "stolen" or migrated to higher-capacity core datacenters.
 * 3. Incorporates active backpressure: Quadratically scales cost as server buffer approaches
 *    maximum queue capacity to prevent dropped connections.
 */
public class HpxAdaptiveStealingAlgorithm implements LoadBalancingAlgorithm {

    private final String name;
    private final double stealThresholdRatio; // e.g., 2.0 requests per core triggers offloading

    public HpxAdaptiveStealingAlgorithm() {
        this("HPX Adaptive Work-Stealing (Active Task Graph)", 2.0);
    }

    public HpxAdaptiveStealingAlgorithm(String name, double stealThresholdRatio) {
        this.name = name;
        this.stealThresholdRatio = stealThresholdRatio;
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public Server selectServer(Request request, List<Server> servers, double currentTime) {
        if (servers == null || servers.isEmpty()) return null;

        Server bestServer = null;
        double lowestCost = Double.MAX_VALUE;

        for (Server s : servers) {
            int committedLoad = Math.max(s.backlog(), s.inFlightRequests);
            if (!s.canAccept(request) || committedLoad >= s.queueLimit) {
                continue;
            }

            // 1. Calculate physical core saturation ratio
            int cores = Math.max(1, s.S.Cpu.cores);
            double queueRatio = (double) s.inFlightRequests / cores;

            // 2. Physical network fiber latency
            Location clientLoc = (request.clientLocation != null) ? request.clientLocation : Location.MUMBAI;
            double netLatency = clientLoc.propagationDelaySeconds(s.L);

            // 3. Expected CPU compute time based on server clock frequency
            double computeTime = s.S.Cpu.calculateDuration(request.unit.complexity);

            // 4. HPX Adaptive Work-Stealing Penalty:
            // If local edge server exceeds threshold, heavily penalize it to offload work
            // to large core nodes that have surplus idle cores
            double stealingPenalty = 0.0;
            if (queueRatio > stealThresholdRatio) {
                stealingPenalty = (queueRatio - stealThresholdRatio) * 0.100; // 100ms penalty per saturation unit
            }

            // 5. Active Backpressure: Above 70% buffer use, cost grows quadratically with utilization
            double bufferUtilization = (double) committedLoad / Math.max(1, s.queueLimit);
            double backpressurePenalty = (bufferUtilization > 0.70) ? Math.pow(bufferUtilization * 10.0, 2) * 0.01 : 0.0;

            // Total composite scheduling score
            double totalCost = netLatency + (queueRatio * computeTime) + stealingPenalty + backpressurePenalty;

            if (totalCost < lowestCost) {
                lowestCost = totalCost;
                bestServer = s;
            }
        }

        // Fallback if all are saturated: pick server with lowest core queue ratio
        if (bestServer == null && !servers.isEmpty()) {
            Server minLoadServer = servers.getFirst();
            double minRatio = Double.MAX_VALUE;
            for (Server s : servers) {
                double r = (double) s.inFlightRequests / Math.max(1, s.S.Cpu.cores);
                if (r < minRatio) {
                    minRatio = r;
                    minLoadServer = s;
                }
            }
            bestServer = minLoadServer;
        }

        return bestServer;
    }

    @Override
    public void reset() {
        // Stateless, relies on live server state
    }
}
