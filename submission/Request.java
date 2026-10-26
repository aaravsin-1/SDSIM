package submission;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Represents an individual client request in the load balancer simulation.
 * Tracks full end-to-end telemetry: arrival, network transmission, queue wait time,
 * CPU compute duration, and completion or drop status.
 */
public class Request {
    private static final AtomicInteger ID_GENERATOR = new AtomicInteger(0);

    public final int rid;
    public final String query;
    public final Work unit;
    public Location clientLocation;
    public Time simTime; // Scheduled arrival time in simulation

    // Timestamps for performance telemetry
    public double arrivalTime;     // Virtual time request entered LB
    public double dispatchTime;    // Virtual time request arrived at server
    public double startTime;       // Virtual time CPU core began processing
    public double serverCompletionTime; // Virtual time the server finished processing
    public double completionTime;  // Virtual time the client received the response (or the request was dropped)

    public int assignedServerId = -1;
    public RequestStatus status = RequestStatus.PENDING;
    public int done = 0; // Legacy compatibility: 0 = pending, 1 = done, -1 = failed
    public int retryCount = 0;
    public double timeoutSeconds = Double.MAX_VALUE;
    public int sessionUserId = -1; // Closed-loop user owning this request (-1 for open workloads)

    public Request(String query, Work work, Time simTime, Location clientLocation) {
        this.rid = ID_GENERATOR.incrementAndGet();
        this.query = query != null ? query : "req-" + this.rid;
        this.unit = work != null ? work : new Work(10.0, 50.0);
        this.simTime = simTime != null ? simTime : Time.zero();
        this.arrivalTime = this.simTime.time;
        this.clientLocation = clientLocation != null ? clientLocation : Location.MUMBAI;
    }

    public Request(String query, Work work, Time simTime) {
        this(query, work, simTime, Location.MUMBAI);
    }

    public Request(String query) {
        this(query, new Work(10.0, 50.0), Time.zero(), Location.MUMBAI);
    }

    public static void resetIdCounter() {
        ID_GENERATOR.set(0);
    }

    public void markDispatched(int serverId, double dispatchTime) {
        this.assignedServerId = serverId;
        this.dispatchTime = dispatchTime;
        this.status = RequestStatus.DISPATCHED;
    }

    public void markQueued(double queueTime) {
        this.status = RequestStatus.QUEUED;
    }

    public void markStarted(double startTime) {
        this.startTime = startTime;
        this.status = RequestStatus.PROCESSING;
    }

    public void markCompleted(double completionTime) {
        markCompleted(completionTime, completionTime);
    }

    /**
     * Marks the request completed: the server finished at serverCompletionTime and the
     * response reached the client at clientReceiveTime (after the return network leg).
     */
    public void markCompleted(double serverCompletionTime, double clientReceiveTime) {
        this.serverCompletionTime = serverCompletionTime;
        this.completionTime = clientReceiveTime;
        this.status = RequestStatus.COMPLETED;
        this.done = 1;
        if (this.unit != null) {
            this.unit.complete();
        }
    }

    public void markDropped(RequestStatus dropReason, double dropTime) {
        this.serverCompletionTime = dropTime;
        this.completionTime = dropTime;
        this.status = dropReason;
        this.done = -1;
        if (this.unit != null) {
            this.unit.fail();
        }
    }

    // Compatibility methods
    public void process() {
        this.done = 1;
        this.status = RequestStatus.COMPLETED;
    }

    public boolean check_done() {
        return this.done == 1;
    }

    public boolean canRetry(int maxRetries) {
        return retryCount < maxRetries;
    }

    public Request createRetry(double retryArrivalTime) {
        Work workCopy = new Work(this.unit.ram, this.unit.complexity);
        Request retryReq = new Request(this.query + "-retry" + (this.retryCount + 1), workCopy, new Time(retryArrivalTime), this.clientLocation);
        retryReq.retryCount = this.retryCount + 1;
        retryReq.timeoutSeconds = this.timeoutSeconds;
        retryReq.sessionUserId = this.sessionUserId;
        return retryReq;
    }

    /** Absolute virtual time at which the client gives up waiting (HTTP 504). */
    public double getDeadline() {
        return arrivalTime + timeoutSeconds;
    }

    // Telemetry latency metrics
    public double getNetworkLatency() {
        double requestLeg = Math.max(0.0, dispatchTime - arrivalTime);
        double responseLeg = status == RequestStatus.COMPLETED ? Math.max(0.0, completionTime - serverCompletionTime) : 0.0;
        return requestLeg + responseLeg;
    }

    public double getQueueLatency() {
        return Math.max(0.0, startTime - dispatchTime);
    }

    public double getProcessingLatency() {
        return Math.max(0.0, serverCompletionTime - startTime);
    }

    public double getTotalLatency() {
        if (!status.isFinished()) return 0.0;
        return Math.max(0.0, completionTime - arrivalTime);
    }

    @Override
    public String toString() {
        return String.format("Request[#%d, query='%s', status=%s, totalLatency=%.4fs]",
                rid, query, status.getDisplayName(), getTotalLatency());
    }
}
