package submission;

import java.util.List;

/**
 * Resource-Aware load balancing algorithm.
 * Evaluates real-time server telemetry (free RAM and idle CPU cores)
 * to route requests to the server with the most compute headroom.
 */
public class ResourceAwareAlgorithm implements LoadBalancingAlgorithm {

    @Override
    public String getName() {
        return "Resource-Aware (Headroom)";
    }

    @Override
    public Server selectServer(Request request, List<Server> servers, double currentTime) {
        if (servers == null || servers.isEmpty()) return null;

        Server best = null;
        double bestScore = -1.0;

        for (Server s : servers) {
            if (!s.canAccept(request)) continue;

            // Compute composite score: normalized idle cores + normalized free RAM + queue headroom
            double idleCoreRatio = 1.0 - s.getCpuUtilization();
            double freeRamRatio = 1.0 - (s.getRamUtilization() / 100.0);
            double queueHeadroom = 1.0 - ((double) s.backlog() / Math.max(1, s.queueLimit));
            double compositeHeadroom = (idleCoreRatio * 0.4) + (freeRamRatio * 0.3) + (queueHeadroom * 0.3);

            if (compositeHeadroom > bestScore) {
                bestScore = compositeHeadroom;
                best = s;
            }
        }

        return (best != null) ? best : servers.get(0);
    }
}
