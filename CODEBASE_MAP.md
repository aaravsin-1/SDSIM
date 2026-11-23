# SDSim Codebase Map

A guided map of the whole repository: what each part does, how the parts connect, and how one request moves through the system. Use it alongside [`STUFF_TO_LEARN/`](STUFF_TO_LEARN/README.md), which turns this map into exercises.

---

## 1. What SDSim is, in one paragraph

SDSim is a **discrete-event simulator of load-balanced server fleets**, written in Java. You describe:
- servers (cores, clock speed, hyperthreading, RAM, queue size, location);
- a workload (request arrivals and per-request CPU and memory cost);
- a routing policy (round robin, least connections, P2C, …).

SDSim then plays the system forward in virtual time, request by request, and reports throughput, latency percentiles, drops and utilisation. Around that core sit:
- experiment programs (capacity planning, policy comparisons, hyperscale bursts);
- **validation tools that run real workloads on real hardware, including a real HAProxy, and compare them with the simulation**;
- a SQLite persistence layer and a JavaFX desktop GUI;
- a small multi-threaded "ParalleX-style" load balancer that runs in real time.

---

## 2. The layers at a glance

```mermaid
flowchart TB
    subgraph Inputs["Inputs"]
        CFG["config.json<br/>JsonConfigParser"]
        WL["Workloads<br/>RequestHelper · WorkloadTrace"]
        HW["Hardware<br/>Specs · CPU · RAM · AwsInstanceType · CpuArchitectureProfile"]
        GEO["Geography<br/>Location"]
    end

    subgraph Core["Simulation core"]
        SIM["Simulation<br/>(event loop)"]
        EV["Event · EventType"]
        LB["LoadBalancer"]
        ALG["LoadBalancingAlgorithm<br/>(10 implementations)"]
        SRV["Server"]
        REQ["Request · Work · RequestStatus"]
        POL["ReliabilityPolicy"]
        STATS["SimulationStats"]
    end

    subgraph Apps["Programs built on the core"]
        MAIN["Main (CLI)"]
        EXP["examples/* experiments"]
        CAP["CapacityLoadTester · AwsHyperScaleBenchmark"]
    end

    subgraph Real["Real-system side"]
        PX["ParallelExLoadBalancer<br/>(real threads)"]
        KER["EnterpriseKernels<br/>(real CPU work)"]
        VAL["Validation harness<br/>HeterogeneousRankingValidation + HAProxy"]
    end

    subgraph Persist["Persistence & UI"]
        DB["db/ (SQLite via JDBC)"]
        GUI["gui/ (JavaFX studio)"]
    end

    CFG --> MAIN
    WL --> SIM
    HW --> SRV
    GEO --> LB
    SIM --> EV
    SIM --> LB --> ALG
    LB --> SRV
    SIM --> SRV
    SRV --> REQ
    POL --> SIM
    SIM --> STATS
    MAIN --> SIM
    EXP --> SIM
    CAP --> SIM
    EXP --> KER
    VAL --> KER
    VAL --> SIM
    GUI --> SIM
    GUI --> DB
    MAIN --> PX
```

---

## 3. How one request moves through the engine

This is the heart of the codebase. All of it lives in [`submission/Simulation.java`](submission/Simulation.java).

```mermaid
sequenceDiagram
    participant Q as Event queue
    participant S as Simulation
    participant LB as LoadBalancer
    participant A as Algorithm
    participant SV as Server

    Q->>S: REQUEST_ARRIVAL (t = arrival time)
    S->>Q: schedule REQUEST_TIMEOUT at arrival + timeout (if enabled)
    S->>LB: route(request)
    LB->>A: selectServer(request, servers)
    A-->>LB: chosen server
    LB-->>S: server (inFlight++, dispatchTime = now + one-way latency)
    S->>Q: schedule REQUEST_DISPATCH at dispatchTime
    Q->>S: REQUEST_DISPATCH
    alt idle core and empty queue
        S->>SV: tryStart: allocate RAM, acquire core, compute duration
        S->>Q: schedule REQUEST_COMPLETION at now + duration
    else room in backlog
        S->>SV: enqueue (status QUEUED)
    else backlog full
        S->>S: drop (DROPPED_BACKLOG_FULL), maybe retry
    end
    Q->>S: REQUEST_COMPLETION
    S->>SV: release core, free RAM
    S->>S: add response leg, then COMPLETED or DROPPED_TIMEOUT
    S->>A: onRequestCompleted / onRequestDropped
    S->>SV: drainBacklog (start next queued requests)
```

Key details:
- **Event ordering** ([`Event.java`](submission/Event.java)): earliest time first. At equal times the order is COMPLETION, then TIMEOUT, then DISPATCH, then ARRIVAL, then lowest request ID. Completions run first so freed cores are visible to arrivals at the same instant, and a response landing exactly on the deadline counts as a success.
- **Request statuses** ([`RequestStatus.java`](submission/RequestStatus.java)): `PENDING → DISPATCHED → QUEUED / PROCESSING → COMPLETED`, or one of the terminal failures: `DROPPED_BACKLOG_FULL` (HTTP 429), `DROPPED_RAM_OVERLOAD` (503), `DROPPED_TIMEOUT` (504), `FAILED` (500).
- **Timeouts** are client deadlines measured from when the request was sent. A request can time out while travelling, queued, running, or while its response is on the way back. A request that times out while running keeps its core until it finishes ("orphaned work").
- **Retries and closed-loop users:** after a failure, `afterFailure` either schedules a retry (`ReliabilityPolicy`) or lets a closed-loop user think and send its next request (`scheduleNextSessionRequest`).
- **Load accounting:** `Server.inFlightRequests` counts requests from routing until they finish, and is what Least Connections and P2C look at (`Server.currentLoad()`).
- **The loop ends** when the event queue is empty (or at an optional stop time). `SimulationStats` then summarises every request.

---

## 4. File-by-file map

### 4.1 The model: what is being simulated (`submission/`)

| File | Role |
|---|---|
| [`Request.java`](submission/Request.java) | One client request: arrival, dispatch, start, server completion and client receipt times; status; retry count; timeout; closed-loop user ID. Latency accessors split network, queue and processing time |
| [`Work.java`](submission/Work.java) | A request's cost: CPU complexity in reference megacycles (RC-MC) and RAM in MB |
| [`RequestStatus.java`](submission/RequestStatus.java) | Lifecycle states, including the drop and failure kinds |
| [`Server.java`](submission/Server.java) | A machine: `Specs`, location, backlog queue, running requests, counters. `canAccept` (online, queue room or idle core), `currentLoad`, and a legacy batch scheduler (`schedule`) |
| [`Specs.java`](submission/Specs.java) / [`SPECS.java`](submission/SPECS.java) | CPU + RAM bundle with tier presets; `SPECS` is a legacy alias |
| [`CPU.java`](submission/CPU.java) | Cores (vCPUs), physical cores, clock speed and SMT gain. `calculateDuration` = complexity ÷ clock × SMT slowdown when hyperthread siblings are busy; `getEffectiveCoreCapacity` |
| [`CpuArchitectureProfile.java`](submission/CpuArchitectureProfile.java) | Named SMT profiles (Intel Ice Lake estimate, AMD Zen 3, unthreaded) |
| [`RAM.java`](submission/RAM.java) | Capacity and allocation tracking; allocation failure means an out-of-memory drop |
| [`Location.java`](submission/Location.java) | Cities and AWS regions with coordinates; Haversine distance; fiber propagation delay; table of documented regional round-trip times, with a geodesic fallback |
| [`AwsInstanceType.java`](submission/AwsInstanceType.java) | EC2 types (c6i, m6i, r6i, hpc6id): vCPUs, RAM, clock, hourly price; `toSpecs()` |
| [`AwsFleetBuilder.java`](submission/AwsFleetBuilder.java) | Builds the 28-instance, 3,584-vCPU, 6-region hyperscale fleet |
| [`ServerHelper.java`](submission/ServerHelper.java) | Ready-made clusters (standard Indian cluster, global cluster) |
| [`Time.java`](submission/Time.java), [`Resolution.java`](submission/Resolution.java) | Virtual time value and unit helpers |

### 4.2 The engine (`submission/`)

| File | Role |
|---|---|
| [`Simulation.java`](submission/Simulation.java) | The event loop and handlers from Section 3. Supports open request lists and closed-loop user sessions |
| [`Event.java`](submission/Event.java), [`EventType.java`](submission/EventType.java) | Events and their ordering |
| [`LoadBalancer.java`](submission/LoadBalancer.java) | Asks the algorithm for a server, checks it can accept, applies the network model (`GEODESIC_PROPAGATION` or `CALIBRATED_RTT`, optional latency scale), records routing statistics |
| [`ReliabilityPolicy.java`](submission/ReliabilityPolicy.java) | Timeouts, retries (count, backoff) and random failure rate; `disabled()`, `standard()`, `strict()`, builder |
| [`SimulationStats.java`](submission/SimulationStats.java) | Results: completions and drops by kind, throughput, mean/min/max, P50/P90/P95/P99 (nearest rank), queue-latency percentiles, per-server utilisation, attempts vs logical success rate, accounting check |

### 4.3 Routing algorithms (`submission/`)

All implement [`LoadBalancingAlgorithm`](submission/LoadBalancingAlgorithm.java): `selectServer(request, servers, time)`, plus optional `onRequestCompleted`, `onRequestDropped` and `reset` callbacks.

| Algorithm | How it chooses |
|---|---|
| [`RoundRobinAlgorithm`](submission/RoundRobinAlgorithm.java) | Next server in turn, skipping ones that can't accept |
| [`WeightedRoundRobinAlgorithm`](submission/WeightedRoundRobinAlgorithm.java) | Turns weighted by cores × GHz |
| [`LeastConnectionsAlgorithm`](submission/LeastConnectionsAlgorithm.java) | Lowest `currentLoad()`; ties go to the first server (HAProxy rotates instead) |
| [`RandomAlgorithm`](submission/RandomAlgorithm.java) | Uniform among online servers (baseline) |
| [`GeoProximityAlgorithm`](submission/GeoProximityAlgorithm.java) | Nearest server by propagation delay, then least loaded |
| [`ResourceAwareAlgorithm`](submission/ResourceAwareAlgorithm.java) | Weighted score of idle cores, free RAM and queue room |
| [`PeakEwmaP2CAlgorithm`](submission/PeakEwmaP2CAlgorithm.java) | Power of two choices on (in-flight + 1) × peak-EWMA latency, with time-decaying penalties (Finagle/Linkerd style) |
| [`RegionalTieredPeakEwmaP2CAlgorithm`](submission/RegionalTieredPeakEwmaP2CAlgorithm.java) | Nearest region first, then Peak-EWMA P2C within it |
| [`HpxAdaptiveStealingAlgorithm`](submission/HpxAdaptiveStealingAlgorithm.java) | Cost = network + queue ratio × compute + "stealing" and backpressure penalties |
| [`PredictiveLatencyGradientAlgorithm`](submission/PredictiveLatencyGradientAlgorithm.java) | Predicted network + queue wait + compute + RAM-pressure penalty |

Experiments also define their own: `PowerOfTwoLeastConnections` and `LeastConnectionsRotatingTieBreak` in [`HeterogeneousRankingValidation.java`](submission/examples/HeterogeneousRankingValidation.java), and a P2C tutorial algorithm in [`CustomAlgorithmExample.java`](submission/examples/CustomAlgorithmExample.java).

### 4.4 Workloads and configuration (`submission/`)

| File | Role |
|---|---|
| [`RequestHelper.java`](submission/RequestHelper.java) | Bursts, uniform streams, Poisson streams, a multi-city benchmark workload |
| [`WorkloadTrace.java`](submission/WorkloadTrace.java) | Transaction mixes (`STANDARD_ENTERPRISE_MIX`, `CANONICAL_MEASURED_MIX`); pre-generated open Poisson traces; closed-loop user sessions (`ClosedUserSession`) with think time; `cloneTrace` so every policy sees identical requests |
| [`JsonConfigParser.java`](submission/JsonConfigParser.java) | Reads `config.json` (servers, requests with `count`/`intervalSec`, algorithm name); `resolveAlgorithm` maps names to classes |
| [`config.json`](submission/config.json) | Example configuration |

### 4.5 Programs built on the core (`submission/`)

| File | What it runs |
|---|---|
| [`Main.java`](submission/Main.java) | Interactive menu and CLI flags: `--benchmark`, `--config`, `--test`, `--hpx`, `--interactive`, `--aws`, `--stress`, `--loadtest` |
| [`CapacityLoadTester.java`](submission/CapacityLoadTester.java) | Ramp-up test at 25–150% of the SMT-aware theoretical ceiling; finds safe throughput and breaking point |
| [`AwsHyperScaleBenchmark.java`](submission/AwsHyperScaleBenchmark.java) | 1M req/s **burst** across the hyperscale fleet (sustainable capacity is about 62,700 req/s), plus a constrained-fleet stress mode |
| [`ParallelExLoadBalancer.java`](submission/ParallelExLoadBalancer.java) | Real-time engine using `CompletableFuture` stages, per-server core semaphores and atomic route-and-reserve. A concurrency demonstration, not a performance model |

### 4.6 Examples and experiments (`submission/examples/`)

**Learning examples** (good templates for your own scripts):

| File | Shows |
|---|---|
| `BasicClusterExample` | The minimum: specs, servers, workload, simulation, report |
| `AwsMultiRegionExample` | EC2 presets, regions, Geo-Proximity vs Least Connections |
| `ReliabilityAndTimeoutExample` | Timeouts, retries, overflow and out-of-memory drops |
| `CapacityPlanningExample` | `CapacityLoadTester` ramp-up |
| `ParalleXAsyncExample` | The real-time multi-threaded engine |
| `CustomAlgorithmExample` | Writing your own `LoadBalancingAlgorithm` |
| `DatabaseIntegrationExample` | JDBC CRUD and transactions (uses its own `sdsim_demo.db`) |

**Experiments and planners:**

| File | Purpose |
|---|---|
| `SotaAlgorithmsExperiment` | Research-inspired algorithms across four load regimes, with a data-driven verdict |
| `EnterpriseCapacityPlanner` | 50,000-user sizing: monolith vs micro-fleet vs geo-distributed (basis of `USER_STORY.md`) |
| `EcommerceGlobalCapacityPlanner` | 100,000-shopper sizing across three iterations (basis of `USER_STORY_2.md`). The database-write penalty is added after the simulation |

**Real-vs-simulated validation** (these run real CPU work or real servers):

| File | Purpose |
|---|---|
| `EnterpriseKernels` | The real CPU kernels: Fast Read (hashing), Standard CRUD (sorting), Heavy Write (SHA-256 chain). Their measured cost defines the RC-MC demand values |
| `ModelValidationExperiment` | Calibration, a 10-replication multi-core validation with Student-t CIs, SMT sweep, open-loop saturation sweep, closed loop, routing benchmark, sensitivity analysis |
| `ConcurrentUserCapacityExperiment` | N closed-loop users on a real thread pool vs simulation; maximum users under a P95 SLA |
| `HeterogeneousRankingValidation` | Backends, load generator and analysis for the **real HAProxy** policy-ranking test (driven by `validation/run_ranking_validation.sh`) |
| `HttpEndToEndValidationExperiment` | Earlier real-HTTP demonstration; **not a valid comparison** (mismatched workloads, see `SIMULATION_ACCURACY.md` §5.6) |
| `SmtEmpiricalMeasurement` | Measures hyperthreading scaling on the host |
| `WorkloadRealityBenchmark` | Physical multi-threaded throughput next to simulated regimes |

**Microbenchmark:** [`submission/benchmarks/JmhCpuCalibrationBenchmark.java`](submission/benchmarks/JmhCpuCalibrationBenchmark.java) is the JMH benchmark behind the kernel calibration (needs `lib/jmh/*`).

### 4.7 Persistence (`submission/db/`)

SQLite through plain JDBC, using the DAO pattern.

| File | Role |
|---|---|
| `DatabaseManager` | Singleton holding the connection URL (`sdsim.db`); creates the schema and migrates old databases; `swapInstance` / `createTemporary` keep tests away from the real file |
| `ServerDAO` / `ServerDAOImpl` / `ServerEntity` | Server inventory CRUD (including clock speed and queue limit) |
| `BenchmarkRunDAO` / `BenchmarkRunDAOImpl` / `BenchmarkRunEntity` / `RequestLogEntity` | Benchmark runs and sampled request logs, saved in one transaction with rollback on failure |
| `TopologyDAO` / `TopologyDAOImpl` / `TopologyLinkEntity` | GUI topology nodes and links (one transaction; also syncs the `servers` table); app config key-values |

Tables: `servers`, `benchmark_runs`, `request_logs`, `topology_nodes`, `topology_links`, `app_config`.

### 4.8 Desktop GUI (`submission/gui/`)

JavaFX application started by `./run_gui.sh`.

| File | Role |
|---|---|
| `SdsimApplication` | Window, tabs and wiring between views |
| `TopologyCanvasView` | GNS3-style canvas: drag nodes, cable links, run a **batch simulation** (real engine) or **live mode** (a lightweight estimate, not the engine) |
| `TopologyNode` | A canvas node (client, load balancer, server) and its conversion to a `Server` |
| `FleetManagerView` | Server inventory table and CRUD form backed by SQLite; appliance-style panel (temperatures are modelled, not measured) |
| `GrafanaDashboardView` | Metric cards and charts fed by `LiveTelemetrySnapshot` |
| `BenchmarkArenaView` | Runs several algorithms in a background `Task` and stores runs in SQLite |
| `LiveTelemetrySnapshot` | Immutable telemetry record passed from the canvas to the dashboard |
| `scientific_theme.css` | Styling |

### 4.9 Tests (`submission/`)

| File | What it covers |
|---|---|
| `UnitTests` | 43 core checks (physics, routing, timeline, JSON, timeouts, retries, JDBC, GUI nodes). Also runs `ExhaustiveSuiteTests` |
| `ExhaustiveSuiteTests` | 695 assertions, many generated in loops: routing matrices, accounting, geography, DB, telemetry |
| `ModelInvariantTests` | Model invariants (19 assertions) plus 13 regression tests (37 assertions) covering every previously fixed bug |

All suites use a hand-rolled assertion harness (JUnit migration is a roadmap item) and run on a temporary SQLite file.

### 4.10 Validation harness and results (`validation/`)

| Path | Role |
|---|---|
| [`validation/run_ranking_validation.sh`](validation/run_ranking_validation.sh) | Starts backends (pinned cores), real HAProxy 3.0 in podman/docker (pinned), the open-loop load generator (pinned); shuffles policies per replication; runs the analysis |
| `validation/results/ranking-final/` | Raw per-request CSVs (60 runs), seeds, environment record and `analysis.txt` behind `SIMULATION_ACCURACY.md` §5 |

### 4.11 Repository root

| Path | What it is |
|---|---|
| `README.md` | Project overview |
| `CODEBASE_MAP.md` | This file |
| `SIMULATION_ACCURACY.md` | What has been measured against reality, with verdicts against declared tolerances |
| `FUTURE_UPDATES.md` | Roadmap: phases, files to change, acceptance criteria |
| `COMMANDS.md` | Every compile and run command |
| `TESTING_README.md` | Handbook for writing your own experiments |
| `USER_STORY.md`, `USER_STORY_2.md`, `ECOMMERCE_CASE_STUDY.md` | Illustrative walkthroughs (hypothetical scenarios using real program output) |
| `reports/Simulator validation practices.md` | Literature review: how simulators are validated, and what that means for SDSim |
| `research_notes/` | Source notes behind that review |
| `STUFF_TO_LEARN/` | Self-study plan: exercises on this codebase |
| `run_gui.sh` | Compiles and launches the GUI |
| `lib/` | Bundled jars: JavaFX (+ native libs), SQLite JDBC, SLF4J, JMH and commons-math3 |
| `Main.java`, `MainCopy.java`, `Unit.java` | The original single-file prototype (not part of the build) |
| `notes.txt`, `todo.txt`, `thoughts_ideas.txt` | Personal notes |
| `bin/`, `src/`, `*.db` | Build output and local files (git-ignored) |

Most docs also have a copy inside `submission/`, which is the course-submission folder.

---

## 5. Extension points

| You want to… | Implement or change |
|---|---|
| Try a new routing policy | Implement `LoadBalancingAlgorithm`; use the callbacks for feedback-driven policies |
| Model different hardware | `CPU` constructor arguments, a `CpuArchitectureProfile`, or a new `AwsInstanceType` |
| Model a new workload | A `TransactionMix` list in `WorkloadTrace`, or build `Request` lists directly |
| Change failure behaviour | `ReliabilityPolicy` |
| Change the network model | `Location` RTT table, `LoadBalancer.NetworkLatencyModel`, `setNetworkLatencyScale` |
| Add a metric | `SimulationStats` (computed from the final request list) |
| Validate against reality | Follow the pattern in `HeterogeneousRankingValidation`: shared trace generator, real run, paired simulation, replication-level statistics |

---

## 6. Known limitations to keep in mind while reading

- **Processing speed is constant:** service demand doesn't rise with load, and speed doesn't vary over time. These are the two largest error sources measured against real HAProxy (`SIMULATION_ACCURACY.md` §5).
- **No databases, I/O, GC pauses or HTTP/TLS connection costs are modelled.**
- **Inter-region round-trip times are documented estimates,** not measurements.
- **Global static ID counters and many public mutable fields** remain (`FUTURE_UPDATES.md` 7.2).
- **There's no build tool or CI yet;** compilation is a `javac` command (see `COMMANDS.md`).

---

## 7. Where to start reading

1. `submission/examples/BasicClusterExample.java`: run it, then change it.
2. `submission/Simulation.java`: read `run()` and the five `handle…`/`try…` methods with Section 3 open.
3. `submission/LoadBalancer.java`, then two or three algorithms.
4. `submission/CPU.java` and `submission/Server.java`.
5. `submission/SimulationStats.java`.
6. `submission/ModelInvariantTests.java`: every regression test is a tiny runnable story about one behaviour.
7. `validation/run_ranking_validation.sh` and `HeterogeneousRankingValidation.java`, to see how the model meets reality.

The script-first route through all of this is in [`STUFF_TO_LEARN/01_script_first_exploration.md`](STUFF_TO_LEARN/01_script_first_exploration.md).
