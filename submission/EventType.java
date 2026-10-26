package submission;

/**
 * Event types for Discrete Event Simulation.
 */
public enum EventType {
    REQUEST_ARRIVAL,    // Request arrives at Load Balancer
    REQUEST_DISPATCH,   // Request finishes network transit and enters server backlog
    REQUEST_COMPLETION, // Server completes execution of a request on a CPU core
    REQUEST_TIMEOUT     // Client deadline expires (HTTP 504) if no response has arrived yet
}
