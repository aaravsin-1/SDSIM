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
     * Checks if the server can accept an incoming request into its backlog.
     */
    public synchronized boolean canAccept(Request r) {
        if (backlogQueue.size() >= queueLimit) {
            status = "QUEUE_FULL";
            return false;
        }
        return true;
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
     * Calculates total elapsed processing time when a batch of requests arrives at once,
     * scheduling across n_cores using continuous minimum-duration core replenishment.
     */
    public double schedule(List<Request> batch) {
        if (batch == null || batch.isEmpty()) return 0.0;
        int n_request = batch.size();
        double processing_time = 0.0;

        if (n_request > n_cores) {
            double[] durations = new double[n_request];
            for (int i = 0; i < n_request; i++) {
                durations[i] = doWork(batch.get(i).unit);
                batch.get(i).markStarted(0.0);
            }

            int k = n_cores;
            List<Double> cores_working = new ArrayList<>();
            for (int i = 0; i < n_cores; i++) {
                cores_working.add(durations[i]);
            }

            while (k < n_request) {
                // Find minimum duration among currently active cores
                int pos = 0;
                double min = cores_working.get(0);
                for (int i = 0; i < n_cores; i++) {
                    double curr_dur = cores_working.get(i);
                    if (curr_dur < min) {
                        min = curr_dur;
                        pos = i;
                    }
                }

                processing_time += min;

                // Decrement elapsed time from all running cores
                for (int i = 0; i < cores_working.size(); i++) {
                    cores_working.set(i, cores_working.get(i) - min);
                }

                // Core at 'pos' finished; assign next request
                finishWork(batch.get(k - n_cores).unit);
                cores_working.set(pos, durations[k]);
                k++;
            }

            // Finish remaining cores
            double maxRemaining = 0.0;
            for (double remaining : cores_working) {
                maxRemaining = Math.max(maxRemaining, remaining);
            }
            processing_time += maxRemaining;

            // Free remaining batch work
            for (int i = Math.max(0, n_request - n_cores); i < n_request; i++) {
                finishWork(batch.get(i).unit);
                batch.get(i).markCompleted(processing_time);
            }

            totalCompleted += n_request;
        } else {
            // Batch fits entirely inside available cores
            double max = 0.0;
            for (Request r : batch) {
                double duration = doWork(r.unit);
                r.markStarted(0.0);
                r.markCompleted(duration);
                finishWork(r.unit);
                if (duration > max) {
                    max = duration;
                }
                totalCompleted++;
            }
            processing_time = max;
        }

        totalReceived += n_request;
        totalCoreBusyTime += processing_time;
        return processing_time;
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
