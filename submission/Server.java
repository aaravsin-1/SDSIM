package submission;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Server represents a physical or virtual machine with specific CPU, RAM, and Location.
 * Supports both batch-level multi-core scheduling and discrete event handling.
 */
public class Server {
    private static final AtomicInteger ID_GENERATOR = new AtomicInteger(0);

    public final int sid;
    public final String name;
    public Location L;
    public Specs S;
    public final int queueLimit;

    public double available_ram;
    public double clock_speed;
    public int n_cores;
    public String status = "OK";
    public int inFlightRequests = 0; // Requests currently routed by LB and in-flight/queued

    public final Queue<Request> backlogQueue = new ArrayDeque<>();
    public final List<Request> activeRequests = new ArrayList<>();
    public final ArrayList<Request> requests = new ArrayList<>(); // Legacy compatibility list

    // Performance telemetry
    public int totalReceived = 0;
    public int totalCompleted = 0;
    public int totalFailedRam = 0;
    public int totalFailedQueue = 0;
    public int peakQueueDepth = 0;
    public double totalCoreBusyTime = 0.0;

    public Server(String name, Location location, Specs specs, int queueLimit) {
        if (specs == null) {
            throw new IllegalArgumentException("Specs cannot be null");
        }
        this.sid = ID_GENERATOR.incrementAndGet();
        this.name = name != null ? name : "Server-" + this.sid;
        this.L = location != null ? location : Location.MUMBAI;
        this.S = specs;
        this.queueLimit = queueLimit >= 0 ? queueLimit : 10000;

        this.n_cores = specs.Cpu.cores;
        this.clock_speed = specs.Cpu.clockspeed;
        this.available_ram = specs.Ram.ram;
    }

    public Server(Location location, Specs specs) {
        this("Server-" + (ID_GENERATOR.get() + 1), location, specs, 10000);
    }

    public Server(Specs specs) {
        this(Location.MUMBAI, specs);
    }

    public static void resetIdCounter() {
        ID_GENERATOR.set(0);
    }

    public void add(Request r) {
        requests.add(r);
        backlogQueue.add(r);
        if (backlogQueue.size() > peakQueueDepth) {
            peakQueueDepth = backlogQueue.size();
        }
    }

    public int backlog() {
        return backlogQueue.size();
    }

    public int activeCount() {
        return activeRequests.size();
    }

    public double getRamUtilization() {
        return S.Ram.getUtilizationPercent();
    }

    public double getCpuUtilization() {
        return S.Cpu.getCoreUtilization();
    }

    /**
     * Number of requests committed to this server: in transit, queued, or executing.
     * Falls back to backlog + active when requests were placed directly (e.g. in unit tests).
     */
    public int currentLoad() {
        return Math.max(inFlightRequests, activeCount() + backlog());
    }

    /**
     * Whether the server is administratively in service (not OFFLINE / DRAINING / DOWN).
     */
    public boolean isOnline() {
        return status == null
                || !(status.equalsIgnoreCase("OFFLINE") || status.equalsIgnoreCase("DRAINING") || status.equalsIgnoreCase("DOWN"));
    }

    /**
     * Checks if the server can accept an incoming request: it must be online and either have
     * room in its backlog or an idle core to start the request immediately.
     * Has no side effects, so routing algorithms may probe it freely.
     */
    public synchronized boolean canAccept(Request r) {
        if (!isOnline()) return false;
        if (backlogQueue.size() < queueLimit) return true;
        return backlogQueue.isEmpty() && S.Cpu.hasIdleCore();
    }

    /**
     * Performs work computation on a single unit of work.
     * Updates RAM consumption, checks for RAM overload, and returns processing duration.
     */
    public synchronized double doWork(Work w) {
        double duration = S.Cpu.calculateDuration(w.complexity);

        if (!S.Ram.allocate(w.ram)) {
            // Insufficient RAM -> Server overload
            status = "RAM Overload";
            w.fail();
            totalFailedRam++;
            return duration;
        }

        available_ram = S.Ram.getAvailableRam();
        status = "OK";
        w.complete();
        return duration;
    }

    /**
     * Finishes work and releases RAM back to the server pool.
     */
    public synchronized void finishWork(Work w) {
        if (w != null) {
            S.Ram.free(w.ram);
            available_ram = S.Ram.getAvailableRam();
        }
    }

    /**
     * Parallel multi-core batch scheduling algorithm.
     * Runs a batch of requests that all arrive at t = 0 through n_cores in FIFO order: each request
     * starts when a core frees up, holds its RAM only while executing, and is dropped (OOM) if its
     * RAM cannot be allocated when it starts. Returns the makespan (time the last request finishes).
     */
    public double schedule(List<Request> batch) {
        if (batch == null || batch.isEmpty()) return 0.0;

        record Running(double endTime, Request request) {}
        PriorityQueue<Running> running = new PriorityQueue<>(Comparator.comparingDouble(Running::endTime));
        double now = 0.0;
        double makespan = 0.0;

        for (Request r : batch) {
            totalReceived++;
            if (running.size() >= n_cores) {
                Running done = running.poll();
                now = done.endTime();
                finishBatchRequest(done.request(), done.endTime());
            }
            if (!S.Ram.allocate(r.unit.ram)) {
                status = "RAM Overload";
                totalFailedRam++;
                r.markDropped(RequestStatus.DROPPED_RAM_OVERLOAD, now);
                continue;
            }
            S.Cpu.acquireCore();
            double duration = S.Cpu.calculateDuration(r.unit.complexity);
            r.markStarted(now);
            totalCoreBusyTime += duration;
            running.add(new Running(now + duration, r));
            makespan = Math.max(makespan, now + duration);
        }
        while (!running.isEmpty()) {
            Running done = running.poll();
            finishBatchRequest(done.request(), done.endTime());
        }
        available_ram = S.Ram.getAvailableRam();
        return makespan;
    }

    private void finishBatchRequest(Request r, double endTime) {
        S.Cpu.releaseCore();
        S.Ram.free(r.unit.ram);
        r.markCompleted(endTime);
        totalCompleted++;
    }

    /**
     * Resets server state and telemetry between runs.
     */
    public synchronized void reset() {
        backlogQueue.clear();
        activeRequests.clear();
        requests.clear();
        S.reset();
        this.available_ram = S.Ram.ram;
        this.status = "OK";
        this.totalReceived = 0;
        this.totalCompleted = 0;
        this.totalFailedRam = 0;
        this.totalFailedQueue = 0;
        this.totalCoreBusyTime = 0.0;
        this.inFlightRequests = 0;
        this.peakQueueDepth = 0;
    }

    @Override
    public String toString() {
        return String.format("%s [ID=%d, Loc=%s, Cores=%d, RAM=%.0fMB, Backlog=%d, Status=%s]",
                name, sid, L, n_cores, S.Ram.ram, backlog(), status);
    }
}
