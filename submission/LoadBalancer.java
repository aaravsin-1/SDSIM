package submission;

import java.util.*;

/**
 * LoadBalancer orchestrates the routing of requests to target servers using
 * a configurable LoadBalancingAlgorithm.
 * Computes network propagation latency and tracks routing telemetry.
 */
public class LoadBalancer {
    private final List<Server> servers;
    private LoadBalancingAlgorithm algorithm;

    // Routing telemetry
    private int totalRouted = 0;
    private int totalDropped = 0;
    private final Map<Integer, Integer> routingDistribution = new HashMap<>();

    public LoadBalancer(List<Server> servers, LoadBalancingAlgorithm algorithm) {
        if (servers == null || servers.isEmpty()) {
            throw new IllegalArgumentException("LoadBalancer requires at least one server");
        }
        this.servers = new ArrayList<>(servers);
        this.algorithm = algorithm != null ? algorithm : new RoundRobinAlgorithm();
    }

    public LoadBalancer(List<Server> servers) {
        this(servers, new RoundRobinAlgorithm());
    }

    public synchronized void setAlgorithm(LoadBalancingAlgorithm algorithm) {
        this.algorithm = algorithm;
    }

    public LoadBalancingAlgorithm getAlgorithm() {
        return algorithm;
    }

    public List<Server> getServers() {
        return Collections.unmodifiableList(servers);
    }

    /**
     * Routes an incoming request to the best server according to the active algorithm.
     * Calculates network propagation delay and marks the request's dispatch timestamp.
     * @return The target Server chosen to process the request, or null if dropped.
     */
    public synchronized Server route(Request request, double currentTime) {
        if (request == null) return null;

        Server target = algorithm.selectServer(request, servers, currentTime);

        if (target == null || !target.canAccept(request)) {
            totalDropped++;
            request.markDropped(RequestStatus.DROPPED_BACKLOG_FULL, currentTime);
            return null;
        }

        // Calculate network propagation delay from client origin to server location
        Location clientLoc = request.clientLocation != null ? request.clientLocation : Location.MUMBAI;
        double networkLatency = clientLoc.propagationDelaySeconds(target.L);
        double serverArrivalTime = currentTime + networkLatency;

        request.markDispatched(target.sid, serverArrivalTime);
        target.inFlightRequests++;

        totalRouted++;
        routingDistribution.put(target.sid, routingDistribution.getOrDefault(target.sid, 0) + 1);

        return target;
    }

    public synchronized int getTotalRouted() {
        return totalRouted;
    }

    public synchronized int getTotalDropped() {
        return totalDropped;
    }

    public synchronized Map<Integer, Integer> getRoutingDistribution() {
        return Collections.unmodifiableMap(routingDistribution);
    }

    public synchronized void reset() {
        totalRouted = 0;
        totalDropped = 0;
        routingDistribution.clear();
        if (algorithm != null) {
            algorithm.reset();
        }
        for (Server s : servers) {
            s.reset();
        }
    }
}
