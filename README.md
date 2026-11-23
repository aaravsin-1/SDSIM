# SDSim: Server Dynamics Simulator

*Formerly JPLB (Java Parallel Load Balancer).*

SDSim is a **discrete-event simulator for load-balanced server fleets**. You describe the servers (cores, clock speed, hyperthreading, RAM, queues, region), the workload (arrivals and per-request CPU and memory cost) and a routing policy. SDSim plays the system forward request by request in virtual time and reports throughput, latency percentiles, drops and utilisation.

What sets it apart is that it is built to be **checked against real systems**. It ships with experiments that run real CPU work, real HTTP backends and a **real HAProxy** next to the simulation, and it documents exactly where the model holds and where it doesn't ([`SIMULATION_ACCURACY.md`](SIMULATION_ACCURACY.md)).

Around the core: capacity-planning and policy-comparison programs, an AWS EC2 and multi-region model, a SQLite persistence layer, a JavaFX desktop studio, and a small real-time multi-threaded load balancer inspired by ParalleX/HPX.

> **New here?** Read [`CODEBASE_MAP.md`](CODEBASE_MAP.md) for a guided tour of every layer and file, and how one request moves through the engine.

---

## What's new

| Change | Where |
|---|---|
| **Engine correctness pass:** end-to-end client timeouts, response network leg, iterative backlog draining (no stack overflow), closed-loop users that survive failures and can be re-run, nearest-rank percentiles, seed-stable traces, SMT gain fix, offline-aware routing, a correct batch scheduler, a working ParalleX engine | [`submission/Simulation.java`](submission/Simulation.java) and others; regression tests in [`submission/ModelInvariantTests.java`](submission/ModelInvariantTests.java) |
| **Data safety:** test suites and the DB demo no longer touch your `sdsim.db` | `DatabaseManager.swapInstance` / `createTemporary` |
| **Data-driven reports:** validation verdicts, planner recommendations and benchmark takeaways are now computed from results, not hard-coded | `ModelValidationExperiment`, `EnterpriseCapacityPlanner`, `AwsHyperScaleBenchmark` |
| **Accuracy report** with declared tolerances, applied consistently | [`SIMULATION_ACCURACY.md`](SIMULATION_ACCURACY.md) |
| **Concurrent-user experiment:** real thread pool vs simulation, maximum users under a P95 SLA | [`ConcurrentUserCapacityExperiment.java`](submission/examples/ConcurrentUserCapacityExperiment.java) |
| **Real HAProxy policy-ranking validation:** 60 pinned, replicated runs on heterogeneous backends | [`validation/run_ranking_validation.sh`](validation/run_ranking_validation.sh), [`HeterogeneousRankingValidation.java`](submission/examples/HeterogeneousRankingValidation.java) |
| **Literature review** on how simulators are validated, applied to SDSim | [`reports/Simulator validation practices.md`](reports/Simulator%20validation%20practices.md) |
| **Roadmap** with acceptance criteria | [`FUTURE_UPDATES.md`](FUTURE_UPDATES.md) |
| **Codebase map and self-study plan** | [`CODEBASE_MAP.md`](CODEBASE_MAP.md), [`STUFF_TO_LEARN/`](STUFF_TO_LEARN/README.md) |
| **Corrected case studies:** claims now match the evidence | [`USER_STORY_2.md`](USER_STORY_2.md), [`ECOMMERCE_CASE_STUDY.md`](ECOMMERCE_CASE_STUDY.md) |

---

## How accurate is it?

Headline results from [`SIMULATION_ACCURACY.md`](SIMULATION_ACCURACY.md), measured on an AMD Ryzen 5 5625U. Tolerances: throughput ±10%, mean response ±20%, P95/P99 ±30%.

| Area | Result |
|---|---|
| CPU queueing on one machine, below ~80% load | **Passes**: throughput within ±1%, mean response time within −9% to −18% |
| Near saturation | **Fails**: 12–15% optimistic on capacity; response time off by up to 58% |
| Policy ranking behind real HAProxy (backends with 1, 1, 2 workers) | **Partial**: round robin correctly ranked worst; Least Connections vs P2C not separable |
| Absolute P99 behind real HAProxy | **Fails**: 41–91% too optimistic (load-dependent demand plus multi-second slowdowns the model can't produce) |
| Inter-region network latency, cloud SMT gains | **Not validated**: documented estimates |

Treat absolute latencies as optimistic lower bounds, and network, cloud-hardware and multi-region outputs as scenario analysis. [`FUTURE_UPDATES.md`](FUTURE_UPDATES.md) sets out the plan to close these gaps.

---

## Features

1. **Discrete-event engine** ([`Simulation.java`](submission/Simulation.java), [`Event.java`](submission/Event.java))
   - Priority-queue event loop over four event types: arrival, dispatch, completion, timeout. Deterministic ordering at equal timestamps.
   - Open workloads (request lists, Poisson traces) and closed-loop users with think time.
   - Metrics: throughput, mean/min/max and P50/P90/P95/P99 (nearest rank), queue-wait percentiles, per-server utilisation, attempts vs logical success rate, an accounting check.

2. **Failure and reliability model** ([`ReliabilityPolicy.java`](submission/ReliabilityPolicy.java), [`RequestStatus.java`](submission/RequestStatus.java))
   - **Queue full** (`DROPPED_BACKLOG_FULL`, HTTP 429), **out of memory** (`DROPPED_RAM_OVERLOAD`, 503), **random application failure** (`FAILED`, 500).
   - **Client timeout** (`DROPPED_TIMEOUT`, 504): an end-to-end deadline from when the client sent the request, enforced in transit, in the queue, while running, and on the response leg. Work already running finishes as orphaned work.
   - **Retries** with a fixed backoff after any failure.

3. **Hardware model** ([`Server.java`](submission/Server.java), [`CPU.java`](submission/CPU.java), [`RAM.java`](submission/RAM.java), [`CpuArchitectureProfile.java`](submission/CpuArchitectureProfile.java))
   - duration = complexity ÷ clock speed × SMT slowdown. `cores` are vCPUs; when more are busy than physical cores, hyperthread siblings slow each other by up to 2/γ (γ = SMT throughput gain).
   - `Specs.standard(...)` and `new CPU(clock, cores)` assume `cores / 2` physical cores. Use `new CPU(clock, cores, cores)` or a gain of 1.0 for no SMT.
   - Per-request RAM allocation, finite backlog queues, online/offline status.

4. **AWS and geography** ([`AwsInstanceType.java`](submission/AwsInstanceType.java), [`AwsFleetBuilder.java`](submission/AwsFleetBuilder.java), [`Location.java`](submission/Location.java))
   - EC2 c6i/m6i/r6i/hpc6id types with vCPUs, RAM, clock and on-demand price. A 6-region hyperscale fleet: 28 instances, 3,584 vCPUs, 9 TiB RAM.
   - Haversine distance with fiber propagation (`GEODESIC_PROPAGATION`), or documented regional round-trip times (`CALIBRATED_RTT`). Both request and response legs are charged.

5. **Ten routing algorithms** ([`LoadBalancingAlgorithm.java`](submission/LoadBalancingAlgorithm.java))
   - **Classic:** Round Robin, Weighted Round Robin, Least Connections, Random, Geo-Proximity, Resource-Aware.
   - **Research-inspired:** P2C with Peak EWMA (Finagle/Linkerd style), Regional Tiered Peak-EWMA P2C, HPX-style Adaptive Work-Stealing, Predictive Latency Gradient.
   - Add your own by implementing one method; see [`CustomAlgorithmExample.java`](submission/examples/CustomAlgorithmExample.java).

6. **Workloads and configuration** ([`WorkloadTrace.java`](submission/WorkloadTrace.java), [`RequestHelper.java`](submission/RequestHelper.java), [`JsonConfigParser.java`](submission/JsonConfigParser.java))
   - Transaction mixes calibrated from real CPU kernels, pre-generated traces shared across compared policies, closed-loop user populations.
   - `config.json` with comments, `count`/`intervalSec` request expansion, and every algorithm addressable by name.

7. **Validation against real systems** ([`validation/`](validation/run_ranking_validation.sh), [`submission/examples/`](submission/examples/))
   - Real CPU kernels ([`EnterpriseKernels.java`](submission/examples/EnterpriseKernels.java)) with JMH calibration.
   - A real-thread-pool vs simulation comparison for concurrent users.
   - Real **HAProxy 3.0** in front of heterogeneous HTTP backends: open-loop load (no coordinated omission), per-process core pinning, shuffled replications, paired comparisons with Bonferroni-adjusted intervals.

8. **Capacity planning** ([`CapacityLoadTester.java`](submission/CapacityLoadTester.java), [`EnterpriseCapacityPlanner.java`](submission/examples/EnterpriseCapacityPlanner.java), [`EcommerceGlobalCapacityPlanner.java`](submission/examples/EcommerceGlobalCapacityPlanner.java))
   - SMT-aware theoretical ceilings, ramp-up tests, SLA checks, and multi-architecture comparisons with costs.

9. **Real-time multi-threaded engine** ([`ParallelExLoadBalancer.java`](submission/ParallelExLoadBalancer.java))
   - `CompletableFuture` pipeline with per-server core limits and atomic route-and-reserve. A concurrency demonstration inspired by ParalleX/HPX.

10. **Persistence** ([`submission/db/`](submission/db/))
    - SQLite via JDBC with the DAO pattern, `PreparedStatement`s, transactions with rollback, and automatic schema migration.

11. **Desktop studio** ([`submission/gui/`](submission/gui/), `./run_gui.sh`)
    - GNS3-style topology canvas (batch runs use the real engine; live mode is a lightweight estimate), fleet manager with SQLite CRUD, Grafana-style dashboard, benchmark arena.
    - Appliance temperatures and fan speeds are modelled, not measured.

12. **Tests**
    - `UnitTests` (43) also runs `ExhaustiveSuiteTests` (695 assertions). `ModelInvariantTests` (56 assertions) includes regression tests for every fixed engine bug.
    - All suites run against a temporary database.

---

## Repository layout

Full file-by-file descriptions are in [`CODEBASE_MAP.md`](CODEBASE_MAP.md).

```
SDSim/
├── submission/                    # All Java sources (package submission)
│   ├── Simulation, Event, EventType, LoadBalancer, SimulationStats      # engine
│   ├── Request, Work, RequestStatus, Server, Specs, CPU, RAM, ...       # model
│   ├── *Algorithm.java            # 10 routing algorithms + interface
│   ├── WorkloadTrace, RequestHelper, JsonConfigParser, config.json      # workloads & config
│   ├── Main, CapacityLoadTester, AwsHyperScaleBenchmark, ParallelExLoadBalancer
│   ├── UnitTests, ExhaustiveSuiteTests, ModelInvariantTests              # tests
│   ├── examples/                  # 16 runnable examples and experiments (incl. real-hardware validation)
│   ├── benchmarks/                # JMH calibration benchmark
│   ├── db/                        # SQLite persistence (DAO pattern)
│   └── gui/                       # JavaFX desktop studio
├── validation/                    # Real HAProxy ranking harness + stored results
├── reports/                       # Literature review on simulator validation
├── research_notes/                # Notes behind the review
├── STUFF_TO_LEARN/                # Self-study plan built on this codebase
├── lib/                           # Bundled jars (JavaFX, SQLite JDBC, SLF4J, JMH)
├── CODEBASE_MAP.md                # Guided tour of the code
├── SIMULATION_ACCURACY.md         # Measured accuracy and verdicts
├── FUTURE_UPDATES.md              # Roadmap
├── COMMANDS.md                    # Every compile/run command
├── TESTING_README.md              # Writing your own experiments
├── USER_STORY.md, USER_STORY_2.md, ECOMMERCE_CASE_STUDY.md   # Illustrative walkthroughs
└── run_gui.sh                     # Build and launch the GUI
```

The root-level `Main.java`, `MainCopy.java` and `Unit.java` are the original single-file prototype, kept for reference; they are not part of the build. Most docs also have a copy inside `submission/` for the course submission.

---

## Examples and experiments (`submission/examples/`)

Every script is standalone with its own `main()`. Run with `java -cp "bin:lib/*:lib/javafx/*" submission.examples.<Name>`.

| Script | What it shows |
|---|---|
| [`BasicClusterExample`](submission/examples/BasicClusterExample.java) | The minimum: specs, servers, a workload, a simulation, the report |
| [`AwsMultiRegionExample`](submission/examples/AwsMultiRegionExample.java) | EC2 presets, cross-region latency, Geo-Proximity vs Least Connections |
| [`ReliabilityAndTimeoutExample`](submission/examples/ReliabilityAndTimeoutExample.java) | Timeouts, queue overflow, out-of-memory drops, retries |
| [`CapacityPlanningExample`](submission/examples/CapacityPlanningExample.java) | Ramp-up load test and breaking point |
| [`ParalleXAsyncExample`](submission/examples/ParalleXAsyncExample.java) | The real-time multi-threaded engine |
| [`CustomAlgorithmExample`](submission/examples/CustomAlgorithmExample.java) | Writing your own routing algorithm |
| [`DatabaseIntegrationExample`](submission/examples/DatabaseIntegrationExample.java) | JDBC CRUD and transactions (separate `sdsim_demo.db`) |
| [`SotaAlgorithmsExperiment`](submission/examples/SotaAlgorithmsExperiment.java) | Research-inspired algorithms across four load regimes |
| [`EnterpriseCapacityPlanner`](submission/examples/EnterpriseCapacityPlanner.java) | 50,000-user sizing across three architectures, with costs |
| [`EcommerceGlobalCapacityPlanner`](submission/examples/EcommerceGlobalCapacityPlanner.java) | 100,000-shopper sizing across three iterations (database write penalty is post-processed) |
| [`ModelValidationExperiment`](submission/examples/ModelValidationExperiment.java) | Calibration, replicated multi-core validation with CIs, SMT sweep, saturation sweep, sensitivity analysis |
| [`ConcurrentUserCapacityExperiment`](submission/examples/ConcurrentUserCapacityExperiment.java) | Real thread pool vs simulation; maximum users under a P95 SLA |
| [`HeterogeneousRankingValidation`](submission/examples/HeterogeneousRankingValidation.java) | Real HAProxy policy-ranking test (run via `validation/run_ranking_validation.sh`) |
| [`HttpEndToEndValidationExperiment`](submission/examples/HttpEndToEndValidationExperiment.java) | Earlier real-HTTP demonstration; not a valid validation (see `SIMULATION_ACCURACY.md` §5.6) |
| [`SmtEmpiricalMeasurement`](submission/examples/SmtEmpiricalMeasurement.java) | Hyperthreading scaling on your machine |
| [`WorkloadRealityBenchmark`](submission/examples/WorkloadRealityBenchmark.java) | Physical multi-threaded throughput next to simulated regimes |

More detail on each command: [`COMMANDS.md`](COMMANDS.md). For writing your own experiments: [`TESTING_README.md`](TESTING_README.md).

---

## Illustrative walkthroughs

These are hypothetical scenarios built on real program output. Each states what was actually simulated and what wasn't.

- [`USER_STORY.md`](USER_STORY.md): sizing a 50,000-user launch across three 256-vCPU architectures.
- [`USER_STORY_2.md`](USER_STORY_2.md): sizing a 100,000-shopper promotion across three 512-vCPU architectures, with the real HAProxy comparison (also as [`ECOMMERCE_CASE_STUDY.md`](ECOMMERCE_CASE_STUDY.md)).

---

## Build and run

Requirements: JDK 21+ (developed on JDK 26). Linux is the main target, and the bundled JavaFX natives are for Linux.

### Compile everything
```bash
mkdir -p bin
javac -d bin --module-path lib/javafx --add-modules javafx.controls,javafx.fxml,javafx.graphics \
      -cp "bin:lib/*:lib/javafx/*:lib/jmh/*" $(find submission -name "*.java")
cp submission/gui/scientific_theme.css bin/submission/gui/
```

### Desktop studio
```bash
./run_gui.sh
```

### Command-line menu and benchmarks
```bash
java -cp "bin:lib/*" submission.Main                    # interactive menu
java -cp "bin:lib/*" submission.Main --benchmark 300    # compare 7 algorithms
java -cp "bin:lib/*" submission.Main --config submission/config.json
java -cp "bin:lib/*" submission.Main --loadtest         # ramp-up capacity test
java -Xmx4g -cp "bin:lib/*" submission.Main --aws 100000   # 1M req/s burst on the hyperscale fleet
```

### Tests
```bash
java -cp "bin:lib/*:lib/javafx/*" submission.UnitTests            # 43 + 695 assertions
java -cp "bin:lib/*:lib/javafx/*" submission.ModelInvariantTests  # invariants + regression tests
```

### Real-system validation
```bash
java -cp "bin:lib/*" submission.examples.ConcurrentUserCapacityExperiment   # ~90 s, real thread pool
java -cp "bin:lib/*" submission.examples.ModelValidationExperiment          # several minutes
# Real HAProxy ranking test: ~15 min; needs podman or docker, and taskset
RATES="550 700" REPS=10 REQUESTS=6000 WARMUP=1500 validation/run_ranking_validation.sh
```
Keep the machine otherwise idle during real-hardware runs, and watch temperatures on laptops: sustained all-core load causes thermal throttling.

---

## Learning from this codebase

[`STUFF_TO_LEARN/`](STUFF_TO_LEARN/README.md) is a self-study plan that uses SDSim as a practice codebase:
- script-first exploration;
- testing, including re-finding the fixed bugs yourself;
- core engineering skills;
- performance and benchmarking;
- a path into systems programming (C++/Rust, lock-free concurrency, epoll servers, HPC and HFT topics).
