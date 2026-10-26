package submission;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Multi-threaded Load Balancer implementing the ParalleX / HPX execution philosophy.
 * Inspired by HPX (High Performance ParalleX), this engine replaces rigid synchronous
 * dispatching with an asynchronous, future-based task graph (DAG).
 *
 * Pipeline stages:
 *  1. Ingestion: incoming request is wrapped in an asynchronous future.
 *  2. Asynchronous Routing: Load balancing algorithm selects target server asynchronously.
 *  3. Simulated Active Messaging: Network propagation delay is modeled via scheduled non-blocking futures.
 *  4. Work Execution: CPU compute tasks run concurrently across worker threads with simulated core limits.
 *  5. Asynchronous Aggregation: Results are collected via non-blocking future composition (HPX dataflow).
 */
public class ParallelExLoadBalancer {
    private final List<Server> servers;
    private final LoadBalancingAlgorithm algorithm;
    private final ExecutorService workerPool;
    private final ScheduledExecutorService networkDelayScheduler;

    private final AtomicInteger totalDispatched = new AtomicInteger(0);
    private final AtomicInteger totalCompleted = new AtomicInteger(0);
    private final AtomicInteger totalFailed = new AtomicInteger(0);

    // One permit per simulated core: a request may only execute while it holds a core
    private final Map<Server, Semaphore> coreSlots = new IdentityHashMap<>();
    // Serializes "select + reserve" so concurrent routers see each other's in-flight reservations
    private final Object routingLock = new Object();

    public ParallelExLoadBalancer(List<Server> servers, LoadBalancingAlgorithm algorithm, int threadPoolSize) {
        this.servers = new ArrayList<>(servers);
        this.algorithm = algorithm != null ? algorithm : new LeastConnectionsAlgorithm();
        this.workerPool = Executors.newFixedThreadPool(Math.max(2, threadPoolSize));
        this.networkDelayScheduler = Executors.newScheduledThreadPool(2);
        for (Server s : this.servers) {
            coreSlots.put(s, new Semaphore(Math.max(1, s.n_cores), true));
        }
    }

    public ParallelExLoadBalancer(List<Server> servers) {
        this(servers, new LeastConnectionsAlgorithm(), Runtime.getRuntime().availableProcessors());
    }

    /**
     * Dispatches an individual request asynchronously according to the ParalleX task model.
     * Returns a CompletableFuture representing the eventual completion of the request.
     */
    public CompletableFuture<Request> dispatchAsync(Request request) {
        long startTimeNanos = System.nanoTime();
        request.arrivalTime = 0.0;

        // Stage 1: Async Routing
        return CompletableFuture.supplyAsync(() -> {
            totalDispatched.incrementAndGet();
            Server target;
            synchronized (routingLock) {
                target = algorithm.selectServer(request, servers, 0.0);
                if (target == null || !target.canAccept(request)) {
                    request.markDropped(RequestStatus.DROPPED_BACKLOG_FULL, 0.0);
                    totalFailed.incrementAndGet();
                    throw new CompletionException(new RuntimeException("Server rejected request: " + request.rid));
                }
                // Reserve the slot before releasing the lock so the next routing decision sees it
                synchronized (target) {
                    target.inFlightRequests++;
                }
            }
            return target;
        }, workerPool).thenComposeAsync(targetServer -> {
            // Stage 2: Async Network Transit (Active Messaging)
            CompletableFuture<Server> transitFuture = new CompletableFuture<>();
            Location clientLoc = request.clientLocation != null ? request.clientLocation : Location.MUMBAI;
            double networkDelaySec = clientLoc.propagationDelaySeconds(targetServer.L);
            long delayMillis = Math.max(1, (long) (networkDelaySec * 1000.0));

            networkDelayScheduler.schedule(() -> {
                request.markDispatched(targetServer.sid, networkDelaySec);
                transitFuture.complete(targetServer);
            }, delayMillis, TimeUnit.MILLISECONDS);

            return transitFuture;
        }, workerPool).thenApplyAsync(targetServer -> {
            // Stage 3: Async Server Compute Execution (bounded by the server's core count)
            Semaphore cores = coreSlots.get(targetServer);
            try {
                cores.acquire();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                releaseReservation(targetServer);
                request.markDropped(RequestStatus.FAILED, (System.nanoTime() - startTimeNanos) / 1e9);
                totalFailed.incrementAndGet();
                return request;
            }
            try {
                request.markStarted((System.nanoTime() - startTimeNanos) / 1e9);
                double durationSec;
                synchronized (targetServer) {
                    targetServer.S.Cpu.acquireCore();
                    durationSec = targetServer.doWork(request.unit);
                }
                if (request.unit.isFailed()) {
                    // RAM could not be allocated: nothing to free, request is an OOM drop
                    synchronized (targetServer) {
                        targetServer.S.Cpu.releaseCore();
                    }
                    request.markDropped(RequestStatus.DROPPED_RAM_OVERLOAD, (System.nanoTime() - startTimeNanos) / 1e9);
                    totalFailed.incrementAndGet();
                    return request;
                }

                // Simulate short compute duration in real milliseconds (scaled for demo)
                long computeMillis = Math.max(1, (long) (durationSec * 100.0));
                try {
                    Thread.sleep(computeMillis);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    synchronized (targetServer) {
                        targetServer.finishWork(request.unit);
                        targetServer.S.Cpu.releaseCore();
                    }
                }

                double elapsedSec = (System.nanoTime() - startTimeNanos) / 1e9;
                request.markCompleted(elapsedSec);
                synchronized (targetServer) {
                    targetServer.totalCompleted++;
                }
                totalCompleted.incrementAndGet();
                return request;
            } finally {
                cores.release();
                releaseReservation(targetServer);
            }
        }, workerPool);
    }

    private void releaseReservation(Server server) {
        synchronized (server) {
            server.inFlightRequests = Math.max(0, server.inFlightRequests - 1);
        }
    }

    /**
     * Executes a batch of requests concurrently using HPX-style future synchronization.
     */
    public List<Request> executeBatch(List<Request> batch) {
        totalDispatched.set(0);
        totalCompleted.set(0);
        totalFailed.set(0);
        long wallStart = System.currentTimeMillis();
        List<CompletableFuture<Request>> futures = new ArrayList<>(batch.size());

        for (Request r : batch) {
            futures.add(dispatchAsync(r).exceptionally(ex -> r));
        }

        // Wait for all futures in the DAG to resolve
        CompletableFuture.allOf(futures.toArray(CompletableFuture<?>[]::new)).join();

        long wallDurationMs = System.currentTimeMillis() - wallStart;
        double throughput = (batch.size() * 1000.0) / Math.max(1, wallDurationMs);

        System.out.println("==========================================================================================");
        System.out.println(" PARALLEX / HPX MULTI-THREADED ASYNC CONCURRENCY RESULTS");
        System.out.println("==========================================================================================");
        System.out.printf("  Total Requests Ingested : %10d%n", batch.size());
        System.out.printf("  Completed Successfully  : %10d%n", totalCompleted.get());
        System.out.printf("  Failed / Rejected       : %10d%n", totalFailed.get());
        System.out.printf("  Wall-Clock Execution    : %10d ms%n", wallDurationMs);
        System.out.printf("  Concurrent Throughput   : %10.2f req/s%n", throughput);
        System.out.println("==========================================================================================\n");

        return batch;
    }

    public void shutdown() {
        workerPool.shutdown();
        networkDelayScheduler.shutdown();
    }
}
