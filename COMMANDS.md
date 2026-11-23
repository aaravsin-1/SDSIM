# SDSim Command Reference Manual & Execution Handbook

Complete reference handbook containing all commands to compile, test, benchmark, and run any file, script, or graphical interface in the **Server Dynamics Simulator (SDSim)** project.

---

## 1. Quick-Start Cheatsheet

| Action | Command |
|---|---|
| **Launch Desktop GUI** | `./run_gui.sh` |
| **Compile Entire Project** | `javac -d bin --module-path lib/javafx --add-modules javafx.controls,javafx.fxml,javafx.graphics -cp "bin:lib/*:lib/javafx/*:lib/jmh/*" $(find submission -name "*.java") && cp submission/gui/scientific_theme.css bin/submission/gui/` |
| **Run Exhaustive Test Suite (695 assertions)** | `java -cp "bin:lib/*:lib/javafx/*" submission.ExhaustiveSuiteTests` |
| **Run Unit Tests (43 tests + exhaustive suite)** | `java -cp "bin:lib/*:lib/javafx/*" submission.UnitTests` |
| **Run Model Invariant & Regression Tests** | `java -cp "bin:lib/*:lib/javafx/*" submission.ModelInvariantTests` |
| **Run Interactive CLI Menu** | `java -cp "bin:lib/*:lib/javafx/*" submission.Main` |
| **Run SOTA Algorithm Experiment** | `java --enable-native-access=ALL-UNNAMED -cp "bin:lib/*:lib/javafx/*" submission.examples.SotaAlgorithmsExperiment` |
| **Run Enterprise Capacity Planner** | `java -cp "bin:lib/*:lib/javafx/*" submission.examples.EnterpriseCapacityPlanner` |
| **Run E-Commerce Capacity Planner (100k Users)** | `java -cp "bin:lib/*:lib/javafx/*" submission.examples.EcommerceGlobalCapacityPlanner` |
| **Run End-to-End HTTP Service Validation** | `java -cp "bin:lib/*:lib/javafx/*" submission.examples.HttpEndToEndValidationExperiment` |
| **Run Model Validation Experiment** | `java -cp "bin:lib/*:lib/javafx/*" submission.examples.ModelValidationExperiment` |
| **Run AWS Hyperscale 1M req/s Benchmark** | `java -cp "bin:lib/*:lib/javafx/*" submission.AwsHyperScaleBenchmark` |
| **Compile & Run a Single Script (no full build)** | `javac -d bin -cp "bin:lib/*" -sourcepath . submission/examples/aarav_sim.java && java -cp "bin:lib/*" submission.examples.aarav_sim` |
| **Clean Build Artifacts** | `rm -rf bin/*` |

---

## 2. Prerequisites & Environment

- **Java Development Kit (JDK):** JDK 17, 21, or newer.
- **Operating System:** Linux (Ubuntu, Debian, Fedora, Arch, RHEL), macOS, or Windows (WSL/Git Bash).
- **Bundled Libraries (Zero External Download Needed):**
  - **SQLite JDBC Driver:** `lib/sqlite-jdbc.jar`
  - **SLF4J Logging:** `lib/slf4j-api.jar`, `lib/slf4j-simple.jar`
  - **JavaFX Linux SDK:** `lib/javafx/` (`javafx.base.jar`, `javafx.controls.jar`, `javafx.fxml.jar`, `javafx.graphics.jar`, plus native `.so` binaries)

---

## 3. Compilation Commands

### 3.1 One-Shot Compilation (Recommended)
Compiles all core simulation files, JDBC/DAO persistence layer, JavaFX GUI views, and example scripts into `bin/`:

```bash
mkdir -p bin
javac -d bin \
      --module-path lib/javafx \
      --add-modules javafx.controls,javafx.fxml,javafx.graphics \
      -cp "bin:lib/*:lib/javafx/*:lib/jmh/*" \
      $(find submission -name "*.java")
```

### 3.2 Copy CSS Stylesheet into Binary Directory
JavaFX requires runtime stylesheet access:

```bash
mkdir -p bin/submission/gui
cp -f submission/gui/scientific_theme.css bin/submission/gui/
```

### 3.3 Clean Build Artifacts
Resets the compiled `.class` files:

```bash
rm -rf bin/*
```

### 3.4 Compile & Run a Single Script (No Full Build)
To run one script (e.g. `submission/examples/aarav_sim.java`) you do not need to compile the whole project. Run from the project root:

```bash
# Compile only the script plus the classes it depends on
javac -d bin -cp "bin:lib/*" -sourcepath . submission/examples/aarav_sim.java

# Run it using its fully qualified class name (package + class)
java -cp "bin:lib/*" submission.examples.aarav_sim
```

- `-d bin` writes `.class` files into `bin/`, mirroring the package folders.
- `-cp "bin:lib/*"` is the classpath: already-compiled classes plus the bundled jars.
- `-sourcepath .` lets `javac` find and compile any dependency (`Server`, `Specs`, `Simulation`, ...) whose `.class` is missing or older than its source.
- The class name passed to `java` must match the file's `package` declaration, and must be run from the project root.

Use the full build (3.1) instead when running the GUI (needs JavaFX module flags) or after large changes to core classes. If anything looks stale, `rm -rf bin/*` and do a full build.

---

## 4. Running the Graphical User Interface (GUI)

The SDSim Desktop Studio includes the GNS3-Style Topology Studio, Fleet Manager with SQLite sync, Grafana-style Observability Dashboard with rolling live charts, and the Multi-Algorithm Benchmark Arena.

### Method A: Via Shell Script (Recommended)
```bash
./run_gui.sh
```

### Method B: Direct Java Command
```bash
java --module-path lib/javafx \
     --add-modules javafx.controls,javafx.fxml,javafx.graphics \
     --enable-native-access=ALL-UNNAMED,javafx.graphics \
     -cp "bin:lib/*:lib/javafx/*" \
     submission.gui.SdsimApplication
```

---

## 5. Running Automated Test Suites

### 5.1 Exhaustive Test Suite (695 Assertions, 8 Categories)
Validates core discrete-event ordering, queuing theory conservation laws, multi-region Haversine network propagation, memory OOM drops, queue full drops, JDBC DAO persistence, atomic transactions, and live telemetry sliding windows:

```bash
java -cp "bin:lib/*:lib/javafx/*" submission.ExhaustiveSuiteTests
```

All suites run against a temporary SQLite file; they never modify your `sdsim.db`.

### 5.2 Unit Tests Suite (43 Unit Tests)
Validates fundamental units, algorithm correctness, server capacities, and routing distribution:

```bash
java -cp "bin:lib/*:lib/javafx/*" submission.UnitTests
```

### 5.3 Quick Smoke Test
Fast smoke test checking basic clock advances and request completion:

```bash
java -cp "bin:lib/*:lib/javafx/*" submission.Unit
```

---

## 6. Running Interactive CLI & Hyperscale Benchmarks

### 6.1 Interactive Main Console
Launches the full interactive ASCII terminal menu with 8 operational modes:

```bash
java -cp "bin:lib/*:lib/javafx/*" submission.Main
```

Menu options include:
- `[1]` Compare all 7 load balancing algorithms
- `[2]` Run simulation from `config.json`
- `[3]` Interactive CLI request input
- `[4]` ParalleX / HPX real-time concurrency mode
- `[5]` Run automated unit tests
- `[6]` Run Amazon AWS Hyperscale Benchmark (1,000,000 req/s)
- `[7]` Run AWS saturation & drop stress test (OOM & queue overflow)
- `[8]` Automated max capacity & breaking point ramp-up test
- `[9]` Exit

### 6.2 Amazon AWS Hyperscale Multi-Region Benchmark
Simulates a multi-region cloud fleet across 6 AWS Regions (28 instances, 3,584 vCPUs, 9 TiB RAM) processing massive workloads:

```bash
java -cp "bin:lib/*:lib/javafx/*" submission.AwsHyperScaleBenchmark
```

---

## 7. Running Educational Example Scripts

All 8 example scripts are standalone and demonstrate specific architectural layers of SDSim:

### Example 1: Basic Cluster & DES Event Loop
Demonstrates basic discrete-event simulation, priority-queue time advancement, and latency breakdown:
```bash
java -cp "bin:lib/*:lib/javafx/*" submission.examples.BasicClusterExample
```

### Example 2: AWS Multi-Region Geo-Distributed Cluster
Demonstrates Haversine great-circle distance, fiber optic latency, and Geo-Proximity routing across world regions:
```bash
java -cp "bin:lib/*:lib/javafx/*" submission.examples.AwsMultiRegionExample
```

### Example 3: Reliability, Queue Overflows, RAM OOM, & Client Retries
Demonstrates hardware failure dynamics, HTTP 429/502/503/504 errors, exponential backoff, and cascading retry storms:
```bash
java -cp "bin:lib/*:lib/javafx/*" submission.examples.ReliabilityAndTimeoutExample
```

### Example 4: Capacity Planning & Breaking Point Stress Testing
Ramps up traffic in stages to identify the exact tipping point where queue saturation and dropped requests occur:
```bash
java -cp "bin:lib/*:lib/javafx/*" submission.examples.CapacityPlanningExample
```

### Example 5: ParalleX / HPX Multi-Threaded Asynchronous Execution
Demonstrates asynchronous active messaging, work-stealing thread pools, and non-blocking futures:
```bash
java -cp "bin:lib/*:lib/javafx/*" submission.examples.ParalleXAsyncExample
```

### Example 6: Custom Load Balancing Algorithm Implementation
Shows how to implement and plug in a custom routing policy by implementing the `LoadBalancingAlgorithm` interface:
```bash
java -cp "bin:lib/*:lib/javafx/*" submission.examples.CustomAlgorithmExample
```

### Example 7: SOTA Algorithm Benchmark (P2C-EWMA, HPX-Stealing, PLGO)
Evaluates classical algorithms against State-of-the-Art algorithms across low traffic, steady state, high burst, and severe overload regimes:
```bash
java -cp "bin:lib/*:lib/javafx/*" submission.examples.SotaAlgorithmsExperiment
```

### Example 8: Database Integration (Unit 4 JDBC, DAO, & Atomic Transactions)
Verifies SQLite schema creation, CRUD operations on server fleets, and atomic commit/rollback transaction safety. Uses its own `sdsim_demo.db`, so it never clears the Studio database:
```bash
java --enable-native-access=ALL-UNNAMED -cp "bin:lib/*:lib/javafx/*" submission.examples.DatabaseIntegrationExample
```

### Example 9: Empirical Reality-Check & Production Alignment Benchmark
Directly measures physical multi-threaded execution on your host CPU, simulated discrete-event cluster throughput across nominal and peak saturation regimes, and compares with industry cloud production standards:
```bash
java --enable-native-access=ALL-UNNAMED -cp "bin:lib/*:lib/javafx/*" submission.examples.WorkloadRealityBenchmark
```

### Example 10: Enterprise Capacity Planner & Architectural Decision Simulator
Simulates how an enterprise infrastructure/SRE team sizes and stress-tests candidate cloud architectures for 50,000 concurrent active users. Evaluates Centralized Monolith, Centralized Micro-Fleet, and Multi-Region Geo-Distributed Fleet under nominal (14,285 req/s) and peak surge (20,000 req/s) regimes with AWS EC2 cost analysis, SLA scorecards, and automated CTO recommendation:
```bash
java -cp "bin:lib/*:lib/javafx/*" submission.examples.EnterpriseCapacityPlanner
```

### Example 11: Three-Stage Model Validation & Calibration Suite
Executes the rigorous 3-stage validation framework:
1. **Calibration:** Calibrates CPU service demand using pure Thread CPU Time (`ThreadMXBean`) on real hardware, isolating compute from wall-clock OS context switching.
2. **Independent Validation:** Validates the calibrated discrete-event simulation against fresh unseen 20,000-request batches, measuring throughput error and latency percentile error (P50, P95, P99).
3. **Sensitivity Analysis:** Systematically sweeps CPU complexity (+/-25%), WAN network latency (+/-25%), and ingress surge (+25%) to prove that architectural decisions remain invariant across empirical parameter regimes.
```bash
java -cp "bin:lib/*:lib/javafx/*" submission.examples.ModelValidationExperiment
```

### Example 12: Concurrent-User Capacity (Real Hardware vs. Simulation)
Runs N closed-loop users (think time Z) against the real CPU kernels on a local worker pool, then the same users in the simulator (raw and calibrated to the measured service time). Reports throughput/latency errors, a Little's-law check, and the maximum users meeting a P95 SLA. Optional args: `[workers] [thinkMs] [slaP95Ms]` (defaults: physical cores, 100, 40):
```bash
java -cp "bin:lib/*:lib/javafx/*" submission.examples.ConcurrentUserCapacityExperiment
```

### Example 13: E-Commerce Global Capacity Planner & Iterative Architecture Sizing
Simulates a hypothetical global retail platform preparing for a peak flash promotional event with 100,000 concurrent active shoppers (25,000 req/s sustained, 35,000 req/s surge). Iteratively designs and compares three architectures sharing an identical $15,885/month budget (512 vCPUs / 256 physical cores):
1. **Centralized Monolith:** 8x c6i.16xlarge in US-East (fails SLA due to trans-oceanic fiber RTT).
2. **Multi-Region Edge Compute with Synchronous DB Writes:** 16x c6i.8xlarge across 5 regions (fast reads, but checkout writes stall on cross-region DB round-trips).
3. **Regional compute with asynchronous checkout and tiered Peak-EWMA P2C:** P99 11.72 ms under surge. Read replicas and asynchronous ordering are not modelled; this iteration simply omits the cross-region write round trip, which iteration 2 adds after the simulation. See `USER_STORY_2.md` for what the results do and don't establish.
```bash
java -cp "bin:lib/*:lib/javafx/*" submission.examples.EcommerceGlobalCapacityPlanner
```

### Example 14: Real HTTP Service & Reverse Proxy Demonstration (not a validation)
Runs real HTTP backends (single node, then 3 nodes behind a custom Java reverse proxy with Least Connections and Round Robin) next to a paired SDSim simulation:
1. **Stage 1 (Single Node):** real `HttpServer` (4 worker threads, 12 concurrent `HttpClient` clients) vs. a 1-node simulation.
2. **Stage 2 (3-Node Cluster):** 3 identical real backends behind the custom proxy.

**Limitations:** the real side is a closed loop, while the simulation uses fixed 1 ms arrivals, so they don't run the same workload. Its throughput "match" is that arrival rate, not a prediction. Identical backends can't test policy ranking. Use Example 15 for a valid comparison (see `SIMULATION_ACCURACY.md`, Section 5.6).
```bash
java -cp "bin:lib/*:lib/javafx/*" submission.examples.HttpEndToEndValidationExperiment
```

### Example 15: Policy Ranking Validation Against Real HAProxy
Runs real HAProxy 3.0 (`roundrobin`, `leastconn`, `random(2)`) in front of heterogeneous HTTP backends (1, 1 and 2 worker threads) and compares the measured policy ranking with SDSim's on identical open-loop traces. Each process is pinned to its own cores, and every configuration runs 10 shuffled replications. Requires `podman` or `docker` (pulls `docker.io/library/haproxy:3.0-alpine`) and `taskset`. Takes about 15 minutes; keep the machine otherwise idle. Results land in `validation/results/` (see `SIMULATION_ACCURACY.md`, Section 5):
```bash
RATES="550 700" REPS=10 REQUESTS=6000 WARMUP=1500 validation/run_ranking_validation.sh
```

---

## 8. Database (SQLite) Management

The application automatically creates and manages `sdsim.db` in the project root.

### 8.1 Inspect SQLite Database via CLI
```bash
sqlite3 sdsim.db
```

Useful SQLite queries:
```sql
-- View all registered tables
.tables

-- Inspect table schema
.schema servers
.schema benchmark_runs
.schema request_logs

-- Check stored historical benchmark runs
SELECT id, algorithm_name, total_requests, completed_requests, dropped_requests, throughput_rps, p50_latency_ms, p99_latency_ms FROM benchmark_runs ORDER BY timestamp DESC LIMIT 5;

-- Check server inventory
SELECT id, name, region, cores, clock_speed_mhz, ram_gb, status FROM servers;

-- Exit sqlite prompt
.quit
```

### 8.2 Reset or Clear Database
To start with a clean database:
```bash
rm -f sdsim.db
```
The database and tables will be recreated automatically on the next launch or simulation run.

---

## 9. Useful One-Liners & Tips

- **Rebuild and launch GUI in one step:**
  ```bash
  javac -d bin --module-path lib/javafx --add-modules javafx.controls,javafx.fxml,javafx.graphics -cp "bin:lib/*:lib/javafx/*:lib/jmh/*" $(find submission -name "*.java") && cp submission/gui/scientific_theme.css bin/submission/gui/ && ./run_gui.sh
  ```

- **Run all automated verification tests back-to-back:**
  ```bash
  java -cp "bin:lib/*:lib/javafx/*" submission.UnitTests && java -cp "bin:lib/*:lib/javafx/*" submission.ExhaustiveSuiteTests
  ```

- **Suppress Linux shell environment warnings:**
  If your Linux bash environment prints `module: error importing function definition`, redirect stderr:
  ```bash
  ./run_gui.sh 2>/dev/null
  ```
