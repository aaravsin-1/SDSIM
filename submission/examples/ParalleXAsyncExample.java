package submission.examples;

import submission.*;
import java.util.*;

/**
 * Example 5: ParalleX / HPX Multi-Threaded Real-Time Concurrency
 *
 * Demonstrates:
 *  - Real multi-threaded execution inspired by the HPX / ParalleX execution model.
 *  - Asynchronous task graph (DAG): Ingest -> Async Route -> Network Delay -> Server Compute.
 *  - Future-based synchronization (CompletableFuture) and work-stealing worker pools.
 *  - Real wall-clock performance measurement.
 *
 * Run with: java -cp bin submission.examples.ParalleXAsyncExample
 */
public class ParalleXAsyncExample {
    public static void main(String[] args) {
        System.out.println("==========================================================================================");
        System.out.println(" EXAMPLE 5: PARALLEX / HPX MULTI-THREADED ASYNC TASK GRAPH CONCURRENCY");
        System.out.println("==========================================================================================");

        // 1. Build a local multi-datacenter cluster
        ArrayList<Server> cluster = ServerHelper.createStandardCluster();

        // 2. Instantiate the ParalleX/HPX asynchronous load balancer engine
        // Configured with a worker thread pool matching available machine processors
        int workerThreads = Runtime.getRuntime().availableProcessors();
        ParallelExLoadBalancer hpxEngine = new ParallelExLoadBalancer(cluster, new LeastConnectionsAlgorithm(), workerThreads);

        System.out.printf("Initialized ParalleX Asynchronous Pipeline with %d OS worker threads.%n%n", workerThreads);

        // 3. Generate a batch of concurrent client requests
        List<Request> batch = new ArrayList<>();
        Location[] clientLocations = { Location.MUMBAI, Location.DELHI, Location.BENGALURU, Location.HYDERABAD };

        for (int i = 1; i <= 30; i++) {
            Location loc = clientLocations[i % clientLocations.length];
            Work work = new Work(15.0, 60.0);
            batch.add(new Request("HpxClientTask-" + i, work, Time.zero(), loc));
        }

        System.out.println("Submitting 30 asynchronous requests to ParalleX DAG pipeline...");

        // 4. Execute batch concurrently across real OS worker threads
        hpxEngine.executeBatch(batch);

        // 5. Inspect individual request execution timestamps
        System.out.println("Individual Asynchronous Task Results (First 5 requests):");
        System.out.printf("  %-18s %-12s %-15s %-10s%n", "Request Name", "Origin", "Wall Time", "Status");
        System.out.println("  -------------------------------------------------------------");
        for (int i = 0; i < Math.min(5, batch.size()); i++) {
            Request r = batch.get(i);
            System.out.printf("  %-18s %-12s %10.4f s   %-10s%n",
                    r.query, r.clientLocation, r.getTotalLatency(), r.status.getDisplayName());
        }

        // 6. Shutdown background thread pools cleanly
        hpxEngine.shutdown();
        System.out.println("\nParalleX worker pools shut down cleanly.");
    }
}
