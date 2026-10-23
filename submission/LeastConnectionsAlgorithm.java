package submission;

import java.util.List;

/**
 * Least Connections load balancing algorithm.
 * Routes traffic to the server with the fewest active and backlog queued requests.
 */
public class LeastConnectionsAlgorithm implements LoadBalancingAlgorithm {

    @Override
    public String getName() {
        return "Least Connections";
    }

    @Override
    public Server selectServer(Request request, List<Server> servers, double currentTime) {
        if (servers == null || servers.isEmpty()) return null;

        Server best = null;
        int minLoad = Integer.MAX_VALUE;

        for (Server s : servers) {
            int currentLoad = s.activeCount() + s.backlog() + s.inFlightRequests;
            if (s.canAccept(request) && currentLoad < minLoad) {
                minLoad = currentLoad;
                best = s;
            }
        }

        // Fallback if all servers report overload
        if (best == null) {
            best = servers.get(0);
            for (Server s : servers) {
                int load = s.activeCount() + s.backlog() + s.inFlightRequests;
                if (load < minLoad) {
                    minLoad = load;
                    best = s;
                }
            }
        }

        return best;
    }
}
