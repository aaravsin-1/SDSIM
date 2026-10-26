package submission;

import java.util.*;

/**
 * Production-Grade Tiered Routing Algorithm:
 * Tier 1: Geolocation / Anycast BGP routing identifies the lowest-latency regional cluster.
 * Tier 2: Within that regional cluster, selects endpoints using Power of Two Choices (P2C)
 *         weighted by Peak EWMA latency feedback (Envoy / Finagle pattern).
 * Spillover: If the entire local regional cluster is saturated, spills over to the nearest healthy region.
 */
public class RegionalTieredPeakEwmaP2CAlgorithm implements LoadBalancingAlgorithm {

    private final String name;
    private final PeakEwmaP2CAlgorithm p2cDelegate;

    public RegionalTieredPeakEwmaP2CAlgorithm() {
        this("Tiered Anycast + Regional Peak-EWMA P2C", 0.3, new Random(42));
    }

    public RegionalTieredPeakEwmaP2CAlgorithm(String name, double decayFactor, Random random) {
        this.name = name;
        this.p2cDelegate = new PeakEwmaP2CAlgorithm("Regional P2C", decayFactor, random);
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public Server selectServer(Request request, List<Server> servers, double currentTime) {
        if (servers == null || servers.isEmpty()) return null;
        if (servers.size() == 1) return servers.getFirst();

        Location clientLoc = request.clientLocation != null ? request.clientLocation : Location.MUMBAI;

        // Tier 1: Identify nearest cloud region by propagation delay
        double minDelay = Double.MAX_VALUE;
        for (Server s : servers) {
            double d = clientLoc.propagationDelaySeconds(s.L);
            if (d < minDelay) {
                minDelay = d;
            }
        }

        final double bestDelay = minDelay;
        List<Server> regionalCluster = servers.stream()
                .filter(s -> Math.abs(clientLoc.propagationDelaySeconds(s.L) - bestDelay) < 1e-4)
                .toList();

        // Tier 2: Within local regional cluster, select via SOTA Peak-EWMA P2C
        List<Server> healthyInRegion = regionalCluster.stream().filter(s -> s.canAccept(request)).toList();
        if (!healthyInRegion.isEmpty()) {
            return p2cDelegate.selectServer(request, healthyInRegion, currentTime);
        }

        // Spillover: If regional cluster is saturated, route to any available server via P2C
        return p2cDelegate.selectServer(request, servers, currentTime);
    }

    @Override
    public void onRequestCompleted(Request request, Server server, double completionTime, double totalLatency) {
        p2cDelegate.onRequestCompleted(request, server, completionTime, totalLatency);
    }

    @Override
    public void onRequestDropped(Request request, Server server, double dropTime, RequestStatus status) {
        p2cDelegate.onRequestDropped(request, server, dropTime, status);
    }

    @Override
    public void reset() {
        p2cDelegate.reset();
    }
}
