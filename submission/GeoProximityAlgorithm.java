package submission;

import java.util.List;

/**
 * Geo-Proximity / Latency-Aware load balancing algorithm.
 * Uses client coordinates and server coordinates to select the server
 * with the lowest network propagation delay, with fallback if the nearest server is overloaded.
 */
public class GeoProximityAlgorithm implements LoadBalancingAlgorithm {

    @Override
    public String getName() {
        return "Geo-Proximity (Latency-Aware)";
    }

    @Override
    public Server selectServer(Request request, List<Server> servers, double currentTime) {
        if (servers == null || servers.isEmpty()) return null;

        Location clientLoc = request.clientLocation != null ? request.clientLocation : Location.MUMBAI;
        Server closestHealthy = null;
        double minLatency = Double.MAX_VALUE;

        for (Server s : servers) {
            double latency = clientLoc.propagationDelaySeconds(s.L);
            if (s.canAccept(request) && latency < minLatency) {
                minLatency = latency;
                closestHealthy = s;
            }
        }

        // Fallback to absolute closest if all are congested
        if (closestHealthy == null) {
            closestHealthy = servers.get(0);
            for (Server s : servers) {
                double latency = clientLoc.propagationDelaySeconds(s.L);
                if (latency < minLatency) {
                    minLatency = latency;
                    closestHealthy = s;
                }
            }
        }

        return closestHealthy;
    }
}
