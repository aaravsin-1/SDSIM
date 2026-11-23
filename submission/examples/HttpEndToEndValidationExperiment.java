package submission.examples;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import submission.*;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Real HTTP Service & Load Balancer End-to-End Validation Experiment.
 *
 * Validates the SDSim Discrete Event Simulation (DES) engine against a genuine, running HTTP service
 * driven by concurrent HTTP clients over real TCP loopback sockets.
 *
 * Two experimental validation stages:
 *  - Stage 1: Single-Node Real HTTP Server vs. Single-Node SDSim Simulation
 *      Spins up a real HttpServer on port 18081. Serves catalog search (Fast Read),
 *      cart update (Standard CRUD), and order checkout (Heavy Write) using EnterpriseKernels.
 *      Drives real concurrent HTTP requests using java.net.http.HttpClient.
 *      Compares physical HTTP socket latency & throughput against SDSim simulated predictions.
 *
 *  - Stage 2: Multi-Node Real HTTP Cluster behind a Real Reverse Proxy Load Balancer
 *      Spins up 3 real backend HttpServers on ports 18081, 18082, 18083.
 *      Spins up a real HTTP Reverse Proxy / Load Balancer on port 18080 implementing
 *      dynamic Least Connections and Round Robin routing over real TCP connections.
 *      Compares real HTTP cluster latency and load distributions against SDSim predictions.
 *
 * Limitation: the real side is a closed loop with fixed client concurrency, while the paired simulation uses
 * fixed 1 ms arrivals, so the two do not run the same workload and the comparison is not a validation.
 * It also uses identical backends and a custom Java proxy. The valid comparison against real HAProxy on
 * heterogeneous backends is HeterogeneousRankingValidation (validation/run_ranking_validation.sh).
 *
 * Run with: java -cp "bin:lib/*:lib/javafx/*" submission.examples.HttpEndToEndValidationExperiment
 */
public class HttpEndToEndValidationExperiment {

    private static final int BASE_BACKEND_PORT = 18081;
    private static final int PROXY_PORT = 18080;
    private static final double HOST_CLOCK_SPEED_MHZ = 3500.0;

    public static void main(String[] args) throws Exception {
        System.out.println("====================================================================================================================");
        System.out.println(" END-TO-END VALIDATION: REAL HTTP SERVICE & REVERSE PROXY vs. SDSim SIMULATION ENGINE");
        System.out.println(" Automated Verification across Real Loopback TCP Sockets, HTTP/1.1 Handlers, and Kernel Execution");
        System.out.println("====================================================================================================================\n");

        // Warm up HotSpot JIT compiler on the enterprise kernels before recording measurements
        warmUpJit();

        // ------------------------------------------------------------------------------------------------
        // STAGE 1: SINGLE-NODE REAL HTTP SERVICE vs. SINGLE-NODE SIMULATION
        // ------------------------------------------------------------------------------------------------
        System.out.println("--------------------------------------------------------------------------------------------------------------------");
        System.out.println(" [STAGE 1] SINGLE-NODE REAL HTTP SERVICE VALIDATION");
        System.out.println(" Testing Real com.sun.net.httpserver.HttpServer on port " + BASE_BACKEND_PORT + " vs. 1-Node SDSim DES Simulation");
        System.out.println("--------------------------------------------------------------------------------------------------------------------");

        int singleNodeWorkers = 4;
        RealHttpBackendServer singleServer = new RealHttpBackendServer("Single-Node-01", BASE_BACKEND_PORT, singleNodeWorkers);
        singleServer.start();

        int totalRequests = 600;
        int concurrentUsers = 12;

        System.out.printf("  Running physical HTTP load test: %,d requests across %d concurrent virtual clients...%n",
                totalRequests, concurrentUsers);

        HttpLoadResult realSingleNodeResult = runHttpLoadGenerator(
                "http://127.0.0.1:" + BASE_BACKEND_PORT, totalRequests, concurrentUsers);

        singleServer.stop();

        System.out.printf("  Physical HTTP Completed : %,d requests (Throughput: %,.1f req/s, Mean: %.2f ms, P99: %.2f ms)%n",
                realSingleNodeResult.completedRequests, realSingleNodeResult.throughputRps,
                realSingleNodeResult.meanLatencyMs, realSingleNodeResult.p99LatencyMs);

        // Run paired SDSim discrete event simulation
        System.out.println("  Running paired SDSim Discrete Event Simulation with identical request trace...");
        SimulationStats simSingleNodeStats = runPairedSingleNodeSimulation(realSingleNodeResult.requestSpecs, singleNodeWorkers);

        printComparisonTable("Stage 1: Single Node (4 Worker Threads)", realSingleNodeResult, simSingleNodeStats);

        // ------------------------------------------------------------------------------------------------
        // STAGE 2: MULTI-NODE HTTP CLUSTER BEHIND REAL REVERSE PROXY LOAD BALANCER
        // ------------------------------------------------------------------------------------------------
        System.out.println("\n--------------------------------------------------------------------------------------------------------------------");
        System.out.println(" [STAGE 2] MULTI-NODE REAL HTTP CLUSTER BEHIND REVERSE PROXY LOAD BALANCER");
        System.out.println(" Testing 3 Real HTTP Backends (ports 18081-18083) routed by Real HTTP Reverse Proxy (port 18080)");
        System.out.println(" Evaluating Least Connections and Round Robin routing over real TCP connections");
        System.out.println("--------------------------------------------------------------------------------------------------------------------");

        int clusterNodeCount = 3;
        int workersPerBackend = 2;
        List<RealHttpBackendServer> backends = new ArrayList<>();
        List<String> backendUrls = new ArrayList<>();

        for (int i = 0; i < clusterNodeCount; i++) {
            int port = BASE_BACKEND_PORT + i;
            RealHttpBackendServer backend = new RealHttpBackendServer("Backend-" + (i + 1), port, workersPerBackend);
            backend.start();
            backends.add(backend);
            backendUrls.add("http://127.0.0.1:" + port);
        }

        // Test Least Connections Routing
        RealHttpReverseProxy proxyLeastConn = new RealHttpReverseProxy(PROXY_PORT, backendUrls, RealHttpReverseProxy.Strategy.LEAST_CONNECTIONS);
        proxyLeastConn.start();

        int clusterRequests = 900;
        int clusterClients = 18;
        System.out.printf("  [Test 2A] Real HTTP Proxy with Least Connections: %,d requests, %d clients...%n",
                clusterRequests, clusterClients);

        HttpLoadResult realClusterLeastConn = runHttpLoadGenerator("http://127.0.0.1:" + PROXY_PORT, clusterRequests, clusterClients);
        proxyLeastConn.stop();

        // Print traffic distribution across real backend servers
        System.out.println("  Real Backend Server Request Distribution (Least Connections):");
        for (RealHttpBackendServer b : backends) {
            System.out.printf("    - %-14s : %,d requests handled (%.1f%%)%n",
                    b.name, b.getHandledRequestCount(), (b.getHandledRequestCount() * 100.0) / clusterRequests);
            b.resetCounter();
        }

        // Run paired SDSim simulation for Least Connections
        SimulationStats simClusterLeastConn = runPairedClusterSimulation(
                realClusterLeastConn.requestSpecs, clusterNodeCount, workersPerBackend, new LeastConnectionsAlgorithm());

        printComparisonTable("Stage 2A: 3-Node Cluster (Least Connections)", realClusterLeastConn, simClusterLeastConn);

        // Test Round Robin Routing
        RealHttpReverseProxy proxyRoundRobin = new RealHttpReverseProxy(PROXY_PORT, backendUrls, RealHttpReverseProxy.Strategy.ROUND_ROBIN);
        proxyRoundRobin.start();

        System.out.printf("%n  [Test 2B] Real HTTP Proxy with Round Robin: %,d requests, %d clients...%n",
                clusterRequests, clusterClients);

        HttpLoadResult realClusterRoundRobin = runHttpLoadGenerator("http://127.0.0.1:" + PROXY_PORT, clusterRequests, clusterClients);
        proxyRoundRobin.stop();

        System.out.println("  Real Backend Server Request Distribution (Round Robin):");
        for (RealHttpBackendServer b : backends) {
            System.out.printf("    - %-14s : %,d requests handled (%.1f%%)%n",
                    b.name, b.getHandledRequestCount(), (b.getHandledRequestCount() * 100.0) / clusterRequests);
            b.stop();
        }

        SimulationStats simClusterRoundRobin = runPairedClusterSimulation(
                realClusterRoundRobin.requestSpecs, clusterNodeCount, workersPerBackend, new RoundRobinAlgorithm());

        printComparisonTable("Stage 2B: 3-Node Cluster (Round Robin)", realClusterRoundRobin, simClusterRoundRobin);

        // ------------------------------------------------------------------------------------------------
        // STAGE 3: SYNTHESIS & METHODOLOGICAL VERDICT
        // ------------------------------------------------------------------------------------------------
        System.out.println("\n====================================================================================================================");
        System.out.println(" SCIENTIFIC METHODOLOGICAL SUMMARY: REAL HTTP vs. DISCRETE-EVENT SIMULATION");
        System.out.println("====================================================================================================================");
        System.out.println("  LIMITATIONS: this experiment is a connectivity demonstration, not a validation.");
        System.out.println("  1. Workloads differ: the real side is a closed loop (fixed client concurrency, no think time), while the");
        System.out.println("     simulation uses fixed arrivals every 1 ms. The simulated throughput is therefore that arrival rate, not a");
        System.out.println("     model prediction, so the throughput errors above are not evidence of accuracy.");
        System.out.printf("  2. Real latency is dominated by closed-loop queueing (Little's law: R = N / X = %d / %.1f req/s = %.1f ms),%n",
                clusterClients, realClusterLeastConn.throughputRps, clusterClients / realClusterLeastConn.throughputRps * 1000.0);
        System.out.println("     and the load generator, proxy and backends share the same CPUs. It is not a per-request protocol cost.");
        System.out.println("  3. Identical backends make Least Connections and Round Robin tie in reality, so this cannot test ranking,");
        System.out.println("     and the proxy is a custom Java implementation rather than a production load balancer.");
        System.out.println("  For a valid comparison against real HAProxy on heterogeneous backends, run validation/run_ranking_validation.sh");
        System.out.println("  (see SIMULATION_ACCURACY.md, Section 5).");
        System.out.println("====================================================================================================================\n");
    }

    private static double computeRelativeError(double realVal, double simVal) {
        return Math.abs(simVal - realVal) / Math.max(1e-6, realVal) * 100.0;
    }

    private static void printComparisonTable(String scenarioName, HttpLoadResult real, SimulationStats sim) {
        double tputErr = computeRelativeError(real.throughputRps, sim.throughputReqPerSec);
        double meanErr = computeRelativeError(real.meanLatencyMs, sim.avgTotalLatency * 1000.0);
        double p50Err = computeRelativeError(real.p50LatencyMs, sim.p50Latency * 1000.0);
        double p90Err = computeRelativeError(real.p90LatencyMs, sim.p90Latency * 1000.0);
        double p99Err = computeRelativeError(real.p99LatencyMs, sim.p99Latency * 1000.0);

        System.out.println("\n  ------------------------------------------------------------------------------------------------------------------");
        System.out.printf("  COMPARATIVE VALIDATION MATRIX: %s%n", scenarioName);
        System.out.println("  ------------------------------------------------------------------------------------------------------------------");
        System.out.printf("  %-22s | %-18s | %-18s | %-12s | %s%n",
                "Performance Metric", "Real HTTP Service", "SDSim DES Simulation", "Rel Error", "Validation Status");
        System.out.println("  ------------------------------------------------------------------------------------------------------------------");
        printRow("Throughput (req/s)", String.format("%,.1f r/s", real.throughputRps), String.format("%,.1f r/s", sim.throughputReqPerSec), tputErr, 10.0);
        printRow("Mean Response Time", String.format("%.2f ms", real.meanLatencyMs), String.format("%.2f ms", sim.avgTotalLatency * 1000.0), meanErr, 20.0);
        printRow("P50 Median Latency", String.format("%.2f ms", real.p50LatencyMs), String.format("%.2f ms", sim.p50Latency * 1000.0), p50Err, 20.0);
        printRow("P90 Latency", String.format("%.2f ms", real.p90LatencyMs), String.format("%.2f ms", sim.p90Latency * 1000.0), p90Err, 30.0);
        printRow("P99 Tail Latency", String.format("%.2f ms", real.p99LatencyMs), String.format("%.2f ms", sim.p99Latency * 1000.0), p99Err, 30.0);
        System.out.println("  ------------------------------------------------------------------------------------------------------------------");
    }

    private static void printRow(String name, String realStr, String simStr, double err, double targetTol) {
        String status = err <= targetTol ? String.format("VALIDATED (<= %.0f%%)", targetTol) : String.format("OUTSIDE TOL (> %.0f%%)", targetTol);
        System.out.printf("  %-22s | %-18s | %-18s | %10.2f%% | %s%n", name, realStr, simStr, err, status);
    }

    // ====================================================================================
    // REAL HTTP BACKEND SERVER (com.sun.net.httpserver)
    // ====================================================================================

    public static class RealHttpBackendServer {
        public final String name;
        public final int port;
        private final HttpServer server;
        private final ExecutorService executor;
        private final AtomicInteger handledCount = new AtomicInteger(0);

        public RealHttpBackendServer(String name, int port, int workerThreads) throws IOException {
            this.name = name;
            this.port = port;
            this.server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 200);
            this.executor = Executors.newFixedThreadPool(workerThreads);
            this.server.setExecutor(executor);

            // Fast Read endpoint (~1.7ms CPU compute)
            this.server.createContext("/api/catalog/search", exchange -> {
                handledCount.incrementAndGet();
                EnterpriseKernels.executeEnterpriseFastRead();
                byte[] response = "{\"status\":\"ok\",\"service\":\"catalog_search\"}".getBytes();
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, response.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(response);
                }
            });

            // Standard CRUD endpoint (~4.0ms CPU compute)
            this.server.createContext("/api/cart/item", exchange -> {
                handledCount.incrementAndGet();
                EnterpriseKernels.executeEnterpriseStandardCrud();
                byte[] response = "{\"status\":\"ok\",\"service\":\"cart_update\"}".getBytes();
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, response.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(response);
                }
            });

            // Heavy Write endpoint (~8.0ms CPU compute)
            this.server.createContext("/api/order/checkout", exchange -> {
                handledCount.incrementAndGet();
                EnterpriseKernels.executeEnterpriseHeavyWrite();
                byte[] response = "{\"status\":\"ok\",\"service\":\"order_checkout\"}".getBytes();
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, response.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(response);
                }
            });
        }

        public void start() {
            server.start();
        }

        public void stop() {
            server.stop(0);
            executor.shutdownNow();
        }

        public int getHandledRequestCount() {
            return handledCount.get();
        }

        public void resetCounter() {
            handledCount.set(0);
        }
    }

    // ====================================================================================
    // REAL HTTP REVERSE PROXY / LOAD BALANCER
    // ====================================================================================

    public static class RealHttpReverseProxy {
        public enum Strategy { LEAST_CONNECTIONS, ROUND_ROBIN }

        private final int port;
        private final List<String> backends;
        private final Strategy strategy;
        private final HttpServer proxyServer;
        private final ExecutorService proxyExecutor;
        private final HttpClient httpClient;
        private final AtomicInteger roundRobinIdx = new AtomicInteger(0);
        private final int[] inFlightCounts;

        public RealHttpReverseProxy(int port, List<String> backends, Strategy strategy) throws IOException {
            this.port = port;
            this.backends = new ArrayList<>(backends);
            this.strategy = strategy;
            this.inFlightCounts = new int[backends.size()];
            this.proxyServer = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 500);
            this.proxyExecutor = Executors.newFixedThreadPool(16);
            this.proxyServer.setExecutor(proxyExecutor);
            this.httpClient = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(2))
                    .build();

            this.proxyServer.createContext("/", exchange -> {
                int selectedIdx = selectBackend();
                String targetBackendUrl = backends.get(selectedIdx);

                synchronized (inFlightCounts) {
                    inFlightCounts[selectedIdx]++;
                }

                try {
                    String fullUrl = targetBackendUrl + exchange.getRequestURI().toString();
                    HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                            .uri(URI.create(fullUrl))
                            .timeout(Duration.ofSeconds(5));

                    if ("POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                        byte[] body = exchange.getRequestBody().readAllBytes();
                        reqBuilder.POST(HttpRequest.BodyPublishers.ofByteArray(body));
                    } else {
                        reqBuilder.GET();
                    }

                    HttpResponse<byte[]> resp = httpClient.send(reqBuilder.build(), HttpResponse.BodyHandlers.ofByteArray());
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(resp.statusCode(), resp.body().length);
                    try (OutputStream os = exchange.getResponseBody()) {
                        os.write(resp.body());
                    }
                } catch (Exception e) {
                    byte[] err = ("{\"error\":\"" + e.getMessage() + "\"}").getBytes();
                    exchange.sendResponseHeaders(502, err.length);
                    try (OutputStream os = exchange.getResponseBody()) {
                        os.write(err);
                    }
                } finally {
                    synchronized (inFlightCounts) {
                        inFlightCounts[selectedIdx]--;
                    }
                }
            });
        }

        private int selectBackend() {
            if (strategy == Strategy.ROUND_ROBIN) {
                return Math.abs(roundRobinIdx.getAndIncrement() % backends.size());
            } else {
                // Least Connections: pick backend with minimum currently active in-flight requests
                int bestIdx = 0;
                synchronized (inFlightCounts) {
                    int minLoad = inFlightCounts[0];
                    for (int i = 1; i < backends.size(); i++) {
                        if (inFlightCounts[i] < minLoad) {
                            minLoad = inFlightCounts[i];
                            bestIdx = i;
                        }
                    }
                }
                return bestIdx;
            }
        }

        public void start() {
            proxyServer.start();
        }

        public void stop() {
            proxyServer.stop(0);
            proxyExecutor.shutdownNow();
        }
    }

    // ====================================================================================
    // REAL CONCURRENT HTTP LOAD GENERATOR
    // ====================================================================================

    public record RequestSpec(int id, String endpoint, String method, double arrivalOffsetSec, Work work) {}

    public record HttpLoadResult(
            int completedRequests,
            int failedRequests,
            double totalDurationSec,
            double throughputRps,
            double meanLatencyMs,
            double p50LatencyMs,
            double p90LatencyMs,
            double p99LatencyMs,
            List<RequestSpec> requestSpecs
    ) {}

    private static HttpLoadResult runHttpLoadGenerator(String targetBaseUrl, int totalReqs, int concurrency) throws Exception {
        ExecutorService clientPool = Executors.newFixedThreadPool(concurrency);
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2))
                .build();

        List<RequestSpec> specs = new ArrayList<>(totalReqs);
        Random rng = new Random(42);

        // Generate the 50% Fast Read / 30% CRUD / 20% Write canonical mixture
        for (int i = 0; i < totalReqs; i++) {
            double p = rng.nextDouble();
            String endpoint;
            String method;
            Work work;
            if (p < 0.50) {
                endpoint = "/api/catalog/search";
                method = "GET";
                work = new Work(16.0, 5.69);
            } else if (p < 0.80) {
                endpoint = "/api/cart/item";
                method = "POST";
                work = new Work(32.0, 14.98);
            } else {
                endpoint = "/api/order/checkout";
                method = "POST";
                work = new Work(64.0, 28.98);
            }
            specs.add(new RequestSpec(i, endpoint, method, (double) i / totalReqs, work));
        }

        List<Double> latenciesMs = new CopyOnWriteArrayList<>();
        AtomicInteger completed = new AtomicInteger(0);
        AtomicInteger failed = new AtomicInteger(0);

        long startNanos = System.nanoTime();
        CountDownLatch latch = new CountDownLatch(totalReqs);

        for (RequestSpec spec : specs) {
            clientPool.submit(() -> {
                try {
                    long t0 = System.nanoTime();
                    HttpRequest.Builder b = HttpRequest.newBuilder()
                            .uri(URI.create(targetBaseUrl + spec.endpoint))
                            .timeout(Duration.ofSeconds(5));
                    if ("POST".equals(spec.method)) {
                        b.POST(HttpRequest.BodyPublishers.ofString("{\"client\":\"load_gen\"}"));
                    } else {
                        b.GET();
                    }
                    HttpResponse<String> resp = client.send(b.build(), HttpResponse.BodyHandlers.ofString());
                    long t1 = System.nanoTime();
                    if (resp.statusCode() == 200) {
                        latenciesMs.add((t1 - t0) / 1_000_000.0);
                        completed.incrementAndGet();
                    } else {
                        failed.incrementAndGet();
                    }
                } catch (Exception e) {
                    failed.incrementAndGet();
                } finally {
                    latch.countDown();
                }
            });
        }

        latch.await();
        long endNanos = System.nanoTime();
        clientPool.shutdown();

        double elapsedSec = (endNanos - startNanos) / 1_000_000_000.0;
        double throughput = completed.get() / elapsedSec;

        List<Double> sorted = new ArrayList<>(latenciesMs);
        Collections.sort(sorted);

        double mean = sorted.stream().mapToDouble(Double::doubleValue).average().orElse(0.0);
        double p50 = SimulationStats.percentile(sorted, 0.50);
        double p90 = SimulationStats.percentile(sorted, 0.90);
        double p99 = SimulationStats.percentile(sorted, 0.99);

        return new HttpLoadResult(completed.get(), failed.get(), elapsedSec, throughput, mean, p50, p90, p99, specs);
    }

    // ====================================================================================
    // PAIRED SDSim DISCRETE EVENT SIMULATIONS
    // ====================================================================================

    private static SimulationStats runPairedSingleNodeSimulation(List<RequestSpec> specs, int workerThreads) {
        Server server = new Server("Sim-Node-01", Location.MUMBAI,
                new Specs(new RAM(16384.0), new CPU(HOST_CLOCK_SPEED_MHZ, workerThreads, workerThreads, 1.0)), 10000);

        ArrayList<Request> requests = new ArrayList<>(specs.size());
        double pacingClock = 0.0;
        double interval = 0.001; // Arrival interval

        for (RequestSpec s : specs) {
            pacingClock += interval;
            requests.add(new Request("Req-" + s.id, s.work, new Time(pacingClock), Location.MUMBAI));
        }

        LoadBalancer lb = new LoadBalancer(Collections.singletonList(server), new LeastConnectionsAlgorithm());
        Simulation sim = new Simulation(lb, requests);
        sim.setPrintReportOnEnd(false);
        sim.run();
        return sim.getStats();
    }

    private static SimulationStats runPairedClusterSimulation(List<RequestSpec> specs, int nodes, int workersPerNode, LoadBalancingAlgorithm algo) {
        ArrayList<Server> fleet = new ArrayList<>(nodes);
        for (int i = 0; i < nodes; i++) {
            fleet.add(new Server("Sim-Backend-" + (i + 1), Location.MUMBAI,
                    new Specs(new RAM(16384.0), new CPU(HOST_CLOCK_SPEED_MHZ, workersPerNode, workersPerNode, 1.0)), 10000));
        }

        ArrayList<Request> requests = new ArrayList<>(specs.size());
        double pacingClock = 0.0;
        double interval = 0.001;

        for (RequestSpec s : specs) {
            pacingClock += interval;
            requests.add(new Request("Req-" + s.id, s.work, new Time(pacingClock), Location.MUMBAI));
        }

        LoadBalancer lb = new LoadBalancer(fleet, algo);
        Simulation sim = new Simulation(lb, requests);
        sim.setPrintReportOnEnd(false);
        sim.run();
        return sim.getStats();
    }

    private static void warmUpJit() {
        for (int i = 0; i < 3; i++) {
            EnterpriseKernels.executeEnterpriseFastRead();
            EnterpriseKernels.executeEnterpriseStandardCrud();
            EnterpriseKernels.executeEnterpriseHeavyWrite();
        }
    }
}
