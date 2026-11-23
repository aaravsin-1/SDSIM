package submission.examples;

import submission.*;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Example 12: Concurrent-User Capacity — Real Hardware vs. Simulation
 *
 * Runs the same closed-loop interactive workload two ways and compares them:
 *  1. REAL: N virtual users on this machine. Each user sends a request, waits for the response, thinks for Z,
 *     and repeats. Requests execute the real EnterpriseKernels (50% Read / 30% CRUD / 20% Write) on a fixed
 *     pool of W worker threads (the "server").
 *  2. SIMULATED: the same N users, think time, and mix on a W-core DES server, both with the model's
 *     reference service demand (raw) and with demand calibrated to the service time measured in step 1.
 *
 * For each population it reports throughput X, mean/P95/P99 response time R, a Little's-law check
 * X = N / (R + Z), and the largest population that still meets the response-time SLA.
 *
 * Run with: java -cp "bin:lib/*" submission.examples.ConcurrentUserCapacityExperiment [workers] [thinkMs] [slaP95Ms]
 */
public class ConcurrentUserCapacityExperiment {

    private static final double REFERENCE_MHZ = 3500.0;
    private static final double WARMUP_SEC = 2.0;
    private static final double MEASURE_SEC = 6.0;
    private static final int[] POPULATIONS = {25, 50, 100, 125, 150, 175, 200, 250, 300, 400};

    record Point(int users, double throughput, double meanMs, double p95Ms, double p99Ms, double meanServiceMs, int samples) {}

    public static void main(String[] args) throws Exception {
        int workers = args.length > 0 ? Integer.parseInt(args[0]) : Math.max(1, Runtime.getRuntime().availableProcessors() / 2);
        double thinkSec = (args.length > 1 ? Double.parseDouble(args[1]) : 100.0) / 1000.0;
        double slaP95Ms = args.length > 2 ? Double.parseDouble(args[2]) : 40.0;
        List<WorkloadTrace.TransactionMix> mix = WorkloadTrace.CANONICAL_MEASURED_MIX;
        double modelServiceMs = mix.stream().mapToDouble(t -> t.probability * t.complexityMegacycles).sum() / REFERENCE_MHZ * 1000.0;

        System.out.println("====================================================================================================================");
        System.out.println(" CONCURRENT-USER CAPACITY: REAL HARDWARE vs. SIMULATION (closed loop, interactive users)");
        System.out.println("====================================================================================================================");
        System.out.printf("  Host: %s %s, %d logical processors | Server: %d worker threads | Think time Z = %.0f ms | SLA: P95 <= %.0f ms%n",
                System.getProperty("os.name"), System.getProperty("os.arch"), Runtime.getRuntime().availableProcessors(),
                workers, thinkSec * 1000.0, slaP95Ms);
        System.out.printf("  Workload: 50%% Read / 30%% CRUD / 20%% Write kernels | Model mean service demand = %.3f ms%n", modelServiceMs);
        System.out.printf("  Each point: %.0f s warm-up, %.0f s measurement window%n%n", WARMUP_SEC, MEASURE_SEC);

        warmUpJit(workers);

        // 1. Real hardware sweep
        System.out.println("  [1/3] Measuring real closed-loop users on this machine...");
        List<Point> real = new ArrayList<>();
        for (int n : POPULATIONS) {
            Point p = runReal(n, thinkSec, workers, 1000L + n);
            real.add(p);
            System.out.printf("        N=%-4d X=%8.1f req/s  R=%7.2f ms  P95=%7.2f ms%n", n, p.throughput, p.meanMs, p.p95Ms);
        }

        // Calibrate demand to the service time actually measured under full load
        Point saturated = real.get(real.size() - 1);
        double calibration = saturated.meanServiceMs / modelServiceMs;
        List<WorkloadTrace.TransactionMix> calibratedMix = mix.stream()
                .map(t -> new WorkloadTrace.TransactionMix(t.name, t.probability, t.complexityMegacycles * calibration, t.ramMb))
                .toList();

        // 2. Simulation sweeps
        System.out.println("  [2/3] Simulating with the model's reference demand (raw)...");
        List<Point> simRaw = new ArrayList<>();
        for (int n : POPULATIONS) simRaw.add(runSimulated(n, thinkSec, workers, mix, 2000L + n));
        System.out.printf("  [3/3] Simulating with demand calibrated to measured service time (x%.3f)...%n%n", calibration);
        List<Point> simCal = new ArrayList<>();
        for (int n : POPULATIONS) simCal.add(runSimulated(n, thinkSec, workers, calibratedMix, 2000L + n));

        printComparison(real, simRaw, simCal, thinkSec);
        printLittlesLaw(real, simRaw, thinkSec);
        printCapacity(real, simRaw, simCal, thinkSec, workers, modelServiceMs, saturated.meanServiceMs, slaP95Ms);
    }

    // ------------------------------------------------------------------------------------------------
    // Real closed-loop measurement
    // ------------------------------------------------------------------------------------------------

    private static Point runReal(int users, double thinkSec, int workers, long seed) throws Exception {
        ExecutorService server = Executors.newFixedThreadPool(workers);
        ScheduledExecutorService clients = Executors.newScheduledThreadPool(2);
        AtomicBoolean running = new AtomicBoolean(true);
        long thinkNanos = (long) (thinkSec * 1e9);
        long t0 = System.nanoTime();
        long windowStart = t0 + (long) (WARMUP_SEC * 1e9);
        long windowEnd = windowStart + (long) (MEASURE_SEC * 1e9);

        List<Double> latenciesMs = new ArrayList<>();
        double[] serviceSumMs = {0.0};
        int[] completedInWindow = {0};
        Object lock = new Object();

        Random[] rngs = new Random[users];
        for (int u = 0; u < users; u++) rngs[u] = new Random(seed * 31 + u);

        // Recursive issue loop per user: send, wait for the response, think, repeat
        class User {
            final int id;
            User(int id) { this.id = id; }

            void issue() {
                if (!running.get()) return;
                long submitted = System.nanoTime();
                double p = rngs[id].nextDouble();
                server.execute(() -> {
                    long started = System.nanoTime();
                    if (p < 0.50) EnterpriseKernels.executeEnterpriseFastRead();
                    else if (p < 0.80) EnterpriseKernels.executeEnterpriseStandardCrud();
                    else EnterpriseKernels.executeEnterpriseHeavyWrite();
                    long done = System.nanoTime();
                    synchronized (lock) {
                        if (done >= windowStart && done <= windowEnd) {
                            completedInWindow[0]++;
                            serviceSumMs[0] += (done - started) / 1e6;
                            if (submitted >= windowStart) latenciesMs.add((done - submitted) / 1e6);
                        }
                    }
                    if (running.get()) {
                        try {
                            clients.schedule(this::issue, thinkNanos, TimeUnit.NANOSECONDS);
                        } catch (RejectedExecutionException ignored) {
                            // Shutting down
                        }
                    }
                });
            }
        }

        // Stagger the first requests over one think time so users are not synchronized
        for (int u = 0; u < users; u++) {
            User user = new User(u);
            clients.schedule(user::issue, (long) (thinkNanos * (u / (double) users)), TimeUnit.NANOSECONDS);
        }

        Thread.sleep((long) ((WARMUP_SEC + MEASURE_SEC) * 1000.0) + 50);
        running.set(false);
        clients.shutdownNow();
        server.shutdown();
        server.awaitTermination(30, TimeUnit.SECONDS);

        synchronized (lock) {
            Collections.sort(latenciesMs);
            return new Point(users, completedInWindow[0] / MEASURE_SEC, mean(latenciesMs),
                    SimulationStats.percentile(latenciesMs, 0.95), SimulationStats.percentile(latenciesMs, 0.99),
                    completedInWindow[0] > 0 ? serviceSumMs[0] / completedInWindow[0] : 0.0, latenciesMs.size());
        }
    }

    private static void warmUpJit(int workers) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(workers);
        List<Future<?>> fs = new ArrayList<>();
        for (int t = 0; t < workers; t++) {
            fs.add(pool.submit(() -> {
                for (int i = 0; i < 40; i++) {
                    EnterpriseKernels.executeEnterpriseFastRead();
                    EnterpriseKernels.executeEnterpriseStandardCrud();
                    EnterpriseKernels.executeEnterpriseHeavyWrite();
                }
            }));
        }
        for (Future<?> f : fs) f.get();
        pool.shutdown();
    }

    // ------------------------------------------------------------------------------------------------
    // Simulated closed-loop run (same window semantics as the real run)
    // ------------------------------------------------------------------------------------------------

    private static Point runSimulated(int users, double thinkSec, int workers, List<WorkloadTrace.TransactionMix> mix, long seed) {
        // Enough requests per user that every user is still active at the end of the measurement window
        int requestsPerUser = (int) Math.ceil((WARMUP_SEC + MEASURE_SEC) / thinkSec) + 20;
        List<WorkloadTrace.ClosedUserSession> sessions = WorkloadTrace.createClosedUserPopulation(
                users, thinkSec, false, requestsPerUser, mix, Map.of(Location.MUMBAI, 1.0), seed);

        // W dedicated cores (no SMT siblings), unlimited queue, no network: mirrors the in-process thread pool
        Server host = new Server("host", Location.MUMBAI,
                new Specs(new RAM(1_000_000.0), new CPU(REFERENCE_MHZ, workers, workers, 1.0)), 1_000_000);
        LoadBalancer lb = new LoadBalancer(List.of(host), new LeastConnectionsAlgorithm());
        lb.setNetworkLatencyScale(1e-9);
        Simulation sim = new Simulation(lb, new ArrayList<>());
        sim.setPrintReportOnEnd(false);
        sim.setClosedUserSessions(sessions);
        sim.run();

        double windowStart = WARMUP_SEC, windowEnd = WARMUP_SEC + MEASURE_SEC;
        List<Double> latenciesMs = new ArrayList<>();
        int completed = 0;
        double serviceSum = 0.0;
        for (Request r : sim.getRequestList()) {
            if (r.status != RequestStatus.COMPLETED) continue;
            if (r.completionTime >= windowStart && r.completionTime <= windowEnd) {
                completed++;
                serviceSum += r.getProcessingLatency() * 1000.0;
                if (r.arrivalTime >= windowStart) latenciesMs.add(r.getTotalLatency() * 1000.0);
            }
        }
        Collections.sort(latenciesMs);
        return new Point(users, completed / MEASURE_SEC, mean(latenciesMs),
                SimulationStats.percentile(latenciesMs, 0.95), SimulationStats.percentile(latenciesMs, 0.99),
                completed > 0 ? serviceSum / completed : 0.0, latenciesMs.size());
    }

    // ------------------------------------------------------------------------------------------------
    // Reporting
    // ------------------------------------------------------------------------------------------------

    private static void printComparison(List<Point> real, List<Point> raw, List<Point> cal, double thinkSec) {
        System.out.println("  REAL vs. SIMULATED (errors are simulated relative to real)");
        System.out.println("  ------------------------------------------------------------------------------------------------------------------");
        System.out.printf("  %-5s | %-27s | %-35s | %-35s%n", "", "REAL (this machine)", "SIM RAW (reference demand)", "SIM CALIBRATED (measured demand)");
        System.out.printf("  %-5s | %8s %8s %8s | %8s %8s %8s %7s | %8s %8s %8s %7s%n",
                "Users", "X r/s", "R ms", "P95 ms", "X err", "R err", "P95 err", "", "X err", "R err", "P95 err", "");
        System.out.println("  ------------------------------------------------------------------------------------------------------------------");
        for (int i = 0; i < real.size(); i++) {
            Point r = real.get(i), s = raw.get(i), c = cal.get(i);
            System.out.printf("  %-5d | %8.1f %8.2f %8.2f | %7.1f%% %7.1f%% %7.1f%% %7s | %7.1f%% %7.1f%% %7.1f%% %7s%n",
                    r.users, r.throughput, r.meanMs, r.p95Ms,
                    err(s.throughput, r.throughput), err(s.meanMs, r.meanMs), err(s.p95Ms, r.p95Ms), within(s, r),
                    err(c.throughput, r.throughput), err(c.meanMs, r.meanMs), err(c.p95Ms, r.p95Ms), within(c, r));
        }
        System.out.println("  ------------------------------------------------------------------------------------------------------------------");
        System.out.println("  Tolerance tag: PASS when |X err| <= 10%, |R err| <= 20% and |P95 err| <= 30% (see SIMULATION_ACCURACY.md).");
        System.out.println("  The calibrated columns are in-sample fit: the demand factor was fitted on the highest population of this sweep.\n");
    }

    private static void printLittlesLaw(List<Point> real, List<Point> raw, double thinkSec) {
        System.out.println("  LITTLE'S LAW CHECK: X = N / (R + Z)");
        System.out.println("  ------------------------------------------------------------------------------");
        System.out.printf("  %-5s | %10s %10s %7s | %10s %10s %7s%n", "Users", "Real X", "N/(R+Z)", "err", "Sim X", "N/(R+Z)", "err");
        for (int i = 0; i < real.size(); i++) {
            Point r = real.get(i), s = raw.get(i);
            double pr = r.users / (r.meanMs / 1000.0 + thinkSec);
            double ps = s.users / (s.meanMs / 1000.0 + thinkSec);
            System.out.printf("  %-5d | %10.1f %10.1f %6.1f%% | %10.1f %10.1f %6.1f%%%n",
                    r.users, r.throughput, pr, err(pr, r.throughput), s.throughput, ps, err(ps, s.throughput));
        }
        System.out.println("  ------------------------------------------------------------------------------\n");
    }

    private static void printCapacity(List<Point> real, List<Point> raw, List<Point> cal, double thinkSec, int workers,
                                      double modelServiceMs, double measuredServiceMs, double slaP95Ms) {
        System.out.printf("  MAXIMUM CONCURRENT USERS MEETING P95 <= %.0f ms%n", slaP95Ms);
        System.out.println("  ------------------------------------------------------------------------------");
        System.out.printf("  Real (this machine)   : %s%n", maxUsers(real, slaP95Ms));
        System.out.printf("  Simulated (raw)       : %s%n", maxUsers(raw, slaP95Ms));
        System.out.printf("  Simulated (calibrated): %s [in-sample]%n", maxUsers(cal, slaP95Ms));
        // Asymptotic bound: saturation population N* = (D + Z) / D_max, with D_max = D / workers
        double nStarModel = (modelServiceMs / 1000.0 + thinkSec) * workers / (modelServiceMs / 1000.0);
        double nStarMeasured = (measuredServiceMs / 1000.0 + thinkSec) * workers / (measuredServiceMs / 1000.0);
        System.out.printf("  Analytic saturation point N* = (D + Z) * W / D : %.0f users (model D = %.2f ms), %.0f users (measured D = %.2f ms)%n",
                nStarModel, modelServiceMs, nStarMeasured, measuredServiceMs);
        System.out.printf("  Peak throughput: real %.1f req/s, simulated raw %.1f req/s, calibrated %.1f req/s%n",
                peak(real), peak(raw), peak(cal));
        System.out.println("  ------------------------------------------------------------------------------");
    }

    private static String maxUsers(List<Point> pts, double slaP95Ms) {
        int best = -1, firstFail = -1;
        for (Point p : pts) {
            if (p.p95Ms <= slaP95Ms) best = p.users;
            else if (firstFail < 0) firstFail = p.users;
        }
        if (best < 0) return "none of the tested populations met the SLA";
        return firstFail < 0 ? best + "+ users (all tested populations met the SLA)"
                : String.format("%d users (first breach at %d users)", best, firstFail);
    }

    private static double peak(List<Point> pts) {
        return pts.stream().mapToDouble(Point::throughput).max().orElse(0.0);
    }

    /** Tolerances declared in SIMULATION_ACCURACY.md: throughput 10%, mean response 20%, P95 30%. */
    private static String within(Point sim, Point real) {
        boolean x = Math.abs(err(sim.throughput, real.throughput)) <= 10.0;
        boolean r = Math.abs(err(sim.meanMs, real.meanMs)) <= 20.0;
        boolean t = Math.abs(err(sim.p95Ms, real.p95Ms)) <= 30.0;
        return (x && r && t) ? "PASS" : "FAIL";
    }

    private static double err(double sim, double real) {
        return real == 0 ? 0.0 : (sim - real) / real * 100.0;
    }

    private static double mean(List<Double> xs) {
        return xs.stream().mapToDouble(Double::doubleValue).average().orElse(0.0);
    }
}
