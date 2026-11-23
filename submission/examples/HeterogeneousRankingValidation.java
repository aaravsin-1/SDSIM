package submission.examples;

import com.sun.net.httpserver.HttpServer;
import org.apache.commons.math3.distribution.TDistribution;
import submission.*;

import java.io.*;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.locks.LockSupport;

/**
 * Ranking validation: does SDSim order load-balancing policies the same way a real proxy does?
 *
 * Real side: heterogeneous HTTP backends (different worker counts) running the real EnterpriseKernels behind
 * HAProxy (roundrobin / leastconn / random(2)), driven by an open-loop Poisson load generator.
 * Simulated side: the identical request trace through SDSim's RoundRobin, LeastConnections and a
 * power-of-two-choices algorithm on servers with the same worker counts.
 *
 * Driven by validation/run_ranking_validation.sh, which pins each process to its own cores. Modes:
 *   backends <workersCsv> <basePort>
 *   loadgen  <url> <rate> <requests> <seed> <outCsv>
 *   analyze  <resultsDir> <workersCsv> <warmupRequests>
 */
public class HeterogeneousRankingValidation {

    static final double REFERENCE_MHZ = 3500.0;
    static final double[] DEMAND_MC = {5.69, 14.98, 28.98}; // Fast Read, Standard CRUD, Heavy Write
    static final String[] POLICIES = {"roundrobin", "leastconn", "p2c"};

    public static void main(String[] args) throws Exception {
        switch (args.length > 0 ? args[0] : "") {
            case "backends" -> runBackends(parseWorkers(args[1]), Integer.parseInt(args[2]));
            case "loadgen" -> runLoadGenerator(args[1], Double.parseDouble(args[2]), Integer.parseInt(args[3]),
                    Long.parseLong(args[4]), Path.of(args[5]));
            case "analyze" -> analyze(Path.of(args[1]), parseWorkers(args[2]), Integer.parseInt(args[3]));
            default -> System.err.println("Usage: backends <w1,w2,..> <basePort> | loadgen <url> <rate> <n> <seed> <out.csv> | analyze <dir> <w1,w2,..> <warmup>");
        }
    }

    static int[] parseWorkers(String csv) {
        return Arrays.stream(csv.split(",")).mapToInt(Integer::parseInt).toArray();
    }

    // ------------------------------------------------------------------------------------------------
    // Shared workload: both sides replay exactly this trace
    // ------------------------------------------------------------------------------------------------

    record TraceEntry(int index, double arrivalSec, int type) {}

    static List<TraceEntry> generateTrace(long seed, double rate, int n) {
        Random rng = new Random(seed);
        List<TraceEntry> trace = new ArrayList<>(n);
        double t = 0.0;
        for (int i = 0; i < n; i++) {
            t += -Math.log(1.0 - rng.nextDouble()) / rate;
            double p = rng.nextDouble();
            trace.add(new TraceEntry(i, t, p < 0.50 ? 0 : p < 0.80 ? 1 : 2));
        }
        return trace;
    }

    // ------------------------------------------------------------------------------------------------
    // Real backends
    // ------------------------------------------------------------------------------------------------

    static void runBackends(int[] workers, int basePort) throws Exception {
        for (int b = 0; b < workers.length; b++) {
            String name = "b" + (b + 1);
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", basePort + b), 1024);
            server.setExecutor(Executors.newFixedThreadPool(workers[b]));
            server.createContext("/", exchange -> {
                String q = exchange.getRequestURI().getQuery();
                int type = q != null && q.startsWith("t=") ? Integer.parseInt(q.substring(2)) : 0;
                long s0 = System.nanoTime();
                switch (type) {
                    case 0 -> EnterpriseKernels.executeEnterpriseFastRead();
                    case 1 -> EnterpriseKernels.executeEnterpriseStandardCrud();
                    default -> EnterpriseKernels.executeEnterpriseHeavyWrite();
                }
                long serviceMicros = (System.nanoTime() - s0) / 1000;
                byte[] body = (name + "," + serviceMicros).getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, body.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(body);
                }
            });
            server.start();
        }
        // JIT warm-up on every worker thread count before declaring readiness
        ExecutorService warm = Executors.newFixedThreadPool(Arrays.stream(workers).sum());
        List<Future<?>> fs = new ArrayList<>();
        for (int i = 0; i < Arrays.stream(workers).sum(); i++) {
            fs.add(warm.submit(() -> {
                for (int k = 0; k < 60; k++) {
                    EnterpriseKernels.executeEnterpriseFastRead();
                    EnterpriseKernels.executeEnterpriseStandardCrud();
                    EnterpriseKernels.executeEnterpriseHeavyWrite();
                }
            }));
        }
        for (Future<?> f : fs) f.get();
        warm.shutdown();
        System.out.println("READY");
        System.out.flush();
        Thread.currentThread().join();
    }

    // ------------------------------------------------------------------------------------------------
    // Open-loop load generator (latency measured from the scheduled send time: no coordinated omission)
    // ------------------------------------------------------------------------------------------------

    static void runLoadGenerator(String url, double rate, int n, long seed, Path out) throws Exception {
        List<TraceEntry> trace = generateTrace(seed, rate, n);
        HttpClient client = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .executor(Executors.newFixedThreadPool(2))
                .build();

        String[] rows = new String[n];
        CountDownLatch done = new CountDownLatch(n);
        long maxLagNanos = 0;
        long t0 = System.nanoTime() + 200_000_000L; // start 200 ms from now

        for (TraceEntry e : trace) {
            long scheduled = t0 + (long) (e.arrivalSec() * 1e9);
            long wait = scheduled - System.nanoTime();
            if (wait > 0) LockSupport.parkNanos(wait);
            long sent = System.nanoTime();
            maxLagNanos = Math.max(maxLagNanos, sent - scheduled);
            double lagMs = (sent - scheduled) / 1e6;
            HttpRequest req = HttpRequest.newBuilder(URI.create(url + "/?t=" + e.type()))
                    .timeout(java.time.Duration.ofSeconds(60)).GET().build();
            client.sendAsync(req, HttpResponse.BodyHandlers.ofString()).whenComplete((resp, err) -> {
                long end = System.nanoTime();
                double latencyMs = (end - scheduled) / 1e6;
                String backend = "error", service = "0";
                if (err == null && resp.statusCode() == 200) {
                    String[] parts = resp.body().split(",");
                    backend = parts[0];
                    service = parts[1];
                }
                rows[e.index()] = e.index() + "," + e.type() + "," + String.format(Locale.ROOT, "%.4f", latencyMs) + "," + backend + "," + service
                        + "," + String.format(Locale.ROOT, "%.4f", lagMs);
                done.countDown();
            });
        }
        done.await(120, TimeUnit.SECONDS);
        try (PrintWriter pw = new PrintWriter(Files.newBufferedWriter(out))) {
            pw.println("index,type,latency_ms,backend,service_us,send_lag_ms");
            for (String r : rows) if (r != null) pw.println(r);
        }
        System.out.printf(Locale.ROOT, "loadgen: %d requests at %.0f req/s, max send lag %.2f ms%n", n, rate, maxLagNanos / 1e6);
        System.exit(0);
    }

    // ------------------------------------------------------------------------------------------------
    // Simulation side
    // ------------------------------------------------------------------------------------------------

    /** Power of two choices on least connections: the policy HAProxy implements as balance random(2). */
    static class PowerOfTwoLeastConnections implements LoadBalancingAlgorithm {
        private final Random rng;
        PowerOfTwoLeastConnections(long seed) { this.rng = new Random(seed); }
        public String getName() { return "P2C (least connections)"; }
        public Server selectServer(Request request, List<Server> servers, double currentTime) {
            int a = rng.nextInt(servers.size());
            int b = rng.nextInt(servers.size() - 1);
            if (b >= a) b++;
            Server sa = servers.get(a), sb = servers.get(b);
            return sa.currentLoad() <= sb.currentLoad() ? sa : sb;
        }
    }

    /**
     * Least connections with round-robin rotation among tied servers, as HAProxy's leastconn does.
     * Used only as a diagnostic variant; SDSim's own LeastConnectionsAlgorithm (first server wins ties) is what is scored.
     */
    static class LeastConnectionsRotatingTieBreak implements LoadBalancingAlgorithm {
        private int next = 0;
        public String getName() { return "Least Connections (rotating tie-break)"; }
        public Server selectServer(Request request, List<Server> servers, double currentTime) {
            int n = servers.size();
            Server best = null;
            for (int k = 0; k < n; k++) {
                Server s = servers.get((next + k) % n);
                if (best == null || s.currentLoad() < best.currentLoad()) best = s;
            }
            next = (servers.indexOf(best) + 1) % n;
            return best;
        }
    }

    record RunResult(double meanMs, double p50Ms, double p99Ms, double[] backendShare) {}

    static RunResult simulate(List<TraceEntry> trace, int[] workers, String policy, long seed, int warmup) {
        return simulate(trace, workers, policy, seed, warmup, DEMAND_MC);
    }

    static RunResult simulate(List<TraceEntry> trace, int[] workers, String policy, long seed, int warmup, double[] demandMc) {
        Server.resetIdCounter();
        List<Server> fleet = new ArrayList<>();
        for (int b = 0; b < workers.length; b++) {
            // One worker thread per dedicated physical core: no SMT siblings, unbounded queue
            fleet.add(new Server("b" + (b + 1), Location.MUMBAI,
                    new Specs(new RAM(1_000_000.0), new CPU(REFERENCE_MHZ, workers[b], workers[b], 1.0)), 1_000_000));
        }
        LoadBalancingAlgorithm algo = switch (policy) {
            case "roundrobin" -> new RoundRobinAlgorithm();
            case "leastconn" -> new LeastConnectionsAlgorithm();
            case "leastconn-rotating" -> new LeastConnectionsRotatingTieBreak();
            default -> new PowerOfTwoLeastConnections(seed * 7919);
        };
        LoadBalancer lb = new LoadBalancer(fleet, algo);
        lb.setNetworkLatencyScale(1e-9); // Loopback: network delay is negligible
        ArrayList<Request> requests = new ArrayList<>(trace.size());
        for (TraceEntry e : trace) {
            requests.add(new Request("r" + e.index(), new Work(16.0, demandMc[e.type()]), new Time(e.arrivalSec()), Location.MUMBAI));
        }
        Simulation sim = new Simulation(lb, requests);
        sim.setPrintReportOnEnd(false);
        sim.run();

        List<Double> lat = new ArrayList<>();
        double[] share = new double[workers.length];
        for (int i = warmup; i < requests.size(); i++) {
            Request r = requests.get(i);
            if (r.status != RequestStatus.COMPLETED) continue;
            lat.add(r.getTotalLatency() * 1000.0);
            share[r.assignedServerId - 1]++;
        }
        return summarize(lat, share);
    }

    static RunResult readReal(Path csv, int backends, int warmup) throws IOException {
        List<Double> lat = new ArrayList<>();
        double[] share = new double[backends];
        List<String> lines = Files.readAllLines(csv);
        for (String line : lines.subList(1, lines.size())) {
            String[] f = line.split(",");
            if (Integer.parseInt(f[0]) < warmup || f[3].equals("error")) continue;
            lat.add(Double.parseDouble(f[2]));
            share[Integer.parseInt(f[3].substring(1)) - 1]++;
        }
        return summarize(lat, share);
    }

    static double sendLagP99Ms(Path csv, int warmup) throws IOException {
        List<String> lines = Files.readAllLines(csv);
        List<Double> lags = new ArrayList<>();
        for (String line : lines.subList(1, lines.size())) {
            String[] f = line.split(",");
            if (Integer.parseInt(f[0]) >= warmup && f.length > 5) lags.add(Double.parseDouble(f[5]));
        }
        Collections.sort(lags);
        return SimulationStats.percentile(lags, 0.99);
    }

    /** Adds measured per-type service time (ms) sums and counts from one run into the accumulators. */
    static void accumulateServiceByType(Path csv, int warmup, double[] sumMs, int[] count) throws IOException {
        List<String> lines = Files.readAllLines(csv);
        for (String line : lines.subList(1, lines.size())) {
            String[] f = line.split(",");
            if (Integer.parseInt(f[0]) < warmup || f[3].equals("error")) continue;
            int type = Integer.parseInt(f[1]);
            sumMs[type] += Double.parseDouble(f[4]) / 1000.0;
            count[type]++;
        }
    }

    static double realMeanServiceMs(Path csv, int warmup) throws IOException {
        List<String> lines = Files.readAllLines(csv);
        double sum = 0;
        int n = 0;
        for (String line : lines.subList(1, lines.size())) {
            String[] f = line.split(",");
            if (Integer.parseInt(f[0]) < warmup || f[3].equals("error")) continue;
            sum += Double.parseDouble(f[4]) / 1000.0;
            n++;
        }
        return n > 0 ? sum / n : 0;
    }

    static RunResult summarize(List<Double> lat, double[] share) {
        Collections.sort(lat);
        double total = Arrays.stream(share).sum();
        for (int i = 0; i < share.length; i++) share[i] = total > 0 ? share[i] / total * 100.0 : 0;
        return new RunResult(lat.stream().mapToDouble(Double::doubleValue).average().orElse(0),
                SimulationStats.percentile(lat, 0.50), SimulationStats.percentile(lat, 0.99), share);
    }

    // ------------------------------------------------------------------------------------------------
    // Analysis
    // ------------------------------------------------------------------------------------------------

    record Ci(double mean, double half) {
        String fmt() { return String.format(Locale.ROOT, "%8.2f ± %6.2f", mean, half); }
        boolean excludesZero() { return mean - half > 0 || mean + half < 0; }
    }

    static Ci ci(double[] xs, double confidence) {
        int n = xs.length;
        double m = Arrays.stream(xs).average().orElse(0);
        if (n < 2) return new Ci(m, 0);
        double var = 0;
        for (double x : xs) var += (x - m) * (x - m);
        double sd = Math.sqrt(var / (n - 1));
        double t = new TDistribution(n - 1).inverseCumulativeProbability(1.0 - (1.0 - confidence) / 2.0);
        return new Ci(m, t * sd / Math.sqrt(n));
    }

    static void analyze(Path dir, int[] workers, int warmup) throws Exception {
        // Files: rate<R>_rep<K>_<policy>.csv and rate<R>_rep<K>.seed
        TreeMap<Integer, TreeSet<Integer>> repsByRate = new TreeMap<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "rate*_rep*_*.csv")) {
            for (Path p : ds) {
                String[] parts = p.getFileName().toString().replace(".csv", "").split("_");
                repsByRate.computeIfAbsent(Integer.parseInt(parts[0].substring(4)), k -> new TreeSet<>())
                        .add(Integer.parseInt(parts[1].substring(3)));
            }
        }

        System.out.println("====================================================================================================================");
        System.out.println(" RANKING VALIDATION: SDSim vs. REAL HAProxy ON HETEROGENEOUS BACKENDS");
        System.out.println("====================================================================================================================");
        System.out.printf(" Backends: %s worker threads (one pinned physical core each) | Proxy: HAProxy (roundrobin / leastconn / random(2))%n",
                Arrays.toString(workers));
        System.out.printf(" Workload: open-loop Poisson, 50/30/20 Read/CRUD/Write kernels | first %d requests of each run excluded%n", warmup);
        System.out.println(" Simulation: raw model (reference demand, not calibrated to these runs), identical trace per replication");
        System.out.println(" Intervals: Student-t 95% across replications; pairwise differences Bonferroni-adjusted (3 comparisons, 98.33%)\n");

        int totalChecks = 0, agreeingChecks = 0;
        for (var entry : repsByRate.entrySet()) {
            int rate = entry.getKey();
            List<Integer> reps = new ArrayList<>(entry.getValue());
            int n = reps.size();
            Map<String, double[]> realP99 = new LinkedHashMap<>(), simP99 = new LinkedHashMap<>();
            Map<String, double[]> realMean = new LinkedHashMap<>(), simMean = new LinkedHashMap<>();
            Map<String, double[][]> realShare = new LinkedHashMap<>(), simShare = new LinkedHashMap<>();
            double serviceSum = 0;
            int serviceN = 0;
            double worstSendLagP99 = 0;
            double[] simLcRotating = new double[n];
            double[] typeSumMs = new double[3];
            int[] typeCount = new int[3];
            for (String pol : POLICIES) {
                realP99.put(pol, new double[n]); simP99.put(pol, new double[n]);
                realMean.put(pol, new double[n]); simMean.put(pol, new double[n]);
                realShare.put(pol, new double[n][]); simShare.put(pol, new double[n][]);
            }
            int perRepOrderAgree = 0;
            for (int i = 0; i < n; i++) {
                int rep = reps.get(i);
                long seed = Long.parseLong(Files.readString(dir.resolve("rate" + rate + "_rep" + rep + ".seed")).trim());
                int requests = Files.readAllLines(dir.resolve("rate" + rate + "_rep" + rep + "_roundrobin.csv")).size() - 1;
                List<TraceEntry> trace = generateTrace(seed, rate, requests);
                double[] rRep = new double[POLICIES.length], sRep = new double[POLICIES.length];
                for (int k = 0; k < POLICIES.length; k++) {
                    String pol = POLICIES[k];
                    Path csv = dir.resolve("rate" + rate + "_rep" + rep + "_" + pol + ".csv");
                    RunResult real = readReal(csv, workers.length, warmup);
                    RunResult sim = simulate(trace, workers, pol, seed, warmup);
                    serviceSum += realMeanServiceMs(csv, warmup);
                    serviceN++;
                    worstSendLagP99 = Math.max(worstSendLagP99, sendLagP99Ms(csv, warmup));
                    accumulateServiceByType(csv, warmup, typeSumMs, typeCount);
                    if (pol.equals("leastconn")) {
                        simLcRotating[i] = simulate(trace, workers, "leastconn-rotating", seed, warmup).p99Ms();
                    }
                    realP99.get(pol)[i] = real.p99Ms(); simP99.get(pol)[i] = sim.p99Ms();
                    realMean.get(pol)[i] = real.meanMs(); simMean.get(pol)[i] = sim.meanMs();
                    realShare.get(pol)[i] = real.backendShare(); simShare.get(pol)[i] = sim.backendShare();
                    rRep[k] = real.p99Ms(); sRep[k] = sim.p99Ms();
                }
                if (Arrays.equals(order(rRep), order(sRep))) perRepOrderAgree++;
            }

            System.out.printf("--- Offered load %d req/s (%d replications) | measured mean kernel service time %.2f ms (model %.2f ms) ---%n",
                    rate, n, serviceSum / serviceN, (0.5 * DEMAND_MC[0] + 0.3 * DEMAND_MC[1] + 0.2 * DEMAND_MC[2]) / REFERENCE_MHZ * 1000.0);
            System.out.printf("  %-11s | %-19s %-19s %-8s | %-19s %-19s %-8s%n",
                    "Policy", "Real P99 (ms)", "Sim P99 (ms)", "P99 err", "Real mean (ms)", "Sim mean (ms)", "Mean err");
            for (String pol : POLICIES) {
                Ci rp = ci(realP99.get(pol), 0.95), sp = ci(simP99.get(pol), 0.95);
                Ci rm = ci(realMean.get(pol), 0.95), sm = ci(simMean.get(pol), 0.95);
                System.out.printf(Locale.ROOT, "  %-11s | %s %s %+7.1f%% | %s %s %+7.1f%%%n", pol,
                        rp.fmt(), sp.fmt(), (sp.mean() - rp.mean()) / rp.mean() * 100,
                        rm.fmt(), sm.fmt(), (sm.mean() - rm.mean()) / rm.mean() * 100);
            }

            // Diagnostic (in-sample): re-simulate with demand set to the mean service time measured per request type
            double[] calibratedMc = new double[3];
            for (int t = 0; t < 3; t++) calibratedMc[t] = typeSumMs[t] / Math.max(1, typeCount[t]) * REFERENCE_MHZ / 1000.0;
            Map<String, double[]> calP99 = new LinkedHashMap<>();
            for (String pol : POLICIES) calP99.put(pol, new double[n]);
            for (int i = 0; i < n; i++) {
                int rep = reps.get(i);
                long seed = Long.parseLong(Files.readString(dir.resolve("rate" + rate + "_rep" + rep + ".seed")).trim());
                int requests = Files.readAllLines(dir.resolve("rate" + rate + "_rep" + rep + "_roundrobin.csv")).size() - 1;
                List<TraceEntry> trace = generateTrace(seed, rate, requests);
                for (String pol : POLICIES) calP99.get(pol)[i] = simulate(trace, workers, pol, seed, warmup, calibratedMc).p99Ms();
            }
            System.out.printf(Locale.ROOT, "  Diagnostic, demand calibrated to measured per-type service (%.2f / %.2f / %.2f ms; in-sample, not scored):%n",
                    typeSumMs[0] / typeCount[0], typeSumMs[1] / typeCount[1], typeSumMs[2] / typeCount[2]);
            for (String pol : POLICIES) {
                Ci c = ci(calP99.get(pol), 0.95), r = ci(realP99.get(pol), 0.95);
                System.out.printf(Locale.ROOT, "    %-11s calibrated sim P99 %s ms (%+.1f%% vs real)%n", pol, c.fmt(), (c.mean() - r.mean()) / r.mean() * 100);
            }
            System.out.printf("    Calibrated ranking: %s%n", orderNames(POLICIES, mean(calP99)));
            Ci rot = ci(simLcRotating, 0.95);
            System.out.printf(Locale.ROOT, "  %-11s | %-19s %s %+7.1f%%   (diagnostic only: HAProxy-style rotating tie-break, not scored)%n",
                    "leastconn*", "", rot.fmt(), (rot.mean() - ci(realP99.get("leastconn"), 0.95).mean()) / ci(realP99.get("leastconn"), 0.95).mean() * 100);
            System.out.printf(Locale.ROOT, "  Load generator: worst per-run P99 send lag after warm-up = %.2f ms (included in measured latency)%n", worstSendLagP99);
            System.out.println("  Traffic share per backend (real vs sim, mean over replications):");
            for (String pol : POLICIES) {
                StringBuilder sb = new StringBuilder(String.format("    %-11s", pol));
                for (int b = 0; b < workers.length; b++) {
                    final int bb = b;
                    double r = Arrays.stream(realShare.get(pol)).mapToDouble(a -> a[bb]).average().orElse(0);
                    double s = Arrays.stream(simShare.get(pol)).mapToDouble(a -> a[bb]).average().orElse(0);
                    sb.append(String.format(Locale.ROOT, "  b%d(%dw): real %5.1f%% / sim %5.1f%%", b + 1, workers[b], r, s));
                }
                System.out.println(sb);
            }

            String realOrder = orderNames(POLICIES, mean(realP99));
            String simOrder = orderNames(POLICIES, mean(simP99));
            System.out.printf("  Ranking by mean P99 (best first): real = %s | sim = %s -> %s%n",
                    realOrder, simOrder, realOrder.equals(simOrder) ? "MATCH" : "MISMATCH");
            System.out.printf("  Per-replication ranking agreement: %d of %d replications%n", perRepOrderAgree, n);

            System.out.println("  Pairwise P99 differences (first minus second; 98.33% CI):");
            String[][] pairs = {{"roundrobin", "leastconn"}, {"roundrobin", "p2c"}, {"p2c", "leastconn"}};
            for (String[] pr : pairs) {
                Ci rd = ci(diff(realP99.get(pr[0]), realP99.get(pr[1])), 1 - 0.05 / 3);
                Ci sd = ci(diff(simP99.get(pr[0]), simP99.get(pr[1])), 1 - 0.05 / 3);
                boolean sameSign = Math.signum(rd.mean()) == Math.signum(sd.mean());
                String verdict;
                if (rd.excludesZero() && sd.excludesZero()) verdict = sameSign ? "AGREE (both significant, same direction)" : "DISAGREE (opposite directions)";
                else if (!rd.excludesZero() && !sd.excludesZero()) verdict = "AGREE (neither significant)";
                else verdict = rd.excludesZero() ? "DISAGREE (real significant, sim not)" : "DISAGREE (sim significant, real not)";
                totalChecks++;
                if (verdict.startsWith("AGREE")) agreeingChecks++;
                System.out.printf(Locale.ROOT, "    %-10s - %-10s real %s ms | sim %s ms | %s%n",
                        pr[0], pr[1], rd.fmt(), sd.fmt(), verdict);
            }
            System.out.println();
        }
        System.out.printf(" OVERALL: %d of %d pairwise comparisons agree between SDSim and real HAProxy%n", agreeingChecks, totalChecks);
    }

    static double[] diff(double[] a, double[] b) {
        double[] d = new double[a.length];
        for (int i = 0; i < a.length; i++) d[i] = a[i] - b[i];
        return d;
    }

    static double[] mean(Map<String, double[]> m) {
        return m.values().stream().mapToDouble(a -> Arrays.stream(a).average().orElse(0)).toArray();
    }

    static Integer[] order(double[] values) {
        Integer[] idx = {0, 1, 2};
        Arrays.sort(idx, Comparator.comparingDouble(i -> values[i]));
        return idx;
    }

    static String orderNames(String[] names, double[] values) {
        Integer[] idx = order(values);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < idx.length; i++) sb.append(i > 0 ? " < " : "").append(names[idx[i]]);
        return sb.toString();
    }
}
