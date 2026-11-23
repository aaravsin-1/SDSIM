# SDSim Future Updates Roadmap

What the codebase needs next, in priority order, to move from "credible CPU-queueing core on one machine" to a simulator whose accuracy claims hold up to external review.

The plan draws on three inputs:
- [`SIMULATION_ACCURACY.md`](SIMULATION_ACCURACY.md): SDSim's measured accuracy.
- [`reports/Simulator validation practices.md`](reports/Simulator%20validation%20practices.md): a literature review of how performance simulators are validated (Sargent, Balci, Law, Lazowska et al., SimGrid, CloudSim, gem5, uqSim, STRESS-DES).
- The code review and bug-fix pass of 2026-10-26.

Each item gives **why** it matters, **what** to change (with file references), **done when** (acceptance criteria), and **effort**: S = under a day, M = a few days, L = a week or more.

---

## Contents

0. [Current state and where the error comes from](#0-current-state-and-where-the-error-comes-from)
1. [Phase 1: Quick corrections](#phase-1-quick-corrections)
2. [Phase 2: Statistical rigour](#phase-2-statistical-rigour)
3. [Phase 3: Measured model inputs](#phase-3-measured-model-inputs)
4. [Phase 4: Model fidelity](#phase-4-model-fidelity)
5. [Phase 5: End-to-end validation testbed](#phase-5-end-to-end-validation-testbed)
6. [Phase 6: Continuous validation and reporting](#phase-6-continuous-validation-and-reporting)
7. [Phase 7: Engineering and code health](#phase-7-engineering-and-code-health)
8. [Phase 8: GUI](#phase-8-gui)
9. [Phase 9: Documentation and claims](#phase-9-documentation-and-claims)
10. [Suggested order and milestones](#10-suggested-order-and-milestones)
11. [Out of scope (for now)](#11-out-of-scope-for-now)

---

## 0. Current state and where the error comes from

| Component | Current evidence | Confidence | Main gap |
|---|---|---|---|
| Event engine, accounting, Little's law | 56 invariant and regression tests; analytic ceiling matched to 97.7% | Verification: medium–high | No analytic M/M/c or Erlang-C comparison with CI coverage |
| CPU queueing, one host, below ~80% load | Raw model inside tolerance | Medium | Single runs; one host; one workload mix |
| CPU queueing near saturation | Raw model 12–15% optimistic on capacity, response time off by up to 58% | Low | Service demand rises under load (3.75 → 4.27 ms); model assumes it is constant |
| SMT gain | One microkernel run measured +1.5% vs +35% assumed | Low | Fixed constants with no measurement behind them |
| Inter-region RTT | Checked only against the speed-of-light minimum | Low (unobservable) | No measured data; RTT is a fixed number, not a distribution |
| Load-balancer policy ranking | Real HAProxy, 3 uneven backends, 10 replications (`SIMULATION_ACCURACY.md` §5) | Low–medium | Round robin correctly ranked worst; LC vs P2C not separable; 2 of 6 pairwise comparisons agree |
| Absolute latency behind a real proxy | Same HAProxy test | Fails | P99 41–91% too low: load-dependent demand plus multi-second capacity drops |
| Multi-region behaviour | None | Not validated | No real-system comparison at all |
| Tail latency (P99+) | Matches, but driven by a calibrated kernel | Low as independent evidence | No GC, I/O, interrupt or stall sources |

The HAProxy comparison confirmed this directly. Calibrating demand to measured service times took round robin's P99 error at 700 req/s from −89% to −34%. Least Connections and P2C stayed 37–87% too optimistic, because the real system had multi-second episodes of slower processing that the model cannot represent.

The literature's key point is that the remaining error comes from the **inputs** (load-dependent demand, workload-specific SMT, time-varying RTT) and from **unmodelled tail sources**, not from the discrete-event logic. Effort should go into measurement and validation before finer queueing detail.

---

## Phase 1: Quick corrections

Small, mechanical fixes that remove known-wrong values or misleading names.

### 1.1 Fix EC2 prices (S)
- **Why:** `m6i.32xlarge` is 6.080 in code vs 6.144 published; `m6i.16xlarge` is about 1% low; `hpc6id.32xlarge` is 4.400 vs about 6.035 (region not confirmed).
- **What:** [`AwsInstanceType.java`](submission/AwsInstanceType.java). Add a `pricingRegion` and an `asOfDate` constant next to the prices.
- **Done when:** every price matches the AWS on-demand list for the stated region and date.

### 1.2 Rename the misleading SMT profile (S)
- **Why:** `AMD_ZEN3_MEASURED` (γ = 1.35) contradicts SDSim's own measurement on a Zen 3 host (+1.5%).
- **What:** [`CpuArchitectureProfile.java`](submission/CpuArchitectureProfile.java). Rename to `AMD_ZEN3_LITERATURE_ESTIMATE` or similar, set `isEmpiricallyMeasured = false`, and record the measured value and workload alongside it. The full fix is 3.1.
- **Done when:** no profile claims "measured" without a dated measurement and workload attached.

### 1.3 Make every random source seedable (S)
- **Why:** reproducibility (STRESS-DES 5.x) needs each random stream to be declared and independent. Currently:
  - `Simulation` has a fixed internal `new Random(42)` for exception injection.
  - `PeakEwmaP2CAlgorithm` defaults to `Random(42)`.
  - `RandomAlgorithm()` defaults to `System.currentTimeMillis()`, which is non-reproducible.
- **What:**
  - Add a `seed` to `Simulation`, or a `RandomStreams` object handing out independent streams for workload, exceptions and each algorithm.
  - Remove the time-based default in [`RandomAlgorithm.java`](submission/RandomAlgorithm.java).
  - Record all seeds in every experiment's output.
- **Done when:** the same seeds give bit-identical results, and changing one stream does not change the others.

### 1.4 Fix README absolute links (S)
- **Why:** [`README.md`](README.md) has 13 `file:///home/varaa/...` links that break for anyone else.
- **What:** replace them with relative links.

### 1.5 Exponential backoff with jitter for retries (S)
- **Why:** real clients use exponential backoff with jitter. SDSim uses a fixed backoff ([`Simulation.java`](submission/Simulation.java) `checkAndScheduleRetry`), which makes retry storms unrealistically synchronized.
- **What:** add `backoffMultiplier`, `maxBackoff` and `jitter` to [`ReliabilityPolicy.java`](submission/ReliabilityPolicy.java), with the delay computed from `retryCount`. Keep fixed backoff as an option.
- **Done when:** a regression test checks the delay sequence, including jitter bounds with a fixed seed.

### 1.6 Stop unbounded memory growth in long runs (S)
- **Why:**
  - `Server.add()` appends every queued request to the legacy `requests` list forever.
  - `Simulation.init()` copies every request into `scheduledRequests`, which only the legacy `runBatch` path uses.
  - Long or large simulations retain everything.
- **What:** drop the legacy list or make it opt-in; build `scheduledRequests` only when `runBatch` is used.
- **Done when:** heap use in a 10-million-request run is bounded by in-flight requests plus the result list.

### 1.7 Least Connections tie-breaking like HAProxy (S)
- **Why:** [`LeastConnectionsAlgorithm.java`](submission/LeastConnectionsAlgorithm.java) always picks the first server on ties. In the HAProxy test it sent 34–39% of traffic to a 1-worker backend, where HAProxy sent 28–31% and gave the 2-worker backend the most. HAProxy's `leastconn` rotates among tied servers (and divides by server weight).
- **What:** rotate the starting index among tied servers. Optionally add weight-normalized load (`connections / weight`, with weight from core count). A diagnostic version already exists as `LeastConnectionsRotatingTieBreak` in [`HeterogeneousRankingValidation.java`](submission/examples/HeterogeneousRankingValidation.java).
- **Done when:** simulated traffic shares in the HAProxy test match the real ones within 3 percentage points, as P2C's already do.

---

## Phase 2: Statistical rigour

Currently only one experiment uses replications. The literature is unambiguous: Law's single-run M/M/1 example gave 7.2% CI coverage instead of 95%. Every reported number needs an interval estimate.

### 2.1 Replication runner (M)
- **What:** new package `submission/stats/` with `ReplicationRunner`:
  - Runs an experiment for N independent seeds (default 10).
  - Returns per-metric mean, standard deviation and Student-t 95% CI.
  - Supports **sequential stopping**: keeps adding replications until each metric's half-width is within a target fraction of the mean (e.g. 5%), with a cap.
- **Then:** move [`Main`](submission/Main.java) `--benchmark`, [`AwsHyperScaleBenchmark`](submission/AwsHyperScaleBenchmark.java), [`SotaAlgorithmsExperiment`](submission/examples/SotaAlgorithmsExperiment.java), [`EnterpriseCapacityPlanner`](submission/examples/EnterpriseCapacityPlanner.java), [`CapacityLoadTester`](submission/CapacityLoadTester.java), and the sweeps in [`ModelValidationExperiment`](submission/examples/ModelValidationExperiment.java) and [`ConcurrentUserCapacityExperiment`](submission/examples/ConcurrentUserCapacityExperiment.java) onto it.
- **Done when:** every printed metric shows "mean ± half-width (n = …)".

### 2.2 Confidence intervals on percentiles (M)
- **Why:** a two-sided 95% interval on P99 needs about 381 independent samples. Latencies within one run are autocorrelated, so per-request counts overstate precision.
- **What:**
  - Compute P95/P99 per replication and put a t-interval on those values.
  - Add an order-statistic interval helper (Law: ranks ⌊nq − z√(nq(1−q))⌋ and ⌈nq + z√(nq(1−q))⌉) to `SimulationStats`.
  - Warn when a percentile rests on too few samples.
- **Done when:** every reported P95/P99 has an interval, and P99 is suppressed or flagged below the sample threshold.

### 2.3 Paired comparisons of algorithms (M)
- **Why:** "algorithm A beats B" needs a paired-difference interval on common random numbers (CRN), with a multiple-comparison correction. Three unadjusted 95% intervals give only about 85% joint confidence.
- **What:**
  - `PairedComparison` in `submission/stats/`: run every algorithm on the same N independent traces, with separate RNG streams for randomness inside the algorithms (see 1.3).
  - Report paired-difference CIs with Bonferroni adjustment.
  - Optionally add Kim–Nelson ranking-and-selection for picking a best algorithm.
- **Done when:** benchmark verdicts read "A is better than B by X ms [CI], significant at the adjusted level" instead of "winner: A".

### 2.4 Declare terminating vs steady-state, and justify warm-up (M)
- **Why:**
  - Finite drained batches (the "1M req/s" burst, `CapacityLoadTester` ramp steps) are terminating experiments; their throughput includes the drain tail.
  - Steady-state sweeps use fixed 2 s / 6 s windows with no justification, risky at utilization ≥ 0.9.
- **What:**
  - Add an `ExperimentType` enum (TERMINATING, STEADY_STATE) recorded with every result.
  - Implement **MSER-5** warm-up detection on the per-request latency series in `submission/stats/`, and offer a Welch-plot export.
  - Measure steady-state throughput inside a window that excludes warm-up and drain.
- **Done when:** every experiment states its type, and steady-state ones report the warm-up cut-off and how it was chosen.

### 2.5 Analytic verification suite with CI coverage (M)
- **Why:** verification, not validation, but it proves the engine and statistics are right.
- **What:** in [`ModelInvariantTests`](submission/ModelInvariantTests.java), add M/M/1, M/M/c (Erlang-C mean wait) and M/D/1 checks across ρ = 0.3–0.95. Run macro-replications and confirm the 95% CIs cover the analytic value about 95% of the time.
- **Done when:** CI coverage lands within a few points of nominal for every case.

---

## Phase 3: Measured model inputs

"The accuracy of a model's performance projections can be no greater than the accuracy of the workload projections furnished as input" (Lazowska et al.).

### 3.1 SMT as a measured, workload-specific input (M)
- **Why:** published SMT gains range from about 0% to 45% depending on the workload; Cloudflare measured +43% on an HTTPS workload. SDSim's local microkernel gave +1.5%. No fixed 1.30 or 1.35 is justified.
- **What:**
  1. Turn the concurrency sweep in `ModelValidationExperiment` into a reusable `SmtCalibrator` that measures throughput at physical-core count vs all hardware threads for a given kernel, with turbo/governor noted.
  2. Store results as data (JSON) with host, CPU model, kernel, date, γ and per-thread slowdown, and load them into `CpuArchitectureProfile` or a new `MeasuredCpuProfile`.
  3. Model SMT in two parts: an aggregate throughput gain plus per-thread service-time inflation when the sibling is busy (SDSim measured 2.30× at 12 threads).
  4. When the real HTTP testbed exists (Phase 5), measure SMT on that path with SMT on and off, Cloudflare-style.
- **Done when:** every SMT profile in use has a dated measurement, and the documentation states which workload it applies to.

### 3.2 Load-dependent service demand (M)
- **Why:** this is the single biggest error source near saturation. Demand rises from 3.75 ms (1 thread) to 4.2–4.3 ms (all cores), and the raw model ends up 13% optimistic on capacity. In the HAProxy test, demand was 4.12 ms at 550 req/s and 4.36 ms at 700 req/s (fast reads +26–32%). That pushed round robin's 1-worker nodes from 88% (model) to 102% (real) utilization. Calibrating demand alone cut round robin's P99 error at 700 req/s from −89% to −34%.
- **What:**
  - Add a `ContentionModel` to [`CPU.java`](submission/CPU.java) that inflates service time as a function of busy cores (memory/cache contention), separate from the SMT term. For example a fitted curve `demand(busyCores) = D₁ · (1 + α · f(busy/physical))`.
  - Fit α by measuring per-request CPU time (service demand law D = U/X, or regression) at 3+ load levels.
  - Re-evaluate durations when occupancy changes, or use processor sharing, instead of fixing duration at start.
- **Done when:** fitted on two load levels, the model predicts the others (and a different worker count) within tolerance with no further tuning. That is the held-out test the current calibration lacks.

### 3.3 Measured inter-region RTTs as distributions (M)
- **Why:** the RTT table in [`Location.java`](submission/Location.java) is hard-coded, undated and single-valued. AWS publishes medians only, and measured cross-region latency shifts by 10–20% with heavy tails.
- **What:**
  1. Move RTTs to a data file (`data/rtt_matrix.json`) with source, statistic, collection window and date per pair.
  2. Populate medians from AWS Network Manager Infrastructure Performance (`GetAwsNetworkPerformanceData`, 5-minute P50s) over a multi-week window.
  3. Add tails from your own EC2-to-EC2 probes (10–100 Hz for at least 24 h per pair).
  4. Model each pair as a distribution (e.g. a fitted log-normal or empirical CDF) sampled per request with its own seeded stream.
  5. Add a **sensitivity-sweep utility** that runs any experiment with every RTT scaled 0.8×, 1.0× and 1.2×, and reports whether conclusions flip.
- **Done when:** geo-routing results carry a sensitivity band, and the RTT file has a provenance entry for every pair.

### 3.4 Connection and protocol cost (S–M)
- **Why:** a new TCP plus TLS 1.3 connection costs 2–3 RTTs before the first byte; a reused connection costs 1. Over long WAN paths this dominates latency, and SDSim currently charges exactly one RTT.
- **What:** add a `ConnectionModel` to [`LoadBalancer.java`](submission/LoadBalancer.java) (`REUSED`, `NEW_TCP`, `NEW_TCP_TLS13`, or a reuse probability).
- **Done when:** experiments state which connection model they assume.

### 3.5 Algorithms see the same latency model as the load balancer (S)
- **Why:** Geo-Proximity, P2C, HPX and PLGO call `Location.propagationDelaySeconds()` directly (7 call sites), even when the load balancer uses `CALIBRATED_RTT`. Routing then decides on a different network than the one simulated.
- **What:** pass a latency estimator (e.g. `LoadBalancer::oneWayLatencySeconds`) to algorithms through `LoadBalancingAlgorithm`, or a routing context object.
- **Done when:** no algorithm reads `Location` latency directly.

### 3.6 Workload characterization inputs (M)
- **Why:** request sizes (16–64 MB RAM per request), the 50/30/20 mix and the think times are assumptions.
- **What:** support loading request mixes and arrival processes from traces (CSV: timestamp, class, CPU time, memory, client region). Add a public-trace importer (e.g. Alibaba or Google cluster traces, or your own access logs).
- **Done when:** at least one experiment runs from a real trace, with its source recorded.

---

## Phase 4: Model fidelity

Features the literature shows simple queueing models miss. Add each **only with a validation test attached** (Phase 5), so detail never runs ahead of evidence.

### 4.1 Tail-latency sources (M)
- **Why:** with no GC, I/O or interrupts modelled, SDSim's P99 is best treated as a lower bound. Tail at Scale shows fan-out amplifies rare stalls.
- **What:** a `StallInjector` with configurable pause processes (GC pauses from a measured distribution, slow-server episodes, RTT spikes), with separate seeded streams.
- **Done when:** P99 and P99.9 match the testbed with stalls injected there too, such as a deliberately slowed backend (5.4).

### 4.1b Time-varying service capacity (M)
- **Why:** this is the main reason absolute P99 failed in the HAProxy test. Inside single runs, per-request service time rose from about 4.0 ms to **6.1–6.6 ms for several seconds**, then recovered. P99 meanwhile went from about 20 ms to 400–670 ms. The likely cause is CPU clock reduction (power or thermal limits); cloud equivalents are noisy neighbours, CPU credit throttling and frequency scaling. SDSim assumes constant speed, so it produced none of the real variance (simulated CIs were 10–100× narrower than real ones).
- **What:**
  - Add a `CapacityProcess` to [`CPU.java`](submission/CPU.java) that varies effective clock speed over time, e.g. a two-state (normal/degraded) Markov process or a replayed measured speed trace, with its own seeded stream.
  - Re-evaluate in-flight durations when speed changes (processor-sharing style), not only at request start.
  - Fit its parameters from measured service-time series, which the HAProxy harness already records per request.
- **Done when:** with parameters fitted on one load level, simulated P99 and its spread across replications match the real HAProxy runs at the other load level, within the ±30% tail tolerance.

### 4.2 Multi-stage server pipeline (L)
- **Why:** uqSim found a real load-balanced NGINX tier saturated on **interrupt-handling (soft_irq) cores** before NGINX itself. A single-queue CPU model cannot see that bottleneck.
- **What:** optionally model a server as stages (network rx/interrupt → accept/parse → compute → tx), each with its own core pool and service demand.
- **Done when:** the saturation knee of a multi-backend testbed is predicted within tolerance.

### 4.3 Downstream dependencies and data placement (L)
- **Why:** geo-distributing compute does not help if every request still writes to a database in one region. SDSim cannot currently evaluate that trade-off.
- **What:** `ServiceTier` / `Dependency` objects. A request can call downstream services (database, cache) in a given region, synchronously or fanned out, with their own queues and the cross-region RTT applied.
- **Done when:** a "compute in Frankfurt, primary DB in Mumbai" scenario shows the expected extra RTT per write.

### 4.4 The load balancer as a resource (M)
- **Why:** the load balancer has no capacity, latency, connection limits or health checks. Servers can be OFFLINE only statically.
- **What:**
  - Give LB processing a service time and concurrency.
  - Add health checks with intervals and thresholds, and mid-run server failures and recoveries as scheduled events.
  - Add connection limits per backend.
- **Done when:** a failover scenario (backend dies at t = 10 s) shows detection delay and the request loss during the health-check interval.

### 4.5 Behaviour past saturation (M)
- **Why:** uqSim and SDSim both diverge from reality past saturation because client behaviour there (timeouts, reconnects, abandonment) dominates. Phase 1 added end-to-end timeouts, but not reconnect costs or user abandonment.
- **What:** connection re-establishment cost on retry (with 3.4); closed-loop users who abandon sessions after repeated failures.
- **Done when:** behaviour past saturation is compared with the testbed and reported, at least qualitatively.

### 4.6 Request classes and HTTP semantics (S–M)
- **Why:** the original design notes planned GET/POST realism. Requests currently differ only in CPU and RAM.
- **What:** request classes with method, payload size (affects transfer time on a bandwidth-limited link), cacheability and idempotency (whether retries are allowed).

---

## Phase 5: End-to-end validation testbed

**Status (2026-10-26):** a first version exists. [`validation/run_ranking_validation.sh`](validation/run_ranking_validation.sh) with [`HeterogeneousRankingValidation.java`](submission/examples/HeterogeneousRankingValidation.java) runs real HAProxy 3.0 (`roundrobin`, `leastconn`, `random(2)`) in front of heterogeneous Java HTTP backends. It uses an open-loop, coordinated-omission-free load generator with per-process core pinning, shuffled replications, and paired, Bonferroni-adjusted comparisons with SDSim on identical traces. Results are in [`SIMULATION_ACCURACY.md`](SIMULATION_ACCURACY.md) §5. The items below build on it.

This remains the single most important area. SDSim's purpose (comparing load-balancing policies across servers and regions) is exactly where CloudSim missed by 61–76% once tested. uqSim's protocol is the template.

### 5.1 Single-node HTTP target (M)
- **What:** a `validation/` directory containing:
  - A minimal HTTP server (JDK `com.sun.net.httpserver` with a fixed worker pool) exposing endpoints that run the existing `EnterpriseKernels`, so the CPU work matches the simulator's calibration.
  - **wrk2** (open-loop, coordinated-omission-corrected) scripts sweeping offered load from 10% to 130% of capacity, run from a dedicated client machine with pinned cores and fixed CPU frequency.
  - A collector writing CSV: offered rate, throughput, mean/P50/P95/P99, and server CPU utilization per point, for at least 3 runs per point.
- **Done when:** one command produces a measured load–latency curve with run-to-run CIs.

### 5.2 Comparison tool (M)
- **What:** `ValidationComparator` reads testbed CSV and runs the identical configuration in SDSim. It reports:
  - per-point absolute and relative error for mean and P99;
  - error in the saturation knee;
  - **simulated vs measured utilization** (a latency match at the wrong utilization is a coincidence);
  - mean absolute error and worst case, not just signed means.
- **Done when:** its output drops straight into `SIMULATION_ACCURACY.md`.

### 5.3 Multi-node behind a real proxy (L)
- **What:** Docker Compose or a few VMs: HAProxy or NGINX in front of 3–8 backends, with the proxy's algorithm set to match SDSim's (round robin, least connections, random/P2C). Include heterogeneous backends (CPU-limited containers).
- **Done when:** for each matching algorithm, SDSim's per-backend utilization and end-to-end P99 are within tolerance below saturation, and the knee error is reported.

### 5.4 Deliberately invalidating cases (M)
- **Why:** SimGrid's "critical method": look for the cases that break the model.
- **What:** scripted scenarios: one slowed backend (CPU throttled), injected WAN delay and jitter with `tc netem` (to validate the RTT model and the geo algorithms), bursty arrivals, a backend killed mid-run, and timeout/retry storms.
- **Done when:** each case has a recorded result, and the documentation states where the model fails.

### 5.4b Quieter, more representative hardware for the HAProxy test (M)
- **Why:** on the laptop, real between-replication variance was 10–100× the simulator's. 10 replications could not resolve policy differences under about 20–300 ms, and CPU clock drift probably caused the congestion episodes.
- **What:**
  - Re-run on a server or cloud instance with a fixed CPU frequency (performance governor, boost disabled), with the load generator on a separate host.
  - Log CPU frequency per run (sample `/proc/cpuinfo` or `turbostat`) next to latency.
  - Increase to 30+ replications, or use sequential stopping (2.1).
  - Add one or two more policies, e.g. weighted round robin and HAProxy `leastconn` with weights.
- **Done when:** real confidence intervals are narrow enough to separate Least Connections from P2C, or to show with confidence that they are equivalent.

### 5.4c Fix or retire `HttpEndToEndValidationExperiment` (S)
- **Why:** its real side is a closed loop (18 clients), while its simulation uses fixed 1 ms arrivals. The reported throughput "match" is therefore the hard-coded arrival rate, and its backends are identical, so it cannot test ranking (`SIMULATION_ACCURACY.md` §5.6). Its console output now states these limitations.
- **What:** either drive the simulation with closed-loop sessions matching the client concurrency (and pin processes), or remove it in favour of the HAProxy harness.

### 5.5 Real-hardware hygiene (S)
- **Why:** Mytkowicz et al. showed environment size and link order alone can swing measurements by 30%+.
- **What:** randomize setup across runs (JVM restart per run, varied environment), record JDK flags, governor, turbo and kernel version.

---

## Phase 6: Continuous validation and reporting

### 6.1 Pre-registered tolerances in code (S)
- **Why:** tolerances must be fixed before measuring and applied consistently. The earlier report contradicted itself on this.
- **What:**
  - A `ValidationTolerances` class: throughput ±10%, capacity ≤ 10% optimistic, mean/median response ±20%, P95/P99 ±30% (project choice), all per load region.
  - Make every experiment's PASS/FAIL logic use it. The values are currently duplicated in [`ModelValidationExperiment`](submission/examples/ModelValidationExperiment.java) and [`ConcurrentUserCapacityExperiment`](submission/examples/ConcurrentUserCapacityExperiment.java).
  - Pass/fail uses an equivalence-style test: the whole CI of the model–system difference lies inside the tolerance.

### 6.2 Calibrate on some data, validate on the rest (S–M)
- **What:** enforce the split in the experiment framework:
  - Calibration inputs are tagged with the configurations they came from.
  - Validation runs are rejected if they reuse those configurations.
  - Report raw (out-of-sample) and calibrated (in-sample) figures side by side.
  - Add a prediction-first check (QSP's "verification phase"): predict a change, such as an extra core or a new mix, before measuring it.

### 6.3 Validation regression suite (M)
- **Why:** GemStone showed one gem5 model drifting from −51% to +10% between versions. A refactor can silently move accuracy.
- **What:**
  - `scripts/validate.sh` runs the fast validation set: analytic checks, the concurrent-user sweep at reduced duration, and the testbed comparison when available.
  - Store a baseline (`validation/baseline.json`).
  - Fail if any metric's error moves by more than a set amount or crosses its tolerance.
  - Wire it into CI (7.1).

### 6.4 Machine-readable results and provenance (S–M)
- **What:** every experiment writes JSON/CSV alongside its console report: configuration, seeds, RNG, JDK, OS, CPU model, git commit, run time, and per-replication raw values.
- **Done when:** every table in `SIMULATION_ACCURACY.md` can be regenerated by one script from stored raw data.

### 6.5 Validation report structure (S)
- **What:** restructure [`SIMULATION_ACCURACY.md`](SIMULATION_ACCURACY.md):
  - Sargent's four checks (data validity, conceptual model, verification, operational validity), with low/medium/high confidence per component.
  - STRESS-DES items 4.x (experiment type, warm-up, run length, replications) and 5.x (RNG, seeds, software, hardware).
  - A link to a tagged, archived artifact.

---

## Phase 7: Engineering and code health

### 7.1 Build system, real tests and CI (M)
- **Why:**
  - There is no build tool. Compilation is a hand-written `javac` line, and the JMH annotation processor once leaked generated sources into git.
  - Tests use a custom assertion harness, and "695 assertions" are mostly loops.
  - There is no CI.
- **What:**
  - Maven or Gradle with JavaFX, SQLite JDBC and the JMH plugin (generated sources stay in `target/`).
  - Port `UnitTests`, `ExhaustiveSuiteTests` and `ModelInvariantTests` to JUnit 5, with parameterized tests replacing assertion loops.
  - Keep the GUI tests separate.
  - GitHub Actions running tests plus the fast validation suite (6.3).
- **Done when:** `./gradlew test` (or `mvn verify`) builds and tests from a clean checkout.

### 7.2 Remove global mutable state (M)
- **Why:**
  - `Server` and `Request` IDs come from global static counters, reset with `resetIdCounter()`. A GUI live run and a background benchmark can race on them.
  - Many fields are public and mutable (`Server.inFlightRequests`, `Request.status`, `Server.status`), so any class can corrupt state.
- **What:**
  - Move ID generation into a per-simulation context.
  - Encapsulate state behind methods.
  - Make `Specs` and `Work` immutable value objects.
- **Done when:** two simulations can run concurrently in one JVM with identical results to running them alone.

### 7.3 Delete legacy compatibility code (S)
- **What:**
  - `SPECS` alias; `Request.done`, `process()`, `check_done()`; `Work.status`; `Simulation.res`, `update_time`, and the int `start`/`stop` fields.
  - The legacy batch path (`runBatch`, `Server.schedule`), if nothing still uses it.
  - Root-level prototypes `Main.java`, `MainCopy.java` and `Unit.java`: move them to an `archive/` folder.

### 7.4 Logging and output (S–M)
- **Why:** there are 765 `System.out` calls. SLF4J is bundled in `lib/` but never used, and reports can't be silenced or redirected.
- **What:**
  - SLF4J for diagnostics.
  - A `Reporter` interface (console table, CSV, JSON) for results.
  - CLI flags `--quiet` and `--output results.json`.

### 7.5 Configuration (M)
- **Why:** the hand-written [`JsonConfigParser`](submission/JsonConfigParser.java) extracts fields by string search. Nested or repeated keys can be misread, and only servers, requests and algorithm name are configurable.
- **What:** either a proper JSON library, or a small grammar-correct parser if zero dependencies is a hard requirement. Extend the schema to reliability policy, latency model and RTT file, connection model, SMT profile, algorithm parameters, seeds and replication settings. Validate against a schema with clear error messages.

### 7.6 Performance (S–M)
- **What:**
  - Avoid allocating a `Time` object per event in the main loop (`current_time = new Time(...)`).
  - Replace `ArrayDeque.remove(Object)` on timeouts and `ArrayList.remove` on completions with indexed or lazy structures for very large backlogs.
  - Profile a 10⁷-request run and record throughput (events/s) as a benchmark.

### 7.7 Concurrency correctness in the ParalleX engine (M)
- **Why:** [`ParallelExLoadBalancer`](submission/ParallelExLoadBalancer.java) shares `Server` objects with ad-hoc `synchronized` blocks. Load-balancing algorithms read server state without locks, and wall-clock `Thread.sleep` stands in for compute.
- **What:**
  - Define a thread-safe server-state snapshot for algorithms.
  - Add a stress test (many threads, assertions on counts and RAM returning to zero).
  - Clearly label the engine as a concurrency demonstration, not a performance model.

### 7.8 Database layer (S)
- **What:**
  - Use connection pooling or a long-lived connection (each DAO call opens a new SQLite connection).
  - Add a schema version table instead of ad-hoc `ALTER TABLE` checks.
  - Document that the topology save replaces the `servers` table.

---

## Phase 8: GUI

### 8.1 Run the live view on the DES engine (L)
- **Why:** the live mode is a fluid estimate with its own formulas. It can disagree with batch results for the same topology, and its percentiles are estimates.
- **What:** drive the live view from an incremental `Simulation` stepping virtual time per animation frame, with the canvas reading real per-request results.
- **Done when:** live and batch report the same metrics, within sampling error, for the same topology and seed.

### 8.2 Honest telemetry labels (S)
- **What:**
  - Mark modelled values (temperatures, fan RPM) as modelled everywhere, or remove them.
  - Show "(n = …, ±CI)" next to latency percentiles once Phase 2 lands.

### 8.3 Expose the new model inputs (M)
- **What:** GUI controls for seeds and replications, RTT data file and sensitivity band, SMT profile, connection model, and failure injection (Phase 4.4).

---

## Phase 9: Documentation and claims

### 9.1 Single source for docs (S)
- **Why:** `README.md`, `COMMANDS.md`, `TESTING_README.md` and `SIMULATION_ACCURACY.md` are duplicated in the root and `submission/`, and copies have drifted before.
- **What:** keep one copy in the root, and make `submission/` link to it or generate copies at build time.

### 9.2 Accurate claims (S)
- **What:** remove or qualify wording that outruns the evidence:
  - "high-fidelity", "exact CPU cycle", "accurately simulated";
  - "handles 1,000,000 requests/second" (it is a 50 ms overload burst; sustainable capacity is about 62,700 req/s);
  - "authoritative" measured mixes;
  - "SOTA" labels on the heuristic algorithms.
- Label network, SMT, cloud-hardware and multi-node outputs as **assumption-driven scenario analysis** until Phases 3 and 5 validate them.

### 9.3 Case studies and marketing material (S)
- **Why:** a fictional customer story with invented production metrics would mislead readers, and its impossible numbers (e.g. a 70 ms US–Mumbai round trip, below the 131 ms physical minimum) are easy to spot.
- **What:** publish walkthroughs only as clearly labelled hypothetical scenarios using SDSim's real output and stated limits. Real case studies need a real, consenting user and measured data.

### 9.4 Methodology documentation (S)
- **What:** a short `docs/METHODOLOGY.md` explaining:
  - how service demand (RC-MC) is derived;
  - what the SMT model does and does not capture;
  - the network model and connection assumptions;
  - the terminating vs steady-state experiment types;
  - how to read the accuracy tables.

---

## 10. Suggested order and milestones

| Milestone | Contents | Outcome |
|---|---|---|
| **M1: Clean baseline** (about 1 week) | Phase 1 (all, including 1.7 LC tie-break), 7.1 build/JUnit/CI, 6.1 tolerances, 9.1–9.2 docs, 5.4c | Correct constants, reproducible seeds, automated tests, consistent claims |
| **M2: Statistically sound** (about 2 weeks) | Phase 2 (all), 6.4 provenance | Every number has a CI; algorithm comparisons are paired and corrected |
| **M3: Measured inputs** (2–3 weeks) | 3.1 SMT, 3.2 load-dependent demand, 4.1b time-varying capacity, 3.3 RTT distributions + sensitivity, 3.5 | Main error sources measured; near-saturation capacity error under 10% on held-out loads; HAProxy P99 within tolerance |
| **M4: Single-node validation** (2 weeks) | 5.1, 5.2, 5.5, 6.2, 6.3 | First end-to-end HTTP validation with knee and P99 errors; regression suite in CI |
| **M5: Multi-node validation** (3+ weeks) | 5.3, 5.4, 5.4b, 4.4, 4.5, 3.4 | Policy rankings confirmed against HAProxy on quiet hardware with resolvable CIs, including failure cases |
| **M6: Fidelity and UX** (ongoing) | 4.1–4.3, 4.6, 3.6, Phase 7 remainder, Phase 8, 6.5, 9.4 | Tail sources, dependencies, live view on the real engine, full STRESS-DES report |

The rule from the literature applies at every step: **comparative claims ("policy A beats B") become defensible before absolute ones**, provided they use replicated paired comparisons and at least one is confirmed on a real multi-backend testbed.

---

## 11. Out of scope (for now)

- **Packet-level network simulation** (ns-3 style). Flow- and latency-level modelling is enough for SDSim's questions if calibrated (SimGrid's experience), and packet level costs orders of magnitude in speed.
- **Microarchitectural CPU simulation** (gem5 style). Service demand measured on real hardware gives better accuracy per unit of effort.
- **Cloud provider APIs and auto-scaling against live AWS.** Possible later as a data source (measured RTTs, prices), not as a dependency for running simulations.
