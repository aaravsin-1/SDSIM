package submission;

import java.util.*;

/**
 * Discrete Event Simulation (DES) Engine.
 * Advances virtual time strictly from event to event using an event priority queue,
 * orchestrating the load balancer, servers, request streams, and configurable reliability policies.
 */
public class Simulation {
    public int start;
    public int stop;
    public double res = 0.001;
    public Time current_time;

    public LoadBalancer loadBalancer;
    public ArrayList<Server> ServerList;
    public ArrayList<Request> RequestList = new ArrayList<>();
    public final TreeMap<Double, List<Request>> scheduledRequests = new TreeMap<>();
    public final PriorityQueue<Event> eventQueue = new PriorityQueue<>();

    public ReliabilityPolicy reliabilityPolicy = ReliabilityPolicy.disabled();
    private final Random rand = new Random(42);
    private SimulationStats lastStats;
    private final Map<Integer, Server> serverBySid = new HashMap<>();
    private double lastActivityTime = 0.0;

    /** When true, events after {@code stop} seconds are not processed (set by the stop-horizon constructor). */
    public boolean enforceStopTime = false;

    public List<WorkloadTrace.ClosedUserSession> closedUserSessions = new ArrayList<>();
    private final Map<Integer, WorkloadTrace.ClosedUserSession> sessionByUserId = new HashMap<>();
    public boolean printReportOnEnd = true;

    public void setPrintReportOnEnd(boolean printReportOnEnd) {
        this.printReportOnEnd = printReportOnEnd;
    }

    public Simulation(int stop, ArrayList<Server> serverList, ArrayList<Request> requestList) {
        this.start = 0;
        this.stop = stop;
        this.enforceStopTime = true;
        this.current_time = new Time(start);
        this.ServerList = serverList != null ? serverList : new ArrayList<>();
        this.RequestList = requestList != null ? requestList : new ArrayList<>();
        this.loadBalancer = new LoadBalancer(this.ServerList);
    }

    public Simulation(LoadBalancer loadBalancer, ArrayList<Request> requestList) {
        this.start = 0;
        this.stop = 1000;
        this.current_time = new Time(start);
        this.loadBalancer = loadBalancer;
        this.ServerList = new ArrayList<>(loadBalancer.getServers());
        this.RequestList = requestList != null ? requestList : new ArrayList<>();
    }

    public Simulation(LoadBalancer loadBalancer, ArrayList<Request> requestList, ReliabilityPolicy reliabilityPolicy) {
        this(loadBalancer, requestList);
        this.reliabilityPolicy = reliabilityPolicy != null ? reliabilityPolicy : ReliabilityPolicy.disabled();
    }

    public void setClosedUserSessions(List<WorkloadTrace.ClosedUserSession> sessions) {
        this.closedUserSessions = sessions != null ? new ArrayList<>(sessions) : new ArrayList<>();
    }

    public void setReliabilityPolicy(ReliabilityPolicy policy) {
        this.reliabilityPolicy = policy != null ? policy : ReliabilityPolicy.disabled();
    }

    public void update_time(Time processing_time) {
        current_time = current_time.plus(processing_time.time);
    }

    /**
     * Initializes the simulation event queues from the configured requests or closed user sessions.
     */
    public void init() {
        scheduledRequests.clear();
        eventQueue.clear();
        sessionByUserId.clear();
        current_time = new Time(start);
        lastActivityTime = start;

        if (closedUserSessions != null && !closedUserSessions.isEmpty()) {
            RequestList.clear();
            for (WorkloadTrace.ClosedUserSession s : closedUserSessions) {
                s.reset(); // Sessions are stateful; rewind so the same population can be re-simulated
                sessionByUserId.put(s.userId, s);
                Request firstReq = s.nextRequest(0.0);
                if (firstReq != null) {
                    RequestList.add(firstReq);
                    eventQueue.add(new Event(firstReq.simTime.time, EventType.REQUEST_ARRIVAL, firstReq));
                }
            }
        } else {
            for (Request r : RequestList) {
                double time = r.simTime != null ? r.simTime.time : 0.0;
                scheduledRequests.computeIfAbsent(time, t -> new ArrayList<>()).add(r);

                // Queue initial arrival event into the DES event queue
                eventQueue.add(new Event(time, EventType.REQUEST_ARRIVAL, r));
            }
        }
    }

    /**
     * Preserves legacy batch processing loop on a single server.
     */
    public void runBatch(Server s) {
        Map.Entry<Double, List<Request>> next = scheduledRequests.pollFirstEntry();
        if (next != null) {
            double event_time = next.getKey();
            List<Request> batch = next.getValue();

            current_time = new Time(Math.max(current_time.time, event_time));
            double process_time = s.schedule(batch);
            current_time = current_time.plus(process_time);
        }
    }

    /**
     * Executes the complete Discrete Event Simulation using the priority queue.
     * Models network propagation in both directions, server backlogs, multi-core execution,
     * end-to-end client timeouts (HTTP 504), and client retries with backoff.
     */
    public int run() {
        init();

        serverBySid.clear();
        for (Server s : ServerList) {
            serverBySid.put(s.sid, s);
        }

        while (!eventQueue.isEmpty()) {
            Event event = eventQueue.poll();
            if (enforceStopTime && event.timestamp > stop) {
                break;
            }
            current_time = new Time(event.timestamp);

            switch (event.type) {
                case REQUEST_ARRIVAL -> handleArrival(event.request);
                case REQUEST_DISPATCH -> handleDispatch(event.request, event.server);
                case REQUEST_COMPLETION -> handleCompletion(event.request, event.server);
                case REQUEST_TIMEOUT -> handleTimeout(event.request);
            }
        }

        // Drain Phase: only reachable when the stop horizon cut the run short
        for (Server s : ServerList) {
            while (!s.backlogQueue.isEmpty()) {
                Request unserviced = s.backlogQueue.poll();
                if (unserviced.status == RequestStatus.QUEUED || unserviced.status == RequestStatus.PENDING) {
                    s.inFlightRequests = Math.max(0, s.inFlightRequests - 1);
                }
            }
        }

        this.lastStats = new SimulationStats(loadBalancer.getAlgorithm().getName(), RequestList, ServerList, lastActivityTime);
        this.end();
        return 0;
    }

    public List<Request> getRequestList() {
        return RequestList;
    }

    private double now() {
        return current_time.time;
    }

    private void touch(double time) {
        lastActivityTime = Math.max(lastActivityTime, time);
    }

    private void handleArrival(Request req) {
        touch(now());
        if (reliabilityPolicy.enableTimeouts) {
            req.timeoutSeconds = reliabilityPolicy.timeoutSeconds;
            eventQueue.add(new Event(req.getDeadline(), EventType.REQUEST_TIMEOUT, req));
        }

        Server target = loadBalancer.route(req, now());
        if (target != null) {
            // Schedule dispatch event at target server after network propagation delay
            eventQueue.add(new Event(req.dispatchTime, EventType.REQUEST_DISPATCH, req, target));
        } else {
            // Dropped at LB (route() already marked it DROPPED_BACKLOG_FULL)
            req.markDropped(RequestStatus.DROPPED_BACKLOG_FULL, now());
            afterFailure(req, now());
        }
    }

    private void handleDispatch(Request req, Server srv) {
        if (req.status.isFinished()) {
            // Client timed out while the request was in transit; the server discards it on arrival
            srv.inFlightRequests = Math.max(0, srv.inFlightRequests - 1);
            return;
        }
        touch(now());

        if (srv.S.Cpu.hasIdleCore() && srv.backlogQueue.isEmpty()) {
            // Start immediately on idle core
            tryStart(req, srv);
        } else if (srv.backlogQueue.size() < srv.queueLimit) {
            // Queue into server backlog
            srv.add(req);
            req.markQueued(now());
        } else {
            // Backlog overflow -> drop request
            srv.totalFailedQueue++;
            dropAtServer(req, srv, RequestStatus.DROPPED_BACKLOG_FULL);
        }
    }

    private void handleCompletion(Request req, Server srv) {
        touch(now());
        srv.S.Cpu.releaseCore();
        srv.finishWork(req.unit);
        srv.activeRequests.remove(req);
        srv.inFlightRequests = Math.max(0, srv.inFlightRequests - 1);

        if (req.status == RequestStatus.PROCESSING) {
            Location clientLoc = req.clientLocation != null ? req.clientLocation : Location.MUMBAI;
            double clientReceiveTime = now() + loadBalancer.oneWayLatencySeconds(clientLoc, srv);
            srv.totalCompleted++;

            if (reliabilityPolicy.enableTimeouts && clientReceiveTime > req.getDeadline()) {
                // The response is still on the wire when the client's deadline expires
                double deadline = req.getDeadline();
                req.markDropped(RequestStatus.DROPPED_TIMEOUT, deadline);
                loadBalancer.getAlgorithm().onRequestDropped(req, srv, deadline, RequestStatus.DROPPED_TIMEOUT);
                touch(deadline);
                afterFailure(req, deadline);
            } else {
                req.markCompleted(now(), clientReceiveTime);
                loadBalancer.getAlgorithm().onRequestCompleted(req, srv, now(), clientReceiveTime - req.arrivalTime);
                touch(clientReceiveTime);
                scheduleNextSessionRequest(req, clientReceiveTime);
            }
        }
        // Otherwise the client already timed out; the server just finished orphaned work

        drainBacklog(srv);
    }

    private void handleTimeout(Request req) {
        if (req.status.isFinished()) {
            return; // Response already delivered (or request already failed)
        }
        touch(now());
        Server srv = serverBySid.get(req.assignedServerId);

        if (req.status == RequestStatus.QUEUED && srv != null) {
            srv.backlogQueue.remove(req);
            srv.inFlightRequests = Math.max(0, srv.inFlightRequests - 1);
        }
        // DISPATCHED: in-flight count is released when it reaches the server (handleDispatch).
        // PROCESSING: the server keeps executing; the core and count are released on completion.

        req.markDropped(RequestStatus.DROPPED_TIMEOUT, now());
        if (srv != null) {
            loadBalancer.getAlgorithm().onRequestDropped(req, srv, now(), RequestStatus.DROPPED_TIMEOUT);
        }
        afterFailure(req, now());
    }

    /**
     * Starts queued requests while the server has idle cores. Iterative (not recursive), so a long
     * backlog of requests that each fail with OOM cannot overflow the stack.
     */
    private void drainBacklog(Server srv) {
        while (srv.S.Cpu.hasIdleCore() && !srv.backlogQueue.isEmpty()) {
            tryStart(srv.backlogQueue.poll(), srv);
        }
    }

    private void tryStart(Request req, Server srv) {
        // Stochastic random application exception check (HTTP 500)
        if (reliabilityPolicy.baselineExceptionRate > 0 && rand.nextDouble() < reliabilityPolicy.baselineExceptionRate) {
            dropAtServer(req, srv, RequestStatus.FAILED);
            return;
        }

        // Attempt memory allocation
        if (!srv.S.Ram.allocate(req.unit.ram)) {
            // Out of RAM (HTTP 503 / OOM)
            srv.totalFailedRam++;
            dropAtServer(req, srv, RequestStatus.DROPPED_RAM_OVERLOAD);
            return;
        }

        srv.S.Cpu.acquireCore();
        req.markStarted(now());
        srv.activeRequests.add(req);

        double duration = srv.S.Cpu.calculateDuration(req.unit.complexity);
        srv.totalCoreBusyTime += duration;

        // Schedule completion event
        eventQueue.add(new Event(now() + duration, EventType.REQUEST_COMPLETION, req, srv));
    }

    private void dropAtServer(Request req, Server srv, RequestStatus reason) {
        req.markDropped(reason, now());
        srv.inFlightRequests = Math.max(0, srv.inFlightRequests - 1);
        loadBalancer.getAlgorithm().onRequestDropped(req, srv, now(), reason);
        afterFailure(req, now());
    }

    /**
     * A request failed at failTime: the client either retries it or (in a closed loop) moves on.
     */
    private void afterFailure(Request failedReq, double failTime) {
        if (!checkAndScheduleRetry(failedReq, failTime)) {
            scheduleNextSessionRequest(failedReq, failTime);
        }
    }

    private boolean checkAndScheduleRetry(Request failedReq, double failTime) {
        if (reliabilityPolicy.enableRetries && failedReq.canRetry(reliabilityPolicy.maxRetries)) {
            double retryArrival = failTime + reliabilityPolicy.retryBackoffSeconds;
            Request retry = failedReq.createRetry(retryArrival);
            RequestList.add(retry);
            eventQueue.add(new Event(retryArrival, EventType.REQUEST_ARRIVAL, retry));
            return true;
        }
        return false;
    }

    /**
     * Closed-loop users think after each finished request (success or final failure), then send the next one.
     */
    private void scheduleNextSessionRequest(Request finishedReq, double finishTime) {
        if (finishedReq.sessionUserId < 0) return;
        WorkloadTrace.ClosedUserSession sess = sessionByUserId.get(finishedReq.sessionUserId);
        if (sess == null || !sess.hasMoreRequests()) return;

        double nextArrival = finishTime + sess.getThinkTimeForLastRequest();
        Request nextReq = sess.nextRequest(nextArrival);
        if (nextReq != null) {
            RequestList.add(nextReq);
            eventQueue.add(new Event(nextArrival, EventType.REQUEST_ARRIVAL, nextReq));
        }
    }

    public void end() {
        if (printReportOnEnd) {
            if (lastStats != null) {
                lastStats.printReport();
            } else {
                System.out.println("Simulation ended. Elapsed time: " + current_time);
            }
        }
    }

    public SimulationStats getStats() {
        return lastStats;
    }
}
