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
        int minLoad = Integer.MAX_VALUE;

        for (Server s : servers) {
            if (!s.canAccept(request)) continue;
            double latency = clientLoc.propagationDelaySeconds(s.L);
            int load = s.activeCount() + s.backlog() + s.inFlightRequests;

            if (latency < minLatency - 1e-6) {
                minLatency = latency;
                minLoad = load;
                closestHealthy = s;
            } else if (Math.abs(latency - minLatency) <= 1e-6 && load < minLoad) {
                minLoad = load;
                closestHealthy = s;
            }
        }

        // Fallback to absolute closest if all are congested
        if (closestHealthy == null) {
            closestHealthy = servers.get(0);
            minLatency = Double.MAX_VALUE;
            minLoad = Integer.MAX_VALUE;
            for (Server s : servers) {
                double latency = clientLoc.propagationDelaySeconds(s.L);
                int load = s.activeCount() + s.backlog() + s.inFlightRequests;
                if (latency < minLatency - 1e-6) {
                    minLatency = latency;
                    minLoad = load;
                    closestHealthy = s;
                } else if (Math.abs(latency - minLatency) <= 1e-6 && load < minLoad) {
                    minLoad = load;
                    closestHealthy = s;
                }
            }
        }

        return closestHealthy;
    }
}
