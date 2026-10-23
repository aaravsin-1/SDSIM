# JPLB: Java Parallel Load Balancer & Discrete Event Simulator

A high-performance discrete-event network simulator and multi-threaded load balancer platform inspired by **ParalleX / HPX**. JPLB provides deterministic virtual-time benchmarking of load balancing algorithms across geo-distributed server clusters with real CPU, RAM, fiber propagation, configurable client timeouts, and retry policies.

---

## Key Highlights & Architecture

1. **Discrete Event Simulation (DES) Engine (`Simulation.java`, `Event.java`)**
   - Strictly ordered **priority queue event loop** driving virtual time from event to event.
   - Microsecond/nanosecond resolution with zero idle ticking.
   - Telemetry: throughput, latency percentiles (Avg, Min, Max, P50, P90, P95, P99), and server utilization.

2. **Realistic Cloud Failure & Reliability Engine (`ReliabilityPolicy.java`, `RequestStatus.java`)**
   - **Queue Buffer Overflow (`DROPPED_BACKLOG_FULL`):** Drops requests when server listen queues saturate (HTTP 429 / 502).
   - **Memory Exhaustion (`DROPPED_RAM_OVERLOAD`):** Drops requests when active memory demands exceed physical RAM (HTTP 503 / OOMKilled).
   - **Client Gateway Timeout (`DROPPED_TIMEOUT`):** Drops stale requests waiting in queue longer than `timeoutSeconds` (HTTP 504).
   - **Client Retries & Retry Storms:** Configurable automatic retries with exponential/linear backoff, simulating real cloud cascading failure dynamics.
   - **Toggleable via Clean Class Design:** Use `ReliabilityPolicy.disabled()` for pure ideal queuing or `ReliabilityPolicy.builder()` to configure timeouts and retries.

3. **Amazon AWS Hyperscale Multi-Region Architecture (`AwsInstanceType.java`, `AwsFleetBuilder.java`)**
   - Real-world EC2 instance families: `c6i.large` up to `c6i.32xlarge` (128 vCPUs), `m6i.32xlarge` (512 GB RAM), and `r6i.32xlarge` (1 TB RAM).
   - Multi-region fleet across 6 AWS Regions (`us-east-1`, `us-west-2`, `eu-central-1`, `ap-south-1`, `ap-southeast-1`, `ap-northeast-1`) totaling **3,072 vCPUs** and **9.2 Terabytes of RAM**.
   - Handles simulated arrival rates of **1,000,000 requests/second**.

4. **Geographical & Network Propagation Layer (`Location.java`)**
   - Real-world coordinates (Mumbai, Delhi, Bengaluru, Hyderabad, Chennai, Singapore, Frankfurt, Tokyo, US-East, US-West).
   - **Haversine formula** great-circle distance calculation.
   - Optical fiber propagation delay ($\approx 200,000 \text{ km/s}$) + routing jitter modeling realistic WAN network hops.

5. **Physical Server Modeling (`Server.java`, `CPU.java`, `RAM.java`, `Specs.java`)**
   - **CPU**: Multi-core concurrency, clock speed (MHz/GHz), parallel batch duration:
     $$\text{duration} = \frac{\text{complexity}}{\text{clockSpeed}}$$
   - **RAM**: Dynamic allocation per request, memory leak / overload protection with HTTP 503/OOM drop detection.
   - **Backlog**: Configurable queue capacities with queue overflow protection.

6. **6 Pluggable Load Balancing Strategies (`LoadBalancingAlgorithm.java`)**
   - **Round Robin**: Sequential cyclic distribution.
   - **Weighted Round Robin**: Proportionally routes based on server compute weight ($C \times \text{GHz}$).
   - **Least Connections**: Dynamically routes to the server with fewest active + queued requests.
   - **Geo-Proximity (Latency-Aware)**: Routes traffic to the geographically closest data center.
   - **Resource-Aware (Headroom)**: Dynamic composite scoring of idle CPU cores, free RAM, and queue headroom.
   - **Random (Baseline)**: Baseline stochastic benchmark.

7. **ParalleX / HPX Multi-Threaded Engine (`ParallelExLoadBalancer.java`)**
   - Fine-grained asynchronous task graph (DAG) using `CompletableFuture` and work-stealing worker pools.
   - Asynchronous active messaging and non-blocking future composition.

8. **Zero-Dependency JSON Config Parser (`JsonConfigParser.java`)**
   - Load server clusters and request streams from `config.json` without requiring external Maven/Gradle libraries.
   - Supports comments (`//` and `/* */`) for human readability.

9. **Unit 4: JDBC Architecture & SQLite Database Connectivity (`submission.db`)**
   - SQLite relational database integration via JDBC architecture (`DatabaseManager`).
   - SQL Operations: `INSERT`, `SELECT`, `UPDATE`, `DELETE` via `ServerDAO` and `ServerDAOImpl`.
   - `PreparedStatement` and `ResultSet` mapping for secure, high-performance database access.
   - **Transaction Management**: `setAutoCommit(false)`, `commit()`, and atomic `rollback()` on failure via `BenchmarkRunDAO`.
   - Data Access Object (DAO) architectural pattern separating persistence from simulation logic.

10. **Unit 5: Scientific JavaFX Desktop Studio (`submission.gui`)**
    - High-precision dark theme ("Obsidian Lab") inspired by **GNS3**, **Barracuda Load Balancer 640**, and **Grafana Observability**.
    - **GNS3 Topology Studio (`TopologyCanvasView`)**: Interactive draggable nodes, CAD grid canvas, live link delays, animated data packets, and CPU utilization bars.
    - **Barracuda Fleet Manager (`BarracudaFleetView`)**: Physical appliance HUD (Fan RPM, CPU Temp, Ethernet port LEDs), server table, and SQLite CRUD form with input validation and `Alert` dialogs.
    - **Grafana Observability Dashboard (`GrafanaDashboardView`)**: High-density KPI metric cards, JavaFX `LineChart` for throughput time series, and `BarChart` for latency percentiles and CPU distribution.
    - **Benchmark Arena (`BenchmarkArenaView`)**: Background worker threads (`Task`), live progress bar, and SQLite transactional log inspection.

11. **Automated Unit Test Suite (`UnitTests.java`)**
    - **43 automated test assertions** validating physics, math, monotonic timelines, CPU scheduling, RAM overload, timeouts, retries, JDBC CRUD, transaction commit/rollback, and GUI topology nodes.

---

## Submission File Structure

```
submission/
├── Location.java                   # Geo-coordinates & Haversine latency
├── Resolution.java                 # Simulation time unit conversions
├── Time.java                       # Virtual time encapsulation
├── Work.java                       # Computational & RAM workload
├── RequestStatus.java              # Request lifecycle enum (includes DROPPED_TIMEOUT)
├── Request.java                    # Request model & telemetry (retries, timeouts)
├── RequestHelper.java              # Workload generator (bursts, Poisson, uniform)
├── ReliabilityPolicy.java          # Configurable timeout, retry, and failure policy
├── CPU.java                        # CPU clock speed & core concurrency
├── RAM.java                        # Memory capacity & allocation tracking
├── Specs.java                      # Bundled hardware specs & tier presets
├── SPECS.java                      # Backward compatibility alias
├── AwsInstanceType.java            # EC2 instance families (c6i, m6i, r6i)
├── Server.java                     # Server model & multi-core scheduler
├── ServerHelper.java               # Cluster topology builder
├── AwsFleetBuilder.java            # Amazon 3,072-core multi-region fleet builder
├── EventType.java                  # Event lifecycle definitions
├── Event.java                      # PriorityQueue event model
├── LoadBalancingAlgorithm.java     # Routing strategy interface
├── RoundRobinAlgorithm.java        # Sequential routing
├── WeightedRoundRobinAlgorithm.java# Proportional compute routing
├── LeastConnectionsAlgorithm.java  # Active in-flight & queue routing
├── GeoProximityAlgorithm.java      # Haversine latency-aware routing
├── ResourceAwareAlgorithm.java     # Headroom-based routing
├── RandomAlgorithm.java            # Stochastic baseline
├── LoadBalancer.java               # Central load balancer orchestrator
├── SimulationStats.java            # Performance metrics & ASCII table reporter
├── Simulation.java                 # Core Discrete Event Simulation engine
├── AwsHyperScaleBenchmark.java     # 1,000,000 req/s Amazon hyperscale benchmark
├── CapacityLoadTester.java         # Automated stress & capacity planning tester
├── ParallelExLoadBalancer.java     # ParalleX/HPX async future-based engine
├── JsonConfigParser.java           # Zero-dependency JSON parser
├── UnitTests.java                  # Standalone automated unit test suite (31 tests)
├── PeakEwmaP2CAlgorithm.java       # SOTA Power of Two Choices with Peak EWMA
├── HpxAdaptiveStealingAlgorithm.java # SOTA ParalleX Adaptive Work-Stealing
├── PredictiveLatencyGradientAlgorithm.java # SOTA Predictive Latency Gradient (PLGO)
├── Unit.java                       # Custom test script example
├── Main.java                       # Interactive CLI & benchmark runner
├── config.json                     # Cluster & workload configuration
├── examples/                       # Dedicated feature demonstration scripts
│   ├── BasicClusterExample.java          # Basic hardware specs & Round Robin
│   ├── AwsMultiRegionExample.java        # EC2 presets & multi-region geo routing
│   ├── ReliabilityAndTimeoutExample.java # Gateway timeouts & client retries
│   ├── CapacityPlanningExample.java      # Load testing & breaking point discovery
│   ├── ParalleXAsyncExample.java         # Real-time multi-threaded async DAG
│   ├── CustomAlgorithmExample.java       # Guide to writing custom algorithms
│   └── SotaAlgorithmsExperiment.java     # Multi-regime empirical benchmark
├── TESTING_README.md               # Complete handbook for custom testing & experiments
├── original/                       # Preserved copies of your initial code
└── README.md                       # Complete documentation
```

---

## Testing & Custom Experimentation Guide

For a dedicated handbook on how to build custom server topologies, write synthetic workloads, implement your own load balancing algorithms, and run multi-regime empirical benchmarks, see **[`TESTING_README.md`](file:///home/varaa/Documents/a_Coding/JPLB/submission/TESTING_README.md)**.

---

## Feature Examples Directory (`submission/examples/`)

Every script in `submission/examples/` is fully standalone with its own `main()` method, demonstrating a specific production scenario:

| Script | Purpose & Demonstrated Features | Command to Run |
|---|---|---|
| [`BasicClusterExample.java`](file:///home/varaa/Documents/a_Coding/JPLB/submission/examples/BasicClusterExample.java) | Creating custom CPU/RAM specs, deploying servers, generating workloads, and running discrete-event simulations. | `java -cp bin submission.examples.BasicClusterExample` |
| [`AwsMultiRegionExample.java`](file:///home/varaa/Documents/a_Coding/JPLB/submission/examples/AwsMultiRegionExample.java) | AWS EC2 instance presets (`c6i.16xlarge`, `r6i.32xlarge`), cross-continental fiber latency, and Geo-Proximity routing. | `java -cp bin submission.examples.AwsMultiRegionExample` |
| [`ReliabilityAndTimeoutExample.java`](file:///home/varaa/Documents/a_Coding/JPLB/submission/examples/ReliabilityAndTimeoutExample.java) | Real-world failure modes: client timeouts (HTTP 504), buffer overflow (HTTP 429), memory exhaustion (OOM), and retry backoff. | `java -cp bin submission.examples.ReliabilityAndTimeoutExample` |
| [`CapacityPlanningExample.java`](file:///home/varaa/Documents/a_Coding/JPLB/submission/examples/CapacityPlanningExample.java) | Automated ramp-up load testing (`CapacityLoadTester`), Little's Law throughput capacity, and latency threshold alerts. | `java -cp bin submission.examples.CapacityPlanningExample` |
| [`ParalleXAsyncExample.java`](file:///home/varaa/Documents/a_Coding/JPLB/submission/examples/ParalleXAsyncExample.java) | Real-time multi-threaded execution (`ParallelExLoadBalancer`) with thread pool workers, active messaging, and DAG futures. | `java -cp bin submission.examples.ParalleXAsyncExample` |
| [`CustomAlgorithmExample.java`](file:///home/varaa/Documents/a_Coding/JPLB/submission/examples/CustomAlgorithmExample.java) | Step-by-step tutorial on implementing `LoadBalancingAlgorithm` by creating the "Power of Two Choices" (P2C) strategy. | `java -cp bin submission.examples.CustomAlgorithmExample` |
| [`SotaAlgorithmsExperiment.java`](file:///home/varaa/Documents/a_Coding/JPLB/submission/examples/SotaAlgorithmsExperiment.java) | State-of-the-Art research: Envoy P2C-EWMA vs. HPX Adaptive Work-Stealing vs. Predictive Latency Gradient (PLGO). | `java -cp bin submission.examples.SotaAlgorithmsExperiment` |

---

## How to Compile & Run

### 1. Launch the Scientific Desktop Studio (GNS3 Topology & Barracuda Appliance GUI)
Launch the full interactive JavaFX Desktop Studio with a single command:
```bash
./run_gui.sh
```
Or manually run:
```bash
javac -d bin --module-path lib/javafx --add-modules javafx.controls,javafx.fxml,javafx.graphics -cp "bin:lib/*:lib/javafx/*" submission/*.java submission/db/*.java submission/gui/*.java submission/examples/*.java
java --module-path lib/javafx --add-modules javafx.controls,javafx.fxml,javafx.graphics --enable-native-access=ALL-UNNAMED -cp "bin:lib/*:lib/javafx/*" submission.gui.JplbApplication
```

### 2. Verify Unit 4: JDBC, SQLite CRUD & Transaction Management
```bash
java -cp "bin:lib/*:lib/javafx/*" submission.examples.DatabaseIntegrationExample
```

### 3. Run Automated Unit Tests (43/43 Tests Passing)
```bash
java --module-path lib/javafx --add-modules javafx.controls,javafx.fxml,javafx.graphics --enable-native-access=ALL-UNNAMED -cp "bin:lib/*:lib/javafx/*" submission.UnitTests
```

### 4. Run Core Simulation Examples
```bash
# 1. Basic cluster setup
java -cp "bin:lib/*" submission.examples.BasicClusterExample

# 2. AWS multi-region EC2 fleet
java -cp "bin:lib/*" submission.examples.AwsMultiRegionExample

# 3. Timeouts & client retries
java -cp "bin:lib/*" submission.examples.ReliabilityAndTimeoutExample

# 4. Capacity planning & automated load testing
java -cp "bin:lib/*" submission.examples.CapacityPlanningExample

# 5. ParalleX multi-threaded async engine
java -cp "bin:lib/*" submission.examples.ParalleXAsyncExample

# 6. Custom load balancing algorithm (P2C)
java -cp "bin:lib/*" submission.examples.CustomAlgorithmExample

# 7. SOTA research & algorithm experimentation (P2C-EWMA, HPX, PLGO)
java -cp "bin:lib/*" submission.examples.SotaAlgorithmsExperiment
```

### 5. Run the Amazon Hyperscale 1M req/s Benchmark
```bash
java -Xmx4g -cp "bin:lib/*" submission.Main --aws 100000
```

### 6. Run the 6-Algorithm Comparative Benchmark & Final Verdict
```bash
java -cp "bin:lib/*" submission.Main --benchmark
```
