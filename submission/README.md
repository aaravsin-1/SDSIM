# SDSim: Server Dynamics Simulator

*Formerly JPLB (Java Parallel Load Balancer).*

**SDSim** is a deterministic **discrete-event simulator (DES), capacity-planning workbench, and benchmark studio** for load-balanced server fleets written in Java. You define servers (cores, clock speed, SMT/hyperthreading gain, RAM, backlog queues, geographic region), workloads (open Poisson/burst streams or closed-loop users with think time), and a routing policy. SDSim replays every request in virtual time and reports throughput, latency percentiles (`P50`/`P90`/`P95`/`P99`), drops by cause (OOM `503`, Queue Full `429`, Client Timeout `504`, App Failure `500`), and per-server CPU utilization.

What sets SDSim apart is **empirical validation**: it includes harnesses that run real CPU kernels, real HTTP backends, and a **real HAProxy 3.0.30** container alongside the simulation, reporting honestly where the model holds and where it misses ([`SIMULATION_ACCURACY.md`](SIMULATION_ACCURACY.md)).

> **Project Deliverables:** Full technical report in [`report/SDSim_Project_Report.pdf`](report/SDSim_Project_Report.pdf), presentation deck in [`report/SDSim_Presentation.pptx`](report/SDSim_Presentation.pptx), and guided code tour in [`CODEBASE_MAP.md`](CODEBASE_MAP.md).

---

## Project at a Glance (Facts & Figures)

| Dimension | Fact / Figure |
|---|---|
| **Codebase** | **80 Java source files** across 5 packages (`submission`, `db`, `gui`, `examples`, `benchmarks`), zero external core frameworks |
| **Tech Stack** | OpenJDK 26.0.2, JavaFX 21.0.2, JDBC + SQLite (`sqlite-jdbc` 3.45.1), SLF4J 2.0.12, JMH 1.37, Apache Commons Math 3.6.1, HAProxy 3.0.30 |
| **Routing Policies** | **10 interchangeable strategies** behind `LoadBalancingAlgorithm` (Strategy pattern) |
| **Desktop Studio** | **4 interactive tabs**: Topology Studio, Fleet Manager (SQLite CRUD), Telemetry & Analytics, Algorithm Arena |
| **Persistence** | **6-table 3NF SQLite schema** (`sdsim.db`) via DAO pattern, `PreparedStatement`s, and atomic commit/rollback transactions |
| **Verification** | **807 / 807 automated checks passing**: `UnitTests` (43) + `ExhaustiveSuiteTests` (695) + `ModelInvariantTests` (69), using isolated temporary DBs |
| **Multi-City Benchmark** | **-22% average latency** with `Geo-Proximity` (`52.0 ms`, `97.6/100` score) vs. `Round Robin` (`67.1 ms`) across 4 Indian DCs |

---

## Measured Accuracy & Validation Summary

All validation measurements were taken on an AMD Ryzen 5 5625U (6 physical cores, 12 threads, Fedora Linux, OpenJDK 26.0.2) against tolerances locked before measurement (`Throughput/Utilization: +/-10%`, `Capacity: <=10% optimistic`, `Mean/Median R: +/-20%`, `P95/P99: +/-30%`). Full details and Student-t 95% confidence intervals are in [`SIMULATION_ACCURACY.md`](SIMULATION_ACCURACY.md).

| Validation Area | Verdict | Key Measured Numbers |
|---|---|---|
| **CPU queueing below ~80% load** (25–125 closed-loop users, raw model) | **Passes** | Throughput within **+/-1.0%** (`-0.5%` to `+1.0%`); mean response time within **-8.6% to -18.2%** |
| **CPU queueing near saturation** (150–400 users, raw model) | **Fails** | Throughput **+11.7% to +14.6%** optimistic; response time off by up to **-58.4%** at 175 users (real max users at `P95 <= 40 ms`: `175` vs. raw `200`) |
| **Multi-core validation** (10 replications x 6,000 reqs, 6 threads, 95% CI) | **Mixed** | Throughput **+13.14%** fails (`1408.7 +/- 20.8` real vs. `1593.8 +/- 14.5` sim); Mean (`-11.04%`), P50 (`-16.04%`), P95 (`+0.48%`), P99 (`-4.99%`) pass |
| **Little's Law verification** (`X = N / (R + Z)`) | **Exact** | Holds within **0.4%** at every point on both real hardware and simulation |
| **Policy ranking vs. real HAProxy 3.0.30** (uneven `1/1/2`-worker backends, 550 & 700 req/s) | **Partial** | `Round Robin` correctly ranked worst at both loads; `P2C` traffic split within **3 percentage points**; `Least Connections` vs. `P2C` not separable; 2 of 6 pairwise comparisons agree |
| **Absolute P99 behind real HAProxy** | **Fails** | Simulated P99 **41% to 91% too low** (real hardware showed `+10%` to `+16%` load-dependent service time growth and multi-second thermal throttling episodes) |
| **SMT gain constant (AMD Zen 3)** | **Wrong for host** | Measured **+1.5%** SMT gain vs. model's **+35%** constant |
| **Inter-region RTTs & cloud hardware** | **Not verified** | Plausible (`1.2x–1.7x` fiber minimum), used for scenario analysis; AWS `c6i`/`r6i` on-demand prices exact, `m6i` `-1%`, `hpc6id` `-27%` |

**Practical takeaway:** SDSim is reliable for **early architecture screening and coarse policy ranking** (especially below ~80% CPU load, where geography and queue knees dominate). Treat absolute latencies behind real proxies as optimistic lower bounds and confirm shortlisted designs with a real load test.

---

## Capacity-Planning Case Studies

### Case 1: 50,000-User Global Launch ([`USER_STORY.md`](USER_STORY.md))
- **Workload:** 50,000 concurrent users (`Z = 3.5 s`), `14,286 req/s` nominal, `20,000 req/s` surge (+40%), 50% APAC / 25% EU / 25% US, 45,000-request shared trace simulated in **1.4 s**.
- **Fixed Budget:** `256 vCPUs` (`128 physical cores`), `512 GB RAM` on AWS `c6i` = **`$7,942 / month`** across all three designs.

| Architecture | P50 | Nominal P99 | Surge P99 | SLA (`P99 <= 60 ms`) |
|---|---|---|---|---|
| **A:** 4x `c6i.16xlarge` (Mumbai only) | `116.03 ms` | `204.23 ms` | `204.36 ms` | **FAIL** |
| **B:** 32x `c6i.2xlarge` (Mumbai only) | `116.05 ms` | `204.33 ms` | `204.87 ms` | **FAIL** |
| **C:** 16x `c6i.4xlarge` (Mumbai / Frankfurt / Oregon) | **`3.73 ms`** | **`11.75 ms`** | **`11.86 ms`** | **PASS (-94% P99)** |

### Case 2: 100,000-Shopper E-Commerce Flash Sale ([`USER_STORY_2.md`](USER_STORY_2.md), [`ECOMMERCE_CASE_STUDY.md`](ECOMMERCE_CASE_STUDY.md))
- **Workload:** 100,000 shoppers (`Z = 4.0 s`), `25,000 req/s` nominal, `35,000 req/s` surge (+40%), 60% Catalog / 25% Cart / 15% Checkout.
- **Fixed Budget:** `512 vCPUs` (`256 physical cores`), `1,024 GB RAM` across 5 AWS regions = **`$15,885 / month`**.

| Iteration | P50 (Nom) | P95 (Nom) | Nominal P99 | Surge P99 | SLA (`P99 <= 50 ms`) |
|---|---|---|---|---|---|
| **1:** Central Monolith (`us-east-1`) | `86.65 ms` | `171.86 ms` | `177.82 ms` | `177.84 ms` | **FAIL** |
| **2:** 5-Region Edge + Sync US-East DB Writes | `3.36 ms` | `96.21 ms` | `179.32 ms` | `179.34 ms` | **FAIL** |
| **3:** 5-Region Edge + Async Ingest + Tiered P2C | **`3.37 ms`** | **`10.34 ms`** | **`11.68 ms`** | **`11.72 ms`** | **PASS** |

*Scope caveat:* In Case 2, cross-region DB write RTT is added post-simulation and async order ingestion assumes zero write-buffer overhead, making Iteration 3 an upper bound on the benefit.

---

## Core Features

1. **Discrete-Event Engine** ([`Simulation.java`](submission/Simulation.java), [`Event.java`](submission/Event.java))
   - `PriorityQueue<Event>` loop over `REQUEST_ARRIVAL`, `REQUEST_DISPATCH`, `REQUEST_COMPLETION`, and `REQUEST_TIMEOUT` with deterministic tie-breaking (`timestamp -> type -> request.rid`).
   - Supports open traces (Poisson/uniform/burst) and closed-loop user populations with think time.
2. **Failure & Reliability Policy** ([`ReliabilityPolicy.java`](submission/ReliabilityPolicy.java), [`RequestStatus.java`](submission/RequestStatus.java))
   - Models queue-full (`429`), RAM OOM (`503`), random app failure (`500`), end-to-end client deadlines (`504`) from send time through response receipt, and retries with backoff.
3. **Hardware & Cloud Models** ([`CPU.java`](submission/CPU.java), [`RAM.java`](submission/RAM.java), [`AwsInstanceType.java`](submission/AwsInstanceType.java), [`Location.java`](submission/Location.java))
   - SMT contention curve (`t = (complexity / clock) * (1 + (2/gamma - 1) * (active - phys)/(cores - phys))`), EC2 `c6i`/`m6i`/`r6i`/`hpc6id` presets, and geodesic or calibrated regional RTTs.
4. **Ten Routing Algorithms** ([`LoadBalancingAlgorithm.java`](submission/LoadBalancingAlgorithm.java))
   - **Classic:** `RoundRobin`, `WeightedRoundRobin`, `LeastConnections`, `Random`, `GeoProximity`, `ResourceAware`.
   - **Research-Inspired:** `PeakEwmaP2C` (Finagle/Linkerd style), `RegionalTieredPeakEwmaP2C` (Anycast + local Peak-EWMA P2C), `HpxAdaptiveStealing`, `PredictiveLatencyGradient`.
5. **Real-Time Multi-Threaded Engine** ([`ParallelExLoadBalancer.java`](submission/ParallelExLoadBalancer.java))
   - Three-stage `CompletableFuture` pipeline with per-server fair `Semaphore` core limits and synchronized route-and-reserve.
6. **Persistence & Desktop Studio** ([`submission/db/`](submission/db/), [`submission/gui/`](submission/gui/))
   - SQLite DAO layer with `PRAGMA foreign_keys = ON`, `ON DELETE CASCADE`, and atomic transaction rollback; JavaFX 21 studio with drag-and-drop topology canvas, live utilization bars, Fleet Manager, Telemetry charts, and Algorithm Arena.

---

## Repository Layout

```
SDSIM/
├── submission/                          # All Java sources (package submission)
│   ├── Simulation.java, Event.java, LoadBalancer.java, SimulationStats.java
│   ├── *Algorithm.java                  # 10 routing policies + LoadBalancingAlgorithm interface
│   ├── Server.java, CPU.java, RAM.java, Specs.java, AwsInstanceType.java, Location.java
│   ├── WorkloadTrace.java, ReliabilityPolicy.java, JsonConfigParser.java, config.json
│   ├── Main.java, CapacityLoadTester.java, AwsHyperScaleBenchmark.java, ParallelExLoadBalancer.java
│   ├── UnitTests.java, ExhaustiveSuiteTests.java, ModelInvariantTests.java
│   ├── db/                              # JDBC + SQLite DAO layer (6-table 3NF schema)
│   ├── gui/                             # JavaFX 21 Desktop Studio (4 tabs + CSS)
│   ├── examples/                        # 16 standalone runnable examples & validation experiments
│   └── benchmarks/                      # JMH micro-benchmark harness
├── report/                              # LaTeX report sources, TikZ diagrams, screenshots, PDF & PPTX
│   ├── SDSim_Project_Report.pdf         # Complete 55-page technical project report
│   ├── SDSim_Presentation.pptx          # 16-slide summary presentation
│   └── figures/, diagrams/              # GUI screenshots & TikZ diagrams
├── validation/                          # Real HAProxy 3.0.30 ranking harness & stored results
├── reports/ & research_notes/           # Simulator validation literature review
├── lib/                                 # Bundled jars (JavaFX 21, sqlite-jdbc, SLF4J, JMH)
├── CODEBASE_MAP.md, COMMANDS.md, TESTING_README.md, FUTURE_UPDATES.md
├── SIMULATION_ACCURACY.md               # Empirical validation report & verdicts
├── USER_STORY.md, USER_STORY_2.md, ECOMMERCE_CASE_STUDY.md
└── run_gui.sh                           # One-shot compile and launch script
```

---

## Build & Run

**Prerequisites:** JDK 21+ (tested on OpenJDK 26.0.2). Linux is the primary target (bundled JavaFX natives in `lib/javafx/` are for Linux).

### Compile Everything
```bash
mkdir -p bin
javac -d bin --module-path lib/javafx --add-modules javafx.controls,javafx.fxml,javafx.graphics \
      -cp "bin:lib/*:lib/javafx/*:lib/jmh/*" $(find submission -name "*.java")
cp submission/gui/scientific_theme.css bin/submission/gui/
```

### Launch Desktop Studio
```bash
./run_gui.sh
```

### CLI Menu & Benchmarks
```bash
java -cp "bin:lib/*" submission.Main                          # Interactive 8-mode menu
java -cp "bin:lib/*" submission.Main --benchmark 300          # Compare 7 algorithms
java -cp "bin:lib/*" submission.Main --config submission/config.json
java -cp "bin:lib/*" submission.Main --loadtest               # Ramp-up capacity test
java -Xmx4g -cp "bin:lib/*" submission.Main --aws 100000      # 6-region AWS fleet burst
```

### Automated Verification Suites (807 Checks)
```bash
java -cp "bin:lib/*:lib/javafx/*" submission.UnitTests            # 43 unit + 695 exhaustive assertions
java -cp "bin:lib/*:lib/javafx/*" submission.ModelInvariantTests  # 69 invariant & regression checks
```

### Case Studies & Real-System Validation
```bash
java -cp "bin:lib/*" submission.examples.EnterpriseCapacityPlanner         # Case 1 (50k users)
java -cp "bin:lib/*" submission.examples.EcommerceGlobalCapacityPlanner    # Case 2 (100k shoppers)
java -cp "bin:lib/*" submission.examples.ConcurrentUserCapacityExperiment  # Real thread pool vs DES
java -cp "bin:lib/*" submission.examples.ModelValidationExperiment         # 10-rep multi-core + sensitivity
# Real HAProxy 3.0.30 ranking test (requires podman/docker + taskset):
RATES="550 700" REPS=10 REQUESTS=6000 WARMUP=1500 validation/run_ranking_validation.sh
```

Full command reference: [`COMMANDS.md`](COMMANDS.md). Custom experiment guide: [`TESTING_README.md`](TESTING_README.md).
