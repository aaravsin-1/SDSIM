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

    public List<WorkloadTrace.ClosedUserSession> closedUserSessions = new ArrayList<>();
    private final Map<Integer, WorkloadTrace.ClosedUserSession> sessionByUserId = new HashMap<>();
    public boolean printReportOnEnd = true;

    public void setPrintReportOnEnd(boolean printReportOnEnd) {
        this.printReportOnEnd = printReportOnEnd;
    }

    public Simulation(int stop, ArrayList<Server> serverList, ArrayList<Request> requestList) {
        this.start = 0;
        this.stop = stop;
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

        if (closedUserSessions != null && !closedUserSessions.isEmpty()) {
            RequestList.clear();
            for (WorkloadTrace.ClosedUserSession s : closedUserSessions) {
                sessionByUserId.put(s.userId, s);
                Request firstReq = s.nextRequest(0.0);
                if (firstReq != null) {
                    if (reliabilityPolicy.enableTimeouts) {
                        firstReq.timeoutSeconds = reliabilityPolicy.timeoutSeconds;
                    }
                    RequestList.add(firstReq);
                    eventQueue.add(new Event(firstReq.simTime.time, EventType.REQUEST_ARRIVAL, firstReq));
                }
            }
        } else {
            for (Request r : RequestList) {
                if (reliabilityPolicy.enableTimeouts) {
                    r.timeoutSeconds = reliabilityPolicy.timeoutSeconds;
                }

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
     * Accurately models network propagation, server backlogs, multi-core execution,
     * gateway timeouts (HTTP 504), and client retries with backoff.
     */
    public int run() {
        init();

        // Track per-server in-flight discrete requests
        Map<Server, List<ActiveRequest>> serverActiveTasks = new HashMap<>();
        for (Server s : ServerList) {
            serverActiveTasks.put(s, new ArrayList<>());
        }

        while (!eventQueue.isEmpty()) {
            Event event = eventQueue.poll();
            current_time = new Time(event.timestamp);

            switch (event.type) {
                case REQUEST_ARRIVAL -> {
                    // 1. Request arrives at Load Balancer
                    Request req = event.request;
                    Server target = loadBalancer.route(req, current_time.time);

                    if (target != null) {
                        // Schedule dispatch event at target server after network propagation delay
                        eventQueue.add(new Event(req.dispatchTime, EventType.REQUEST_DISPATCH, req, target));
                    } else {
                        // Dropped at LB -> evaluate retry policy
                        req.markDropped(RequestStatus.DROPPED_BACKLOG_FULL, current_time.time);
                        checkAndScheduleRetry(req);
                    }
                }

                case REQUEST_DISPATCH -> {
                    // 2. Request reaches target server
                    Request req = event.request;
                    Server srv = event.server;

                    if (srv.S.Cpu.hasIdleCore() && srv.canAccept(req)) {
                        // Start immediately on idle core
                        startProcessing(req, srv, serverActiveTasks);
                    } else if (srv.canAccept(req)) {
                        // Queue into server backlog
                        srv.add(req);
                        req.markQueued(current_time.time);
                    } else {
                        // Backlog overflow -> drop request
                        req.markDropped(RequestStatus.DROPPED_BACKLOG_FULL, current_time.time);
                        srv.totalFailedQueue++;
                        srv.inFlightRequests = Math.max(0, srv.inFlightRequests - 1);
                        loadBalancer.getAlgorithm().onRequestDropped(req, srv, current_time.time, RequestStatus.DROPPED_BACKLOG_FULL);
                        checkAndScheduleRetry(req);
                    }
                }

                case REQUEST_COMPLETION -> {
                    // 3. Request finishes processing on server CPU core
                    Request req = event.request;
                    Server srv = event.server;

                    srv.S.Cpu.releaseCore();
                    srv.finishWork(req.unit);
                    req.markCompleted(current_time.time);
                    srv.totalCompleted++;
                    srv.inFlightRequests = Math.max(0, srv.inFlightRequests - 1);
                    loadBalancer.getAlgorithm().onRequestCompleted(req, srv, current_time.time, req.completionTime - req.arrivalTime);

                    // If closed-loop interactive user session, schedule next request dynamically
                    if (!sessionByUserId.isEmpty() && req.query != null && req.query.startsWith("user-")) {
                        try {
                            String[] parts = req.query.split("-");
                            if (parts.length >= 2) {
                                int uId = Integer.parseInt(parts[1]);
                                WorkloadTrace.ClosedUserSession sess = sessionByUserId.get(uId);
                                if (sess != null && sess.hasMoreRequests()) {
                                    double nextArrival = current_time.time + sess.getThinkTimeForLastRequest();
                                    Request nextReq = sess.nextRequest(nextArrival);
                                    if (nextReq != null) {
                                        if (reliabilityPolicy.enableTimeouts) {
                                            nextReq.timeoutSeconds = reliabilityPolicy.timeoutSeconds;
                                        }
                                        RequestList.add(nextReq);
                                        eventQueue.add(new Event(nextArrival, EventType.REQUEST_ARRIVAL, nextReq));
                                    }
                                }
                            }
                        } catch (Exception ignored) {}
                    }

                    // If server backlog has waiting requests, pop until we find one that hasn't timed out
                    while (!srv.backlogQueue.isEmpty()) {
                        Request nextInQueue = srv.backlogQueue.poll();

                        // Check client gateway timeout (HTTP 504)
                        if (reliabilityPolicy.enableTimeouts && (current_time.time - nextInQueue.dispatchTime) > reliabilityPolicy.timeoutSeconds) {
                            nextInQueue.markDropped(RequestStatus.DROPPED_TIMEOUT, current_time.time);
                            srv.inFlightRequests = Math.max(0, srv.inFlightRequests - 1);
                            checkAndScheduleRetry(nextInQueue);
                            continue; // Discard stale request, check next
                        }

                        startProcessing(nextInQueue, srv, serverActiveTasks);
                        break;
                    }
                }
            }
        }

        // Drain Phase: Reconcile any remaining in-flight requests in backlogs
        for (Server s : ServerList) {
            while (!s.backlogQueue.isEmpty()) {
                Request unserviced = s.backlogQueue.poll();
                if (unserviced.status == RequestStatus.QUEUED || unserviced.status == RequestStatus.PENDING) {
                    s.inFlightRequests = Math.max(0, s.inFlightRequests - 1);
                }
            }
        }

        this.lastStats = new SimulationStats(loadBalancer.getAlgorithm().getName(), RequestList, ServerList, current_time.time);
        this.end();
        return 0;
    }

    public List<Request> getRequestList() {
        return RequestList;
    }

    private void startProcessing(Request req, Server srv, Map<Server, List<ActiveRequest>> serverActiveTasks) {
        // Stochastic random application exception check (HTTP 500)
        if (reliabilityPolicy.baselineExceptionRate > 0 && rand.nextDouble() < reliabilityPolicy.baselineExceptionRate) {
            req.markDropped(RequestStatus.FAILED, current_time.time);
            srv.inFlightRequests = Math.max(0, srv.inFlightRequests - 1);
            checkAndScheduleRetry(req);

            if (!srv.backlogQueue.isEmpty()) {
                Request next = srv.backlogQueue.poll();
                startProcessing(next, srv, serverActiveTasks);
            }
            return;
        }

        srv.S.Cpu.acquireCore();
        req.markStarted(current_time.time);

        // Attempt memory allocation
        if (!srv.S.Ram.allocate(req.unit.ram)) {
            // Out of RAM (HTTP 503 / OOM)
            srv.S.Cpu.releaseCore();
            req.markDropped(RequestStatus.DROPPED_RAM_OVERLOAD, current_time.time);
            srv.totalFailedRam++;
            srv.inFlightRequests = Math.max(0, srv.inFlightRequests - 1);
            loadBalancer.getAlgorithm().onRequestDropped(req, srv, current_time.time, RequestStatus.DROPPED_RAM_OVERLOAD);
            checkAndScheduleRetry(req);

            // Check if another waiting request can run with less RAM
            if (!srv.backlogQueue.isEmpty()) {
                Request next = srv.backlogQueue.poll();
                startProcessing(next, srv, serverActiveTasks);
            }
            return;
        }

        double duration = srv.S.Cpu.calculateDuration(req.unit.complexity);
        srv.totalCoreBusyTime += duration;
        double completionTime = current_time.time + duration;

        // Schedule completion event
        eventQueue.add(new Event(completionTime, EventType.REQUEST_COMPLETION, req, srv));
    }

    private void checkAndScheduleRetry(Request failedReq) {
        if (reliabilityPolicy.enableRetries && failedReq.canRetry(reliabilityPolicy.maxRetries)) {
            double retryArrival = current_time.time + reliabilityPolicy.retryBackoffSeconds;
            Request retry = failedReq.createRetry(retryArrival);
            RequestList.add(retry);
            eventQueue.add(new Event(retryArrival, EventType.REQUEST_ARRIVAL, retry));
        }
    }

    private record ActiveRequest(Request req, double completionTime) {}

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
