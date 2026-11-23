# SDSim Simulation Accuracy Report

How close SDSim's simulated results are to real measurements, what has been validated, what has not, and how to reproduce every number below.

- **Date of measurements:** 2026-10-26
- **Host:** AMD Ryzen 5 5625U (6 physical cores, 12 hardware threads), Linux (Fedora, kernel 7.1), Oracle JDK 26.0.2
- **Code state:** after the engine bug-fix pass (end-to-end timeouts, response leg, SMT gain fix, nearest-rank percentiles, closed-loop fixes)
- **Runs:** one run of each experiment on one machine, except Section 3 and Section 5 (10 replications each). Single-run figures have no confidence intervals and will vary between runs and hosts.
- **Revision note:** the tolerances in Section 2 are now applied consistently to every verdict. The calibrated-model results are labelled as in-sample fit, not validation. The tail-latency tolerance is marked as a project choice with no published basis. See [`reports/Simulator validation practices.md`](../reports/Simulator%20validation%20practices.md) for the literature behind these corrections.

---

## 1. Summary

| Area | Verdict (against Section 2 tolerances) | Key number |
|---|---|---|
| CPU queueing on one machine, below ~80% load (raw model) | **Passes** | Throughput within ±1.0%, mean response time within −8.6% to −18.2% |
| CPU queueing near saturation (raw model) | **Fails** | Throughput +11.7% to +14.6% (limit ±10%); response time off by up to **−58%** (limit ±20%) |
| CPU queueing, demand calibrated to measured service time | **Good in-sample fit, not validation** | All points within ±15%, but the ×1.137 factor was fitted on this same sweep |
| Maximum concurrent users (P95 ≤ 40 ms) | Raw: **fails** (+14% optimistic); calibrated: matches in-sample | Real 175, raw model 200, calibrated 175 |
| Multi-core validation (10 replications, Student's t) | **Mixed** | Throughput **+13.1% fails** ±10%; mean −11.0%, P50 −16.0%, P95 +0.5%, P99 −5.0% pass |
| SMT (hyperthreading) gain constant for Zen 3 | **Wrong for this host** | Measured +1.5% vs. model's +35% |
| AWS on-demand prices | **Mostly correct** | c6i/r6i exact; m6i −1%; hpc6id about −27% |
| Inter-region network RTTs | **Not verified** | Plausible (1.2–1.7× the speed-of-light minimum) but no measured dataset checked |
| Load-balancing policy **ranking** vs. real HAProxy (heterogeneous backends) | **Partial** | Round robin worst in both, at both loads; Least Connections vs P2C not separable; 2 of 6 pairwise comparisons agree |
| Absolute latency behind a real proxy | **Fails** | Simulated P99 41–91% too low; real system has multi-second congestion episodes the model cannot produce |
| Multi-region / geo-distributed behaviour | **Not validated** | No real-world comparison exists yet |
| "1M req/s" hyperscale benchmark | **Burst, not steady state** | Sustainable capacity is about 62,700 req/s (16× below the offered rate) |

**Bottom line:** below about 80% load, the raw model's CPU-queueing core is credible on this machine: throughput within ±1% and mean response time within ±20%. Near saturation the raw model fails: it is 12–15% optimistic on capacity, which is unsafe for capacity planning. Calibrating demand fixes the fit, but the calibration factor came from the same sweep it was tested on, so it is not validation. Behind a real HAProxy with uneven backends, SDSim reproduces the coarse policy ranking (round robin worst) but not the size of the differences, and it cannot yet tell Least Connections from P2C. Its absolute latencies there are far too optimistic (Section 5). Network, cloud-hardware and multi-region outputs are assumption-driven scenario analysis, not validated predictions.

---

## 2. Accuracy tolerance used

| Metric | Tolerance | Basis |
|---|---|---|
| Throughput, utilization | **±10%** | Upper end of the 5–10% Lazowska et al. report for queueing-network models |
| Capacity (peak throughput, max users) | **No more than 10% optimistic** (one-sided) | Project choice: an optimistic capacity model leads to under-provisioning |
| Mean and median response time | **±20%** | Project choice, inside the 10–30% Lazowska et al. report for mean response time |
| Tail latency (P95/P99) | **±30%** | **Project choice with no published basis.** Lazowska et al. cover mean response time only, and no source sets a tolerance for percentiles. |

Rules applied throughout this report:
- These tolerances were fixed before the verdicts below were assigned, and every verdict uses them. Earlier revisions marked +13% throughput as passing; that was inconsistent and has been corrected.
- A tolerance only means something with the **load level** stated. Near saturation, response time is extremely sensitive to capacity: in Section 4 a 13% capacity error becomes a 58% response-time error at 175 users.
- **Calibration is not validation.** A result counts as validation only if no parameter was fitted to the data it is compared against. Fitted results are reported as "in-sample fit".
- **Verification is not validation.** Checks of the simulator against its own maths (Little's law, the accounting identity, the analytic capacity ceiling) show the code is correct, not that it matches reality.

> Lazowska, Zahorjan, Graham, Sevcik, *Quantitative System Performance: Computer System Analysis Using Queueing Network Models*, Prentice-Hall, 1984, Ch. 1: queueing network models are typically accurate to 5–10% for utilizations and throughputs and 10–30% for response times.

---

## 3. Multi-core validation with confidence intervals

**Source:** `ModelValidationExperiment`, Section 2. The test ran 10 independent repetitions of 6,000 requests on 6 worker threads, with real kernels (50% Read / 30% CRUD / 20% Write) paired against the simulation. Intervals are Student's t 95% intervals (ν = 9, t = 2.262).

| Metric | Physical (this host) | Simulated | Error | Tolerance | Verdict |
|---|---|---|---|---|---|
| Single-thread demand | 3.75 ms | 3.75 ms | 0.00% | n/a | Holds by construction (calibration identity), not evidence |
| Throughput | 1,408.65 ± 20.76 req/s | 1,593.78 ± 14.45 req/s | +13.14% | ±10%, ≤10% optimistic | **Fails** |
| Mean compute time | 4.23 ± 0.06 ms | 3.76 ± 0.03 ms | −11.04% | ±20% | Passes |
| P50 latency | 3.05 ± 0.23 ms | 2.56 ± 0.28 ms | −16.04% | ±20% | Passes |
| P95 latency | 9.09 ± 0.14 ms | 9.14 ± 0.07 ms | +0.48% | ±30% | Passes (not independent; see notes) |
| P99 latency | 10.89 ± 0.78 ms | 10.35 ± 0.06 ms | −4.99% | ±30% | Passes (not independent; see notes) |

Notes:
- The physical mean (4.23 ms) is **12.6% slower** than the analytical service demand (3.75 ms). The model leaves out cache and memory-bus contention under all-core load, so it is consistently optimistic by about 11–13%.
- The good P95/P99 match is **not independent evidence**. The tail is dominated by the Heavy Write kernel, whose cost was calibrated on this same machine.
- The throughput failure and the mean-compute gap have one cause: service demand rises from 3.75 ms (one thread) to 4.2–4.3 ms (all cores busy). This is load-dependent demand, which a constant-demand model cannot represent.
- The simulated intervals come from the same 10 replications; the physical intervals cover run-to-run variance only on this host and JVM.

---

## 4. Concurrent users: real hardware vs. simulation

**Source:** `ConcurrentUserCapacityExperiment` (Example 12).
- **Workload:** N closed-loop users, each sending a request, waiting for the response, thinking Z = 100 ms, and repeating.
- **Server:** a 6-thread pool running the real kernels, compared with a 6-core simulated server.
- **Timing:** 2 s warm-up, then a 6 s measurement window per point.
- **Calibrated model:** service demand scaled ×1.137, the ratio of the measured service time (4.27 ms) at 400 users to the model's (3.75 ms). Because the factor was fitted on this sweep, every calibrated column is **in-sample fit**, not validation.

### 4.1 Throughput and response time

| Users | Real X (req/s) | Real R (ms) | Real P95 (ms) | Raw: X err | Raw: R err | Raw: P95 err | Cal.: X err | Cal.: R err | Cal.: P95 err |
|---|---|---|---|---|---|---|---|---|---|
| 25 | 240.8 | 4.24 | 9.34 | −0.5% | −10.4% | −1.9% | −0.7% | +1.9% | +12.1% |
| 50 | 480.8 | 4.09 | 8.94 | −0.2% | −8.6% | +1.2% | 0.0% | +3.9% | +15.1% |
| 100 | 954.2 | 4.76 | 10.61 | +1.0% | −17.1% | −12.1% | +0.2% | −3.2% | +1.1% |
| 125 | 1,184.0 | 5.45 | 12.24 | +1.0% | −18.2% | −17.5% | 0.0% | +1.4% | −1.6% |
| 150 | 1,376.5 | 8.95 | 18.81 | +3.3% | **−39.0%** | **−38.7%** | −1.0% | +12.9% | +3.7% |
| 175 | 1,412.2 | 23.86 | 33.96 | +12.7% | **−58.4%** | **−45.0%** | +1.0% | −4.9% | −0.4% |
| 200 | 1,425.7 | 40.27 | 49.65 | +11.7% | **−36.5%** | −27.0% | −1.2% | +3.6% | +6.4% |
| 250 | 1,404.3 | 77.88 | 93.30 | +13.9% | −27.6% | −27.1% | +0.9% | −2.1% | −5.2% |
| 300 | 1,403.7 | 113.16 | 132.68 | +14.6% | −23.5% | −25.9% | +1.0% | −1.4% | −5.0% |
| 400 | 1,406.3 | 184.57 | 204.74 | +14.0% | −19.0% | −19.6% | −0.1% | +0.1% | −1.6% |

Errors are simulated relative to real. Bold cells exceed ±30%.

**Raw model** (out-of-sample: nothing was tuned on this data):

| Users | Throughput (±10%) | Mean response (±20%) | P95 (±30%) | Overall |
|---|---|---|---|---|
| 25–125 | Pass (−0.5% to +1.0%) | Pass (−8.6% to −18.2%) | Pass | **Pass** |
| 150 | Pass (+3.3%) | **Fail** (−39.0%) | **Fail** (−38.7%) | **Fail** |
| 175–300 | **Fail** (+11.7% to +14.6%) | **Fail** (−23.5% to −58.4%) | Fail at 175 (−45.0%), pass at 200–300 | **Fail** |
| 400 | **Fail** (+14.0%) | Pass (−19.0%) | Pass (−19.6%) | **Fail** |

**Calibrated model** (in-sample fit): every metric is within ±15% at every population, and throughput within ±1.2%. The factor came from the 400-user point, so the other nine points are predictions from one parameter fitted on the same host, workload and session. That is weak held-out evidence. It shows the queueing logic is sound once demand is right; it does not show the model can predict demand.

### 4.2 Little's law check (X = N / (R + Z))

| Users | Real X | N/(R+Z) | Error | Sim X | N/(R+Z) | Error |
|---|---|---|---|---|---|---|
| 25 | 240.8 | 239.8 | −0.4% | 239.7 | 240.8 | +0.5% |
| 100 | 954.2 | 954.6 | 0.0% | 963.3 | 962.0 | −0.1% |
| 175 | 1,412.2 | 1,412.8 | 0.0% | 1,591.3 | 1,592.0 | 0.0% |
| 400 | 1,406.3 | 1,405.7 | 0.0% | 1,603.3 | 1,602.7 | 0.0% |

All ten points hold within 0.4% on both sides, so the measurement harness and the simulator are internally consistent. This is **verification** of the harness and engine, not validation against reality.

### 4.3 Maximum concurrent users (P95 ≤ 40 ms)

| Method | Max users | First breach |
|---|---|---|
| Real (this machine) | **175** | 200 |
| Simulated, raw | 200 | 250 |
| Simulated, calibrated (in-sample) | **175** | 200 |
| Analytic saturation point N* = (D + Z) · W / D | 147 users (measured D = 4.27 ms) / 166 users (model D = 3.75 ms) | n/a |

| Peak throughput | req/s |
|---|---|
| Real | 1,425.7 |
| Simulated, raw | 1,608.0 (+12.8%, fails the ≤10%-optimistic capacity rule) |
| Simulated, calibrated | 1,426.5 (+0.1%) |

Populations were tested in steps of 25, so "175" means somewhere in 175–199. The raw model's 200 users is about 14% optimistic, which fails the capacity rule.

---

## 5. Load-balancing policy ranking: SDSim vs. real HAProxy

**Question:** if SDSim says one load-balancing policy beats another, does a real proxy agree?

**Source:** `HeterogeneousRankingValidation` driven by `validation/run_ranking_validation.sh`. Raw results, environment record and analysis are in `validation/results/ranking-final/`.

### 5.1 Setup

| Part | Configuration |
|---|---|
| Backends | 3 real HTTP servers (`com.sun.net.httpserver`) with **1, 1 and 2 worker threads**, running the real Read/CRUD/Write kernels. One JVM pinned to CPUs 0, 2, 4, 6 (one thread on each of 4 physical cores; SMT siblings left idle) |
| Proxy | **HAProxy 3.0.30** (official container image), one thread pinned to CPU 8 (affinity verified). Policies: `roundrobin`, `leastconn`, `random(2)` (power of two choices on least load) |
| Load generator | Open-loop Poisson arrivals, pinned to CPUs 10–11. Latency is measured from each request's **scheduled** send time, so client delays cannot hide queueing (no coordinated omission). P99 send lag after warm-up ≤ 2.74 ms |
| Simulation | The identical trace (same seed, arrival times and request types) through SDSim's `RoundRobinAlgorithm`, `LeastConnectionsAlgorithm`, and a power-of-two-choices least-load algorithm matching HAProxy's `random(2)`. **Raw model**: reference demand, nothing fitted to these runs. Servers: one core per worker, no SMT, unbounded queue, negligible network |
| Design | Offered load 550 and 700 req/s × 3 policies × **10 replications**; policy order shuffled per replication; 6,000 requests per run with the first 1,500 excluded as warm-up (a pilot run showed a ~1,250-request start-up transient) |
| Statistics | Per-replication P99; Student-t 95% intervals across replications; pairwise differences with Bonferroni-adjusted 98.33% intervals (3 comparisons) |
| Pass criterion (set before running) | SDSim orders the policies the same way as the real proxy by P99, and every pairwise difference agrees in significance and direction |

Under round robin each backend receives one third of the traffic, so the 1-worker nodes run hottest:

| Offered load | RR small-node utilization (model, 3.75 ms demand) | RR small-node utilization (real, measured demand) | Whole-cluster utilization (real) |
|---|---|---|---|
| 550 req/s | 69% | 76% (4.12 ms) | 57% |
| 700 req/s | 88% | **102%** (4.36 ms): overloaded | 76% |

### 5.2 Results (raw model)

| Load | Policy | Real P99 (95% CI) | Sim P99 (95% CI) | P99 error | Real mean | Sim mean | Mean error |
|---|---|---|---|---|---|---|---|
| 550 | Round robin | 65.85 ± 25.67 ms | 20.75 ± 1.59 ms | −68.5% | 10.00 ms | 5.60 ms | −44.0% |
| 550 | Least connections | 26.87 ± 10.63 ms | 15.77 ± 0.30 ms | −41.3% | 6.39 ms | 4.90 ms | −23.3% |
| 550 | P2C | 29.93 ± 12.24 ms | 15.97 ± 0.28 ms | −46.7% | 6.92 ms | 4.93 ms | −28.8% |
| 700 | Round robin | 488.78 ± 241.80 ms | 53.52 ± 7.02 ms | −89.1% | 155.20 ms | 10.69 ms | −93.1% |
| 700 | Least connections | 217.20 ± 171.48 ms | 19.35 ± 0.78 ms | −91.1% | 48.51 ms | 5.74 ms | −88.2% |
| 700 | P2C | 91.03 ± 108.30 ms | 20.22 ± 0.94 ms | −77.8% | 17.16 ms | 5.82 ms | −66.1% |

Every latency metric fails its tolerance (±20% mean, ±30% P99).

**Ranking by mean P99 (best first):**

| Load | Real | SDSim | Match | Replications where the full order matched |
|---|---|---|---|---|
| 550 req/s | LC < P2C < RR | LC < P2C < RR | Yes | 2 of 10 |
| 700 req/s | P2C < LC < RR | LC < P2C < RR | **No** | 3 of 10 |

With three policies, a random guess matches the full order 1 time in 6 (17%), so per-replication agreement of 20–30% is barely above chance.

**Pairwise P99 differences (first minus second, 98.33% CI):**

| Load | Pair | Real | SDSim | Verdict |
|---|---|---|---|---|
| 550 | RR − LC | +38.98 ± 41.60 ms | +4.98 ± 1.81 ms | Disagree: SDSim significant, real not |
| 550 | RR − P2C | +35.92 ± 43.07 ms | +4.78 ± 1.87 ms | Disagree: SDSim significant, real not |
| 550 | P2C − LC | +3.07 ± 19.10 ms | +0.19 ± 0.31 ms | Agree: neither significant |
| 700 | RR − LC | +271.58 ± 305.21 ms | +34.17 ± 8.67 ms | Disagree: SDSim significant, real not |
| 700 | RR − P2C | +397.74 ± 389.57 ms | +33.30 ± 8.87 ms | **Agree: both significant, same direction** |
| 700 | P2C − LC | −126.17 ± 276.73 ms | +0.87 ± 0.78 ms | Disagree: SDSim significant, real not |

**2 of 6 comparisons agree; the pass criterion is not met.** None of the four disagreements is a contradiction (opposite directions, both significant). In each, SDSim's difference is significant but the real difference is too noisy to confirm. The direction of every round-robin comparison matches: RR is worse in both systems in all four, but the real penalty (36–398 ms) is 7–12× larger than SDSim predicts (5–34 ms).

**Traffic share per backend (mean over replications):**

| Load | Policy | b1 (1 worker) real / sim | b2 (1 worker) real / sim | b3 (2 workers) real / sim |
|---|---|---|---|---|
| 550 | Round robin | 33.3% / 33.3% | 33.3% / 33.3% | 33.3% / 33.3% |
| 550 | Least connections | 31.3% / **38.6%** | 31.4% / 32.9% | 37.3% / **28.5%** |
| 550 | P2C | 32.2% / 31.6% | 29.7% / 31.8% | 38.2% / 36.7% |
| 700 | Round robin | 33.3% / 33.3% | 33.3% / 33.3% | 33.3% / 33.3% |
| 700 | Least connections | 28.1% / **34.1%** | 28.3% / 31.2% | 43.7% / **34.7%** |
| 700 | P2C | 29.6% / 30.3% | 28.4% / 30.4% | 42.1% / 39.3% |

P2C's split matches within 3 points. SDSim's Least Connections sends 34–39% of traffic to the **first** server, a 1-worker node: as much as or more than to the 2-worker node. It breaks ties by always picking the first server in the list. HAProxy's `leastconn` rotates among tied servers and sends clearly the most traffic to the 2-worker node (37–44%).

### 5.3 Why the simulation misses

**1. Service demand rises with load (an input error).** Measured kernel service time per request type:

| Request type | Model | Real at 550 req/s | Real at 700 req/s |
|---|---|---|---|
| Fast Read | 1.63 ms | 2.06 ms (+26%) | 2.15 ms (+32%) |
| Standard CRUD | 4.28 ms | 4.57 ms (+7%) | 4.87 ms (+14%) |
| Heavy Write | 8.28 ms | 8.50 ms (+3%) | 9.08 ms (+10%) |
| Weighted mean | 3.75 ms | 4.12 ms (+10%) | 4.36 ms (+16%) |

At 700 req/s this tips round robin's 1-worker nodes from 88% (model) to 102% (real) utilization, so in reality their queues grow without bound.

**Diagnostic (in-sample, not scored):** re-simulating with demand set to these measured per-type times:

| Load | Policy | Real P99 | Raw sim P99 | Calibrated sim P99 | Calibrated error |
|---|---|---|---|---|---|
| 550 | Round robin | 65.85 ms | 20.75 ms | 25.26 ± 1.77 ms | −61.6% |
| 550 | Least connections | 26.87 ms | 15.77 ms | 16.94 ± 0.38 ms | −36.9% |
| 550 | P2C | 29.93 ms | 15.97 ms | 17.32 ± 0.62 ms | −42.1% |
| 700 | Round robin | 488.78 ms | 53.52 ms | **323.27 ± 87.83 ms** | −33.9% |
| 700 | Least connections | 217.20 ms | 19.35 ms | 28.11 ± 3.41 ms | −87.1% |
| 700 | P2C | 91.03 ms | 20.22 ms | 29.99 ± 3.13 ms | −67.1% |

Correct demand recovers most of round robin's overload at 700 req/s (−89% → −34%). It barely helps Least Connections and P2C, so a second cause dominates there.

**2. Multi-second congestion episodes (missing dynamics).** Real P99 varies enormously between replications of the same configuration:

| Load | Policy | Real P99 per replication (ms) |
|---|---|---|
| 550 | Round robin | 20, 121, 112, 42, 81, 33, 95, 34, 75, 45 |
| 550 | Least connections | 15, 19, 19, 30, 22, 49, 20, 59, 19, 18 |
| 550 | P2C | 18, 16, 16, 34, 24, 44, 23, 28, 23, 72 |
| 700 | Round robin | 895, 688, 682, 580, 600, 290, 82, 53, 940, 80 |
| 700 | Least connections | 41, 154, 649, 319, 627, 44, 87, 41, 189, 21 |
| 700 | P2C | 44, 26, 62, 26, 72, 48, 519, 30, 54, 29 |

Inside the worst Least Connections run at 700 req/s (replication 3), P99 over 500-request windows was 402, 517, 606, 626, 667, 658, 561, 393, 168, 20, 51, 19 ms. During the bad windows, mean per-request service time rose to **6.1–6.6 ms** (about +55% over its normal ~4.0 ms), then fell back to ~4.0–4.5 ms as latency recovered. The best replication stayed at 3.7–4.8 ms and P99 16–28 ms throughout.

So the machine's processing speed itself dropped for seconds at a time. The most likely cause is the 15 W laptop CPU reducing its clock under sustained load (power or thermal limits), but clock frequency was not recorded, so this is unconfirmed. With 1-worker nodes running at 70–100% utilization, a 50% slowdown builds queues that take seconds to drain. SDSim assumes constant service speed, so it cannot produce these episodes. They dominate the real P99 and its variance.

**3. Tie-breaking in Least Connections (a modelling difference).** See the traffic-share table above. A diagnostic variant with HAProxy-style rotating tie-break gave simulated P99 of 14.70 ± 0.50 ms (550) and 18.12 ± 0.79 ms (700). That's a small change, so the tie-break explains the traffic split but not the latency gap.

### 5.4 Verdict

| Claim | Status |
|---|---|
| "Round robin is the worst policy on uneven backends" | **Supported**: worst in both systems in every comparison, significant in the real system at 700 req/s vs P2C |
| "Least Connections and P2C perform similarly" | **Consistent** with the data: SDSim predicts a ≤1 ms gap; the real gap is not significant at either load |
| "SDSim predicts how much better one policy is" | **Not supported**: the real round-robin penalty is 7–12× larger than predicted |
| "SDSim predicts which of LC and P2C wins" | **Not supported**: opposite point estimates at 700 req/s, and neither difference is significant in reality |
| "SDSim predicts absolute P99 behind a real proxy" | **Fails**: −41% to −91% |

### 5.5 Limitations

- **One laptop runs everything:** a 15 W mobile CPU with no control over clock frequency (no root access to fix the governor or disable boost). Clock speed was not logged, so the throttling explanation is inferred from service times.
- **Single-machine networking:** loopback only; no real network, NIC interrupts, or cross-host effects.
- **Backends:** Java `HttpServer` with a small fixed pool per backend; a different server stack may behave differently.
- **Too few replications for the real side:** its between-replication variance is 10–100× the simulator's, so 10 replications cannot resolve differences smaller than about 20–300 ms. Narrowing that needs 30+ replications or a quieter machine.
- **Calibrated diagnostic is in-sample:** it uses service times measured in the same runs it is compared against.

### 5.6 Superseded: `HttpEndToEndValidationExperiment`

An earlier experiment (described in `USER_STORY_2.md`) reported throughput "validated within 8–9%" behind a custom Java proxy. That comparison is not valid:
- **Different workloads:** the real side ran a closed loop (18 clients, at most 18 requests in flight). The simulation used fixed arrivals every 1 ms. The simulated throughput (≈990 req/s) is that hard-coded arrival rate, not a model prediction.
- **Latency:** every metric was 68–76% off.
- **"Protocol tax":** the reported 10–15 ms "protocol tax" is queueing. Real latency matches Little's law for 18 requests in flight (18 / 907 req/s = 19.8 ms vs 19.5 ms measured), and the load generator, proxy and backends shared the same CPUs.
- **Homogeneous backends:** with three identical backends, Least Connections and Round Robin tie in reality, so the test cannot check ranking. The proxy was our own Java code, not HAProxy.

Section 5 replaces it.

---

## 6. SMT (hyperthreading) scaling

**Source:** `ModelValidationExperiment`, Benchmark 2 (micro CRUD kernel, 2,000 operations per worker).

| Workers | Throughput (ops/s) | Per-op latency | Slowdown vs. 1 thread |
|---|---|---|---|
| 1 | 61,906 | 0.0162 ms | 1.000× |
| 3 | 183,505 | 0.0163 ms | 1.012× |
| 6 (all physical cores) | 318,492 | 0.0188 ms | 1.166× |
| 7 (first SMT sibling) | 291,803 | 0.0240 ms | 1.485× |
| 12 (all hardware threads) | 323,118 | 0.0371 ms | 2.299× |

| | Measured | Model (`AMD_ZEN3_MEASURED`) |
|---|---|---|
| Throughput gain, 6 → 12 threads (γ) | **1.015 (+1.5%)** | 1.350 (+35%) |
| Per-thread slowdown at 12 threads | **2.30×** | 1.48× |
| Scaling, 1 → 6 cores | **5.14× (86% efficiency)** | 6.00× (perfect) |

The `AMD_ZEN3_MEASURED` constant does not match this run. The 1.30 gain used for AWS c6i (`INTEL_ICELAKE_PROJECTED`) is an estimate and has never been measured. Caveats: one laptop-class chip, one small kernel, one run; turbo and thermal limits can affect it.

---

## 7. Open-loop saturation sweep (verification, not validation)

**Source:** `ModelValidationExperiment`, Section 3. Fleet: 4× c6i.16xlarge (256 vCPUs). Theoretical capacity is 44,340 req/s (128 physical cores × 3,500 MHz × 1.30 SMT ÷ 13.135 MC per request).

| Offered (req/s) | Goodput (req/s) | Queue drops | P99 (ms) | Mean queue (ms) |
|---|---|---|---|---|
| 15,000 | 14,948 | 0 | 11.44 | 0.00 |
| 40,000 | 38,564 | 0 | 13.86 | 0.00 |
| 44,000 | 42,503 | 0 | 17.70 | 0.76 |
| 50,000 | 43,047 | 0 | 76.68 | 31.00 |
| 60,000 | 43,092 | 2,511 (10.0%) | 106.02 | 58.31 |
| 100,000 | 42,682 | 9,712 (38.9%) | 107.54 | 66.75 |

- Peak goodput is 43,300 req/s, **97.7%** of the simulator's own analytical ceiling.
- The accounting identity (offered = completed + dropped + in flight) held on every row.

This shows the simulator agrees with its own queueing maths. It is **not** a comparison with real cloud hardware.

---

## 8. Network latency model

There was no measured inter-region dataset available to compare against. CloudPing-style sites measure from the viewer's browser, and AWS publishes real region-to-region figures only inside Network Manager. What can be checked is that every calibrated RTT is above the physical minimum (great-circle distance through fiber at about 200,000 km/s, plus 2 ms routing per leg):

| Route | Distance | Physical minimum RTT | Model RTT | Ratio |
|---|---|---|---|---|
| Mumbai – Frankfurt | 6,564 km | 69.6 ms | 115 ms | 1.65× |
| Mumbai – US West | 12,686 km | 130.9 ms | 195 ms | 1.49× |
| Mumbai – US East | 12,854 km | 132.5 ms | 170 ms | 1.28× |
| Mumbai – Singapore | 3,904 km | 43.0 ms | 60 ms | 1.40× |
| Mumbai – Tokyo | 6,720 km | 71.2 ms | 105 ms | 1.47× |
| Mumbai – Ireland | 7,603 km | 80.0 ms | 125 ms | 1.56× |
| Frankfurt – US East | 6,549 km | 69.5 ms | 85 ms | 1.22× |
| Frankfurt – US West | 8,246 km | 86.5 ms | 135 ms | 1.56× |
| Frankfurt – Ireland | 1,088 km | 14.9 ms | 22 ms | 1.48× |
| US East – US West | 3,503 km | 39.0 ms | 65 ms | 1.67× |
| Mumbai – Delhi | 1,148 km | 15.5 ms | 24 ms | 1.55× |

All values are physically possible, and real fiber routes are normally longer than great-circle paths. The specific values still need checking against measured data (e.g. AWS Network Manager → Infrastructure Performance).

---

## 9. AWS pricing constants

| Instance | Code ($/hr) | Published ($/hr) | Gap |
|---|---|---|---|
| c6i.large … c6i.32xlarge | 0.085 … 5.440 | same | 0% |
| r6i.16xlarge / r6i.32xlarge | 4.032 / 8.064 | same | 0% |
| m6i.32xlarge | 6.080 | 6.144 (us-east-1) | −1.0% |
| m6i.16xlarge | 3.040 | about 3.072 (inferred from linear pricing) | about −1.0% |
| hpc6id.32xlarge | 4.400 | about 6.035 (region not confirmed) | about −27% |

---

## 10. "1,000,000 req/s" hyperscale benchmark: what it really is

- Mean request cost: (40 + 220) / 2 = 130 MC, so 37.1 ms of CPU at 3.5 GHz.
- Fleet: 3,584 vCPUs, about 2,330 physical-core equivalents after SMT (× 0.65).
- **Sustainable capacity is about 62,700 req/s.**
- The benchmark offers 1M req/s for about 50 ms (50,000 requests), roughly **16× capacity**. Its results describe how a short overload burst drains, not a fleet serving 1M req/s.

---

## 11. What is and isn't validated

**Validated (on this host, single runs unless stated):**
- Discrete-event CPU queueing below about 80% load, raw model: throughput and mean/P95 response time in the closed-loop sweep
- Mean compute time and P50/P95/P99 latency in the 10-replication multi-core experiment (P95/P99 not independent of calibration)

**Verified (the code matches its own maths):**
- Little's law, the request-accounting identity, and the analytic capacity ceiling

**In-sample fit only:**
- Calibrated-demand results at every load, including the calibrated max-users figure

**Partially validated:**
- Load-balancing policy ranking behind real HAProxy on uneven backends: round robin worst (reproduced); Least Connections vs P2C not separable (Section 5)

**Failed validation:**
- Throughput and capacity near and past saturation (12–15% optimistic, limit 10%)
- Response time from 150 to 300 users in the raw model
- Absolute latency behind a real proxy: P99 41–91% too low, from load-dependent demand and multi-second capacity drops the model cannot represent (Section 5)
- Least Connections traffic split: SDSim's first-server tie-break sends 34–39% of traffic to a 1-worker node; HAProxy sends 28–31%

**Not validated (assumption-driven scenario analysis):**
- Inter-region network RTTs (plausible, unmeasured)
- SMT gains on any cloud CPU; the Zen 3 constant conflicts with this host's measurement
- Memory hierarchy effects (the reason the raw model is about 11–13% optimistic)
- Real web-server overheads: HTTP parsing, network stack, connections, I/O, GC pauses
- Time-varying processing speed (CPU frequency changes, throttling, noisy neighbours)
- Multi-region and geo-distributed behaviour, and policies other than round robin, least connections and P2C
- Per-request RAM footprints (16–64 MB per request is an assumption)

**Recommended next steps:** see [`FUTURE_UPDATES.md`](../FUTURE_UPDATES.md) for the full plan. The most important items:
1. Model load-dependent service demand; calibrate on some loads and validate on others.
2. Replicate every experiment (10+ seeds) and report confidence intervals, including on percentiles.
3. Make SMT gain a measured, workload-specific input, and fix the m6i and hpc6id prices.
4. Source inter-region RTTs from AWS Network Manager plus your own probes, and run ±20% sensitivity sweeps.
5. Model time-varying service speed and load-dependent demand, then re-run the Section 5 HAProxy comparison on a machine with a fixed CPU clock and 30+ replications.
6. Make Least Connections break ties the way HAProxy does (rotate among tied servers).

---

## 12. Reproducing these results

```bash
# Compile (see COMMANDS.md)
javac -d bin --module-path lib/javafx --add-modules javafx.controls,javafx.fxml,javafx.graphics \
      -cp "bin:lib/*:lib/javafx/*:lib/jmh/*" $(find submission -name "*.java")

# Sections 3, 6, 7 (takes several minutes; runs real CPU kernels)
java -cp "bin:lib/*:lib/javafx/*" submission.examples.ModelValidationExperiment

# Section 4 (about 90 s); optional args: [workers] [thinkMs] [slaP95Ms]
java -cp "bin:lib/*:lib/javafx/*" submission.examples.ConcurrentUserCapacityExperiment

# Section 5 (about 15 min; needs podman or docker for the official HAProxy image, and taskset).
# Defaults assume 6 cores with adjacent SMT siblings; see the script header to change core assignments.
RATES="550 700" REPS=10 REQUESTS=6000 WARMUP=1500 validation/run_ranking_validation.sh
# Re-run only the analysis on stored results:
java -cp "bin:lib/*:lib/jmh/*" submission.examples.HeterogeneousRankingValidation analyze validation/results/ranking-final 1,1,2 1500

# Engine invariants and regression tests
java -cp "bin:lib/*:lib/javafx/*" submission.ModelInvariantTests
```

Close other CPU-heavy programs before running the physical experiments; they compete for the same cores.

---

## Sources

- Full literature review behind the tolerances and corrections: [`reports/Simulator validation practices.md`](../reports/Simulator%20validation%20practices.md)

- Lazowska et al., *Quantitative System Performance*: [Chapter 1](https://homes.cs.washington.edu/~lazowska/qsp/Images/Chap_01.pdf), [Chapter 3: Fundamental Laws](https://homes.cs.washington.edu/~lazowska/qsp/Images/Chap_03.pdf), [ACM listing](https://dl.acm.org/citation.cfm?id=2971)
- Little's law in load testing: [vinsguru](https://blog.vinsguru.com/jmeter-performance-testing-application-of-littles-law-to-workload-models/), [PerfMatrix](https://perfmatrix.com/littles-law-in-performance-testing/), [Virtual Users Calculator](https://jmeter.ai/calculators/virtual-users/), [How to Emulate Web Traffic (arXiv)](https://arxiv.org/pdf/1607.05356)
- EC2 pricing: [m6i.32xlarge (Vantage)](https://instances.vantage.sh/aws/ec2/m6i.32xlarge), [cloudprice.net](https://cloudprice.net/aws/ec2/instances/m6i.32xlarge), [hpc6id.32xlarge (Vantage)](https://instances.vantage.sh/aws/ec2/hpc6id.32xlarge), [Economize](https://www.economize.cloud/resources/aws/pricing/ec2/hpc6id.32xlarge/)
- Inter-region latency (no usable dataset found): [cloudping.info](https://cloudping.info/), [AWS: Monitoring Global Network Performance](https://aws.amazon.com/blogs/networking-and-content-delivery/monitoring-aws-global-network-performance/)
