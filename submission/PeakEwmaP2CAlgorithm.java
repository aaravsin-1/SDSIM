package submission;

import java.util.*;

/**
 * State-of-the-Art Algorithm: Power of Two Random Choices with Peak EWMA
 * (Exponentially Weighted Moving Average).
 *
 * Modeled after the production-grade algorithm used by Twitter Finagle, Linkerd, and modern Envoy.
 * Instead of checking all servers (O(N)), it samples 2 candidate servers at random (O(1)),
 * and calculates the predicted latency cost:
 *
 *     Cost = (inFlightRequests + 1) * Peak_EWMA_Latency
 *
 * Peak EWMA quickly reacts to sudden latency degradation (e.g. JVM garbage collection,
 * database query locks) and penalizes dropped requests to divert traffic away from degrading nodes.
 */
public class PeakEwmaP2CAlgorithm implements LoadBalancingAlgorithm {

    private final String name;
    private final double decayFactor; // Decay factor alpha (e.g. 0.3)
    private final Random random;
    private final Map<String, EwmaTracker> serverTrackers = new HashMap<>();

    public PeakEwmaP2CAlgorithm() {
        this("P2C with Peak EWMA (Envoy/Finagle SOTA)", 0.3, new Random(42));
    }

    public PeakEwmaP2CAlgorithm(String name, double decayFactor, Random random) {
        this.name = name;
        this.decayFactor = decayFactor;
        this.random = random;
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public Server selectServer(Request request, List<Server> servers, double currentTime) {
        if (servers == null || servers.isEmpty()) return null;
        if (servers.size() == 1) return servers.getFirst();

        // Sample two distinct random candidate servers (Power of Two Choices)
        int idx1 = random.nextInt(servers.size());
        int idx2 = random.nextInt(servers.size());
        while (idx2 == idx1 && servers.size() > 1) {
            idx2 = random.nextInt(servers.size());
        }

        Server s1 = servers.get(idx1);
        Server s2 = servers.get(idx2);

        boolean can1 = s1.canAccept(request);
        boolean can2 = s2.canAccept(request);

        Server chosen;
        if (can1 && !can2) {
            chosen = s1;
        } else if (!can1 && can2) {
            chosen = s2;
        } else {
            double cost1 = calculateExpectedCost(s1, request);
            double cost2 = calculateExpectedCost(s2, request);
            chosen = (cost1 <= cost2) ? s1 : s2;
        }

        chosen.inFlightRequests++;
        return chosen;
    }

    private double calculateExpectedCost(Server server, Request request) {
        EwmaTracker tracker = serverTrackers.computeIfAbsent(server.name, k -> new EwmaTracker(0.020)); // 20ms baseline default
        double peakLatency = tracker.getPeakEwma();
        
        // Add network propagation latency estimate to this server
        Location clientLoc = (request.clientLocation != null) ? request.clientLocation : Location.MUMBAI;
        double netLatency = clientLoc.propagationDelaySeconds(server.L);
        
        // Expected total queue + network delay
        return (server.inFlightRequests + 1) * (peakLatency + netLatency);
    }

    @Override
    public void onRequestCompleted(Request request, Server server, double completionTime, double totalLatency) {
        EwmaTracker tracker = serverTrackers.computeIfAbsent(server.name, k -> new EwmaTracker(totalLatency));
        tracker.update(totalLatency, decayFactor);
    }

    @Override
    public void onRequestDropped(Request request, Server server, double dropTime, RequestStatus status) {
        // Harsh penalty for drops to immediately deter traffic from overloaded node
        EwmaTracker tracker = serverTrackers.computeIfAbsent(server.name, k -> new EwmaTracker(0.5));
        tracker.penalize(0.200); // Add 200ms penalty
    }

    @Override
    public void reset() {
        serverTrackers.clear();
    }

    /**
     * Tracks exponentially weighted moving average and peak latency.
     */
    private static class EwmaTracker {
        private double ewma;
        private double peak;

        public EwmaTracker(double initialValue) {
            this.ewma = initialValue;
            this.peak = initialValue;
        }

        public synchronized void update(double observedLatency, double alpha) {
            this.ewma = (alpha * observedLatency) + ((1.0 - alpha) * this.ewma);
            // Peak retains the maximum of observed and ewma, decaying towards ewma
            this.peak = Math.max(this.ewma, (0.5 * this.peak) + (0.5 * observedLatency));
        }

        public synchronized void penalize(double penaltySeconds) {
            this.ewma += penaltySeconds;
            this.peak += (penaltySeconds * 2.0);
        }

        public synchronized double getPeakEwma() {
            return Math.max(0.001, peak);
        }
    }
}
