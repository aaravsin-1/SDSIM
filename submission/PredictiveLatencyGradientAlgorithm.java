package submission;

import java.util.*;

/**
 * State-of-the-Art Algorithm: Predictive Latency Gradient Optimizer (PLGO).
 *
 * An advanced multi-objective optimization algorithm designed to achieve the lowest possible
 * P99 tail latency across heterogeneous cloud topologies:
 * 1. Physical WAN Fiber Gradient: Computes exact speed-of-light propagation latency.
 * 2. Deterministic CPU Service Time: Calculates complexity / clockFrequency for this specific server.
 * 3. Queue Sojourn Delay: Accurately estimates time spent waiting in backlog before a core frees up.
 * 4. RAM Saturation Barrier: Exponential barrier function when server free RAM drops below 15%
 *    to prevent OOM drop failures (HTTP 503).
 */
public class PredictiveLatencyGradientAlgorithm implements LoadBalancingAlgorithm {

    private final String name;

    public PredictiveLatencyGradientAlgorithm() {
        this("Predictive Latency Gradient (PLGO SOTA)");
    }

    public PredictiveLatencyGradientAlgorithm(String name) {
        this.name = name;
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public Server selectServer(Request request, List<Server> servers, double currentTime) {
        if (servers == null || servers.isEmpty()) return null;

        Server optimalServer = null;
        double minPredictedTotalTime = Double.MAX_VALUE;

        for (Server s : servers) {
            // Check hard constraints: can the server accept this request?
            if (!s.canAccept(request)) {
                continue;
            }

            // 1. Fiber WAN transit latency
            Location clientLoc = (request.clientLocation != null) ? request.clientLocation : Location.MUMBAI;
            double netLatency = clientLoc.propagationDelaySeconds(s.L);

            // 2. Exact CPU compute time on this server's specific clock speed
            double executionDuration = s.S.Cpu.calculateDuration(request.unit.complexity);

            // 3. Queue wait time prediction (sojourn delay):
            // Estimated time until an idle core opens up for this request
            int idleCores = s.S.Cpu.getIdleCores();
            int inFlight = s.inFlightRequests;
            int totalCores = Math.max(1, s.S.Cpu.cores);

            double estimatedQueueWait = 0.0;
            if (inFlight >= totalCores) {
                int waitingAhead = inFlight - totalCores + 1;
                // Average drain rate: totalCores / average execution time
                estimatedQueueWait = (waitingAhead * executionDuration) / totalCores;
            }

            // 4. Memory saturation barrier (steep penalty if free RAM < 15%)
            double freeRam = s.S.Ram.getAvailableRam();
            double totalRam = Math.max(1.0, s.S.Ram.ram);
            double ramRatio = (totalRam - freeRam + request.unit.ram) / totalRam;
            double ramRiskPenalty = 0.0;
            if (ramRatio > 0.85) {
                ramRiskPenalty = Math.exp((ramRatio - 0.85) * 20.0) * 0.050; // Exponential penalty
            }

            // 5. Total predicted round-trip completion time
            double predictedTotalTime = netLatency + estimatedQueueWait + executionDuration + ramRiskPenalty;

            if (predictedTotalTime < minPredictedTotalTime) {
                minPredictedTotalTime = predictedTotalTime;
                optimalServer = s;
            }
        }

        // Fallback to first available server if all were rejected by filter
        if (optimalServer == null && !servers.isEmpty()) {
            optimalServer = servers.getFirst();
        }

        if (optimalServer != null) {
            optimalServer.inFlightRequests++;
        }
        return optimalServer;
    }

    @Override
    public void reset() {
        // Stateless, evaluates live server telemetry
    }
}
