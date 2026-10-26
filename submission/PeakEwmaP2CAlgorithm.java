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
 * Peaks and drop penalties decay with virtual time (time constant PENALTY_DECAY_SECONDS), so a node
 * that stops receiving traffic after a penalty is eventually probed again instead of being starved forever.
 */
public class PeakEwmaP2CAlgorithm implements LoadBalancingAlgorithm {

    private final String name;
    private final double decayFactor; // Decay factor alpha (e.g. 0.3)
    private final Random random;
    private static final double PENALTY_DECAY_SECONDS = 1.0;
    private final Map<Server, EwmaTracker> serverTrackers = new HashMap<>(); // Keyed by identity: names may repeat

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

        // Sample from endpoints that can currently accept traffic (as production P2C balancers do);
        // fall back to the whole pool if none can, so the load balancer reports the drop.
        List<Server> pool = servers.stream().filter(sv -> sv.canAccept(request)).toList();
        if (pool.isEmpty()) pool = servers;
        if (pool.size() == 1) return pool.getFirst();

        // Sample two distinct random candidate servers (Power of Two Choices)
        int idx1 = random.nextInt(pool.size());
        int idx2 = random.nextInt(pool.size());
        while (idx2 == idx1) {
            idx2 = random.nextInt(pool.size());
        }

        Server s1 = pool.get(idx1);
        Server s2 = pool.get(idx2);

        boolean can1 = s1.canAccept(request);
        boolean can2 = s2.canAccept(request);

        Server chosen;
        if (can1 && !can2) {
            chosen = s1;
        } else if (!can1 && can2) {
            chosen = s2;
        } else {
            double cost1 = calculateExpectedCost(s1, request, currentTime);
            double cost2 = calculateExpectedCost(s2, request, currentTime);
            chosen = (cost1 <= cost2) ? s1 : s2;
        }

        return chosen;
    }

    private double calculateExpectedCost(Server server, Request request, double currentTime) {
        EwmaTracker tracker = serverTrackers.computeIfAbsent(server, k -> new EwmaTracker(0.020)); // 20ms baseline default
        double peakLatency = tracker.getPeakEwma(currentTime);
        
        // Add network propagation latency estimate to this server
        Location clientLoc = (request.clientLocation != null) ? request.clientLocation : Location.MUMBAI;
        double netLatency = clientLoc.propagationDelaySeconds(server.L);
        
        // Expected total queue + network delay
        return (server.inFlightRequests + 1) * (peakLatency + netLatency);
    }

    @Override
    public void onRequestCompleted(Request request, Server server, double completionTime, double totalLatency) {
        EwmaTracker tracker = serverTrackers.computeIfAbsent(server, k -> new EwmaTracker(totalLatency));
        tracker.update(totalLatency, decayFactor, completionTime);
    }

    @Override
    public void onRequestDropped(Request request, Server server, double dropTime, RequestStatus status) {
        // Harsh penalty for drops to immediately deter traffic from overloaded node
        EwmaTracker tracker = serverTrackers.computeIfAbsent(server, k -> new EwmaTracker(0.020));
        tracker.penalize(0.200, dropTime); // Add 200ms penalty that decays over time
    }

    @Override
    public void reset() {
        serverTrackers.clear();
    }

    /**
     * Tracks exponentially weighted moving average and peak latency.
     * The peak's excess over the EWMA and any drop penalty decay exponentially with virtual time.
     */
    private static class EwmaTracker {
        private double ewma;
        private double peak;
        private double penalty;
        private double lastTime;

        public EwmaTracker(double initialValue) {
            this.ewma = initialValue;
            this.peak = initialValue;
            this.penalty = 0.0;
            this.lastTime = 0.0;
        }

        private void decayTo(double now) {
            double dt = now - lastTime;
            if (dt <= 0) return;
            double factor = Math.exp(-dt / PENALTY_DECAY_SECONDS);
            peak = ewma + (peak - ewma) * factor;
            penalty *= factor;
            lastTime = now;
        }

        public synchronized void update(double observedLatency, double alpha, double now) {
            decayTo(now);
            this.ewma = (alpha * observedLatency) + ((1.0 - alpha) * this.ewma);
            // Peak jumps to any higher observation immediately, otherwise decays towards the EWMA
            this.peak = Math.max(this.ewma, Math.max(observedLatency, this.peak));
        }

        public synchronized void penalize(double penaltySeconds, double now) {
            decayTo(now);
            this.penalty += penaltySeconds;
        }

        public synchronized double getPeakEwma(double now) {
            decayTo(now);
            return Math.max(0.001, peak + penalty);
        }
    }
}
