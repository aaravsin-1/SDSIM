# SDSim Testing & Custom Experimentation Guide

A practical, step-by-step handbook for engineers, researchers, and students to build custom cluster topologies, generate synthetic workloads, implement new load balancing algorithms, and run rigorous multi-regime benchmarks.

---

## Table of Contents
1. [Quick Start (Clean Compilation & Execution)](#1-quick-start)
2. [Step-by-Step: Writing a Custom Test Script](#2-writing-a-custom-test-script)
3. [Configuring Server Clusters & Hardware](#3-configuring-server-clusters--hardware)
4. [Configuring Traffic & Request Streams](#4-configuring-traffic--request-streams)
5. [Designing a Custom Load Balancing Algorithm](#5-designing-a-custom-load-balancing-algorithm)
6. [Simulating Real Cloud Failures (Timeouts & Retries)](#6-simulating-real-cloud-failures)
7. [Running Multi-Regime Stress Benchmarks](#7-running-multi-regime-stress-benchmarks)
8. [Telemetry & Percentile Interpretation](#8-telemetry--percentile-interpretation)
9. [Troubleshooting & Common Gotchas](#9-troubleshooting--common-gotchas)

---

## 1. Quick Start

To keep your workspace 100% clean of `.class` files, always compile with `-d bin`.

### Launch the Scientific Desktop Studio (GNS3 Topology & SDSim Appliance GUI)
```bash
./run_gui.sh
```

### Compile Everything Cleanly
```bash
javac -d bin --module-path lib/javafx --add-modules javafx.controls,javafx.fxml,javafx.graphics -cp "bin:lib/*:lib/javafx/*" submission/*.java submission/db/*.java submission/gui/*.java submission/examples/*.java
```

### Run Existing Benchmark Suites
```bash
# 1. Launch interactive desktop GUI studio
./run_gui.sh

# 2. Verify Unit 4: JDBC architecture, SQLite CRUD, and transaction commit/rollback
java -cp "bin:lib/*:lib/javafx/*" submission.examples.DatabaseIntegrationExample

# 3. Run automated test suites (UnitTests also runs ExhaustiveSuiteTests; both use a temporary database)
java --module-path lib/javafx --add-modules javafx.controls,javafx.fxml,javafx.graphics --enable-native-access=ALL-UNNAMED -cp "bin:lib/*:lib/javafx/*" submission.UnitTests

# 4. Compare all 7 standard algorithms side-by-side
java -cp "bin:lib/*" submission.Main --benchmark 300

# 5. Run the 7-algorithm multi-regime SOTA experiment
java -cp "bin:lib/*" submission.examples.SotaAlgorithmsExperiment

# 6. Run automated capacity ramp-up load testing (find breaking points)
java -cp "bin:lib/*" submission.examples.CapacityPlanningExample
```

---

## 2. Writing a Custom Test Script

Here is a complete, copy-pasteable starter template for creating your own standalone test script:

```java
package submission.examples;

import submission.*;
import java.util.*;

public class MyCustomTest {
    public static void main(String[] args) {
        // 1. Reset counters for reproducible IDs
        Server.resetIdCounter();
        Request.resetIdCounter();

        // 2. Define your server cluster
        ArrayList<Server> cluster = new ArrayList<>();
        cluster.add(new Server("Core-Mumbai-01", Location.MUMBAI, Specs.standard(32768.0, 3500.0, 8), 500));
        cluster.add(new Server("Edge-Delhi-01", Location.DELHI, Specs.standard(8192.0, 2600.0, 2), 200));

        // 3. Define the workload (e.g. 100 requests arriving at 50 req/s)
        ArrayList<Request> requests = new ArrayList<>();
        Work taskWork = new Work(25.0, 80.0); // 25 MB RAM, 80 complexity units
        for (int i = 1; i <= 100; i++) {
            double arrivalTime = i / 50.0; // 50 requests per second
            requests.add(new Request("Req-" + i, taskWork, new Time(arrivalTime), Location.MUMBAI));
        }

        // 4. Select a load balancing algorithm
        LoadBalancingAlgorithm algo = new LeastConnectionsAlgorithm();
        LoadBalancer lb = new LoadBalancer(cluster, algo);

        // 5. Run the Discrete Event Simulation
        Simulation sim = new Simulation(lb, requests);
        sim.run();

        // 6. View the telemetry report
        SimulationStats stats = sim.getStats();
        System.out.printf("Throughput   : %.2f req/s%n", stats.throughputReqPerSec);
        System.out.printf("Avg Latency  : %.4f s%n", stats.avgTotalLatency);
        System.out.printf("P99 Latency  : %.4f s%n", stats.p99Latency);
        System.out.printf("Total Drops  : %d%n", (stats.totalDroppedRam + stats.totalDroppedQueue));
    }
}
```

Compile and run your script:
```bash
javac -d bin --module-path lib/javafx --add-modules javafx.controls,javafx.fxml,javafx.graphics -cp "bin:lib/*:lib/javafx/*" submission/*.java submission/db/*.java submission/gui/*.java submission/examples/*.java
java -cp "bin:lib/*" submission.examples.MyCustomTest
```

---

## 3. Configuring Server Clusters & Hardware

### A. Custom CPU & RAM Specs
```java
// Specs.standard(ramMb, clockSpeedMhz, cores)
Specs highComputeSpecs = Specs.standard(32768.0, 3500.0, 8); // 32GB RAM, 8 cores @ 3.5 GHz
Specs edgeSpecs        = Specs.standard(8192.0, 2600.0, 2);  // 8GB RAM, 2 cores @ 2.6 GHz
```

### B. Geographic Locations & Optical Fiber Transit Delay
Physical locations are defined in `Location.java` with real-world latitude and longitude coordinates:
* `Location.MUMBAI`, `Location.DELHI`, `Location.BENGALURU`, `Location.HYDERABAD`, `Location.CHENNAI`
* `Location.SINGAPORE`, `Location.TOKYO`, `Location.FRANKFURT`, `Location.IRELAND`
* `Location.US_EAST`, `Location.US_WEST`

Network transit latency between two locations is calculated using the **Haversine great-circle formula** at speed-of-light in silica fiber ($\approx 200,000 \text{ km/s}$) plus router hop jitter:
```java
double delay = Location.MUMBAI.propagationDelaySeconds(Location.DELHI); // ~11ms
```

### C. Socket Listen Backlog Limits
Every server has a finite listen queue buffer (`queueLimit`):
```java
// Server(name, location, specs, queueLimit)
Server bufferedNode = new Server("App-01", Location.MUMBAI, highComputeSpecs, 1000); // 1,000 request queue
Server zeroBufferNode = new Server("Micro-01", Location.DELHI, edgeSpecs, 0);       // Instant drop if busy
```

---

## 4. Configuring Traffic & Request Streams

### A. Workload Computational Units (`Work.java`)
```java
// Work(ramDemandMb, computationalComplexity)
Work lightWork = new Work(32.0, 30.0);    // Lightweight microservice
Work webWork = new Work(128.0, 100.0);   // Standard Web CRUD transaction
Work batchWork = new Work(1024.0, 500.0); // Heavy compute batch processing
Work aiWork = new Work(8192.0, 2500.0);  // Heavy AI / LLM inference workload
```
* **Execution duration formula:**
  $$\text{Duration} = \frac{\text{Work Complexity}}{\text{Server Clock Frequency (MHz)}}$$

### B. Client Node Workload Presets
In both the GNS3-style CAD studio and the programmatic API, client traffic generators support realistic workload profiles:
- **Lightweight Microservice**: 32 MB RAM / 30 cycles complexity
- **Standard Web Application**: 128 MB RAM / 100 cycles complexity
- **Heavy Compute Batch**: 1,024 MB RAM / 500 cycles complexity
- **Heavy AI / LLM Inference**: 8,192 MB RAM / 2,500 cycles complexity
- **Custom Workload**: Configurable RAM footprint and complexity cycles

### C. Hardware Overload & Packet Drop Mechanics
Packets drop physically and accurately when system capacity is exceeded:
1. **Out-of-Memory (OOM) Drop (HTTP 503)**:
   - Occurs when concurrent requests allocated on a server exceed physical RAM (`!srv.S.Ram.allocate(req.unit.ram)`).
   - In live continuous mode, triggered when $(queueDepth + 1) \times requestRamMb > serverRamGb \times 1024$.
2. **Backlog Queue Overflow Drop (HTTP 429)**:
   - Occurs when no core is idle and the socket backlog is full (`backlogQueue.size() >= queueLimit`).
3. **Gateway Timeout Drop (HTTP 504)**:
   - Occurs when the response has not reached the client within `ReliabilityPolicy.timeoutSeconds` (e.g. 3.0s) of the request being sent, wherever the request is (in transit, queued, executing, or response in flight).
4. **Live Continuous Drain & Animated Drop Rendering**:
   - Live continuous mode is a fluid estimate (not the discrete-event engine) with an SMT-aware drain rate: $\text{drainRate} = (\text{effectiveCores} \times \text{clockSpeedMhz}) / \text{complexity}$, where effectiveCores = physical cores x 1.30 for the default CPU model. Its latency percentiles are request-weighted estimates.
   - Overloaded servers show segmented load bars turning red (> 85%), backlog depth indicators, and red animated drop packets (`#dc3545`).

### D. Instantaneous Bursts
```java
// 200 requests arriving at exactly virtual time 1.0s from Delhi
ArrayList<Request> burst = RequestHelper.createBurst(heavyWork, 200, 1.0, Location.DELHI);
```

### E. Uniform Streams
```java
// 500 requests spaced 0.01s apart (100 req/s arrival rate)
ArrayList<Request> stream = RequestHelper.createUniformStream(lightWork, 500, 0.0, 0.01, Location.MUMBAI);
```

### F. Poisson Arrival Process
```java
// 1,000 requests following an exponential distribution with lambda=200 req/s
ArrayList<Request> poisson = RequestHelper.createPoissonStream(lightWork, 1000, 200.0, Location.BENGALURU, 42L);
```

---

## 5. Designing a Custom Load Balancing Algorithm

To create a brand new routing algorithm, implement `LoadBalancingAlgorithm`:

```java
package submission.examples;

import submission.*;
import java.util.List;

public class MyAlgorithm implements LoadBalancingAlgorithm {

    @Override
    public String getName() {
        return "My Custom Heuristic";
    }

    @Override
    public Server selectServer(Request request, List<Server> servers, double currentTime) {
        if (servers == null || servers.isEmpty()) return null;

        Server best = null;
        double lowestScore = Double.MAX_VALUE;

        for (Server s : servers) {
            // Check if server queue and RAM can accept the request
            if (!s.canAccept(request)) {
                continue;
            }

            // Example heuristic: (In-Flight Requests) + (Network Latency * 100)
            double netDelay = request.clientLocation.propagationDelaySeconds(s.L);
            double score = s.inFlightRequests + (netDelay * 100.0);

            if (score < lowestScore) {
                lowestScore = score;
                best = s;
            }
        }

        if (best != null) {
            best.inFlightRequests++; // Track in-flight dispatch
        }
        return best;
    }

    // Optional: Lifecycle feedback when a request finishes
    @Override
    public void onRequestCompleted(Request request, Server server, double completionTime, double totalLatency) {
        // Update moving averages, historical latency, or token buckets
    }

    // Optional: Lifecycle feedback when a request is dropped
    @Override
    public void onRequestDropped(Request request, Server server, double dropTime, RequestStatus status) {
        // Penalize degrading nodes
    }
}
```

---

## 6. Simulating Real Cloud Failures

Use `ReliabilityPolicy` to model timeouts, socket overflows, and client retry storms:

```java
// Configure client timeouts and retries
ReliabilityPolicy policy = ReliabilityPolicy.builder()
    .withTimeout(0.500)        // Abandon if no response within 500ms of sending (HTTP 504)
    .withRetries(3, 0.050)      // Retry up to 3 times with 50ms backoff
    .build();

Simulation sim = new Simulation(lb, requests, policy);
sim.run();
```

* **`DROPPED_BACKLOG_FULL`:** Server listen buffer is full (HTTP 429 / 502).
* **`DROPPED_RAM_OVERLOAD`:** Server physical memory is saturated (HTTP 503 / OOM).
* **`DROPPED_TIMEOUT`:** Client deadline expired before the response arrived (HTTP 504).

---

## 7. Running Multi-Regime Stress Benchmarks

To avoid confirmation bias, always test algorithms across **4 diverse operational regimes**:

| Regime | Concurrency | Condition | What to Look For |
|---|---|---|---|
| **Low Load** | 25 req/s | Empty queues | Does network distance dominate? Is algorithm overhead negligible? |
| **Steady State** | 150 req/s | Moderate queues | Standard operational baseline across healthy clusters. |
| **Burst Surge** | 1,000 req/s | Core saturation | Does P99 tail latency explode or remain stable? |
| **Severe Overload** | 2,500 req/s | Buffer squeeze | Which algorithm drops fewer requests? Who avoids cascading collapse? |

Run the built-in multi-regime suite to inspect these 4 regimes:
```bash
java -cp "bin:lib/*" submission.examples.SotaAlgorithmsExperiment
```

---

## 8. Telemetry & Percentile Interpretation

Every simulation produces detailed `SimulationStats`:

```text
==========================================================================================
 SIMULATION PERFORMANCE REPORT: Least Connections
==========================================================================================
  Total Simulated Time :     2.0672 s     Throughput       :      96.75 req/s
  Total Requests       :        200       Completed        :        200 (100.0%)
  RAM Overload Drops   :          0       Queue Full Drops :          0
------------------------------------------------------------------------------------------
 LATENCY BREAKDOWN (Seconds):
  Avg Total Latency    :     0.0521 s     Min / Max Latency:   0.0144 s / 0.0968 s
  Avg Network Latency  :     0.0055 s     P50 (Median)     :   0.0516 s
  Avg Queue Wait Time  :     0.0000 s     P90 Latency      :   0.0767 s
  Avg CPU Compute Time :     0.0466 s     P99 Latency      :   0.0930 s
==========================================================================================
```

### Key Metrics:
* **Throughput (req/s):** Completed requests divided by total simulation time.
* **Avg Total Latency:** Total time from client dispatch to response completion.
* **P50 (Median):** 50% of requests completed faster than this threshold.
* **P99 (Tail Latency):** The 99th percentile slowest request. This is the primary SLA metric in modern microservices.
* **Server Utilization (%):** Total CPU busy seconds divided by total available core seconds.

---

## 9. Troubleshooting & Common Gotchas

1. **Why is an algorithm dropping requests immediately?**
   * Check `server.queueLimit`. If `queueLimit` is set to 0 and all CPU cores are currently busy, incoming requests are dropped with `DROPPED_BACKLOG_FULL`.
2. **Why are in-flight counts not updating?**
   * When implementing `selectServer()`, always increment `chosenServer.inFlightRequests++` before returning the server.
3. **Why did P99 latency explode during a burst?**
   * If traffic exceeds $\sum (\text{cores} \times \text{processing rate})$, the server queues grow linearly according to Little's Law. High tail latency is the natural physical consequence of queue backlog.
4. **Where are the `.class` files?**
   * If you compiled with `javac -d bin ...`, all `.class` files are placed inside the `bin/` directory and ignored by git.
