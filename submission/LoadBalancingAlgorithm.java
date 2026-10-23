package submission;

import java.util.List;

/**
 * Strategy interface for load balancing algorithms.
 */
public interface LoadBalancingAlgorithm {
    /**
     * Returns human-readable name of the algorithm.
     */
    String getName();

    /**
     * Selects the best server to handle the incoming request.
     * @param request The incoming request with work specs and client location.
     * @param servers The available pool of servers.
     * @param currentTime The current virtual simulation time.
     * @return The chosen Server, or null if no server can accept the request.
     */
    Server selectServer(Request request, List<Server> servers, double currentTime);

    /**
     * Resets algorithm internal state (e.g. round-robin counters).
     */
    default void reset() {}

    /**
     * Lifecycle callback invoked when a request completes successfully.
     * Used by feedback-driven algorithms (e.g. Peak EWMA, Adaptive Backpressure).
     */
    default void onRequestCompleted(Request request, Server server, double completionTime, double totalLatency) {}

    /**
     * Lifecycle callback invoked when a request is dropped due to buffer or memory limits.
     */
    default void onRequestDropped(Request request, Server server, double dropTime, RequestStatus status) {}
}
