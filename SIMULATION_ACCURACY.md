# JPLB Simulation Accuracy Report

How close JPLB's simulated results are to real measurements, what has been validated, what has not, and how to reproduce every number below.

- **Date of measurements:** 2026-10-26
- **Host:** AMD Ryzen 5 5625U (6 physical cores, 12 hardware threads), Linux (Fedora, kernel 7.1), Oracle JDK 26.0.2
- **Code state:** after the engine bug-fix pass (end-to-end timeouts, response leg, SMT gain fix, nearest-rank percentiles, closed-loop fixes)
- **Runs:** one run of each experiment on one machine; numbers will vary somewhat between runs and hosts

---

## 1. Summary

| Area | Verdict | Key number |
|---|---|---|
| CPU queueing on one machine, below ~80% load | **Accurate** | Throughput within ±1%, mean response time within −10% to −18% |
| CPU queueing near saturation (raw model) | **Not accurate** | Response time off by up to **−58%** (model overestimates capacity by ~13%) |
| CPU queueing, demand calibrated to measured service time | **Accurate at every load** | All points within ±15%, throughput within ±1.2% |
| Maximum concurrent users (P95 ≤ 40 ms) | Raw: **+14% too optimistic**; calibrated: **exact** | Real 175, raw model 200, calibrated 175 |
| Multi-core validation (10 repetitions, Student's t) | **Within tolerance** | Throughput +13.1%, mean −11.0%, P50 −16.0%, P95 +0.5%, P99 −5.0% |
| SMT (hyperthreading) gain constant for Zen 3 | **Wrong for this host** | Measured +1.5% vs. model's +35% |
| AWS on-demand prices | **Mostly correct** | c6i/r6i exact; m6i −1%; hpc6id about −27% |
| Inter-region network RTTs | **Not verified** | Plausible (1.2–1.7× the speed-of-light minimum) but no measured dataset checked |
| Multi-server / distributed behaviour, load-balancer algorithms vs. real LBs | **Not validated** | No real-world comparison exists yet |
| "1M req/s" hyperscale benchmark | **Burst, not steady state** | Sustainable capacity is about 62,700 req/s (16× below the offered rate) |

**Bottom line:** the simulator's CPU-queueing core is credible on this machine: ±15% everywhere once service demand is calibrated, and ±20% below 80% load without calibration. Network, cloud-hardware and multi-node claims are still assumptions.

---

## 2. Accuracy tolerance used

| Metric | Tolerance | Basis |
|---|---|---|
| Throughput, utilization | **±10%** | Lazowska et al. expect 5–10% from queueing-network models |
| Mean response time | **±20%** | Project choice; inside Lazowska et al.'s 10–30% range |
| Tail latency (P95/P99) | **±30%** | Upper end of Lazowska et al.'s response-time range; tails are inherently noisier |

Tolerances only mean something if the **load level** is stated. Near saturation, response time is extremely sensitive to capacity: in Section 4 a 13% capacity error becomes a 58% response-time error at 175 users.

> Lazowska, Zahorjan, Graham, Sevcik, *Quantitative System Performance: Computer System Analysis Using Queueing Network Models*, Prentice-Hall, 1984, Ch. 1: queueing network models are typically accurate to 5–10% for utilizations and throughputs and 10–30% for response times.

---

## 3. Multi-core validation with confidence intervals

**Source:** `ModelValidationExperiment`, Section 2. The test ran 10 independent repetitions of 6,000 requests on 6 worker threads, with real kernels (50% Read / 30% CRUD / 20% Write) paired against the simulation. Intervals are Student's t 95% intervals (ν = 9, t = 2.262).

| Metric | Physical (this host) | Simulated | Error | Verdict |
|---|---|---|---|---|
| Single-thread demand | 3.75 ms | 3.75 ms | 0.00% | Holds by construction (calibration identity), not evidence |
| Throughput | 1,408.65 ± 20.76 req/s | 1,593.78 ± 14.45 req/s | +13.14% | Within 15% |
| Mean compute time | 4.23 ± 0.06 ms | 3.76 ± 0.03 ms | −11.04% | Within 15% |
| P50 latency | 3.05 ± 0.23 ms | 2.56 ± 0.28 ms | −16.04% | Within 20% |
| P95 latency | 9.09 ± 0.14 ms | 9.14 ± 0.07 ms | +0.48% | Within 20% |
| P99 latency | 10.89 ± 0.78 ms | 10.35 ± 0.06 ms | −4.99% | Within 20% |

Notes:
- The physical mean (4.23 ms) is **12.6% slower** than the analytical service demand (3.75 ms). The model leaves out cache and memory-bus contention under all-core load, so it is consistently optimistic by about 11–13%.
- The good P95/P99 match is **not independent evidence**. The tail is dominated by the Heavy Write kernel, whose cost was calibrated on this same machine.

---

## 4. Concurrent users: real hardware vs. simulation

**Source:** `ConcurrentUserCapacityExperiment` (Example 12).
- **Workload:** N closed-loop users, each sending a request, waiting for the response, thinking Z = 100 ms, and repeating.
- **Server:** a 6-thread pool running the real kernels, compared with a 6-core simulated server.
- **Timing:** 2 s warm-up, then a 6 s measurement window per point.
- **Calibrated model:** service demand scaled ×1.137, the ratio of the measured service time (4.27 ms) to the model's (3.75 ms).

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

- **Raw model:** throughput within ±15% everywhere. Mean response time is within ±20% only up to 125 users (about 80% CPU load) and fails from 150 to 300 users.
- **Calibrated model:** every metric within ±15% at every population; throughput within ±1.2%. The calibration factor came from the 400-user run of the same sweep, so the other nine points are predictions from a single fitted parameter, not a fully independent test.

### 4.2 Little's law check (X = N / (R + Z))

| Users | Real X | N/(R+Z) | Error | Sim X | N/(R+Z) | Error |
|---|---|---|---|---|---|---|
| 25 | 240.8 | 239.8 | −0.4% | 239.7 | 240.8 | +0.5% |
| 100 | 954.2 | 954.6 | 0.0% | 963.3 | 962.0 | −0.1% |
| 175 | 1,412.2 | 1,412.8 | 0.0% | 1,591.3 | 1,592.0 | 0.0% |
| 400 | 1,406.3 | 1,405.7 | 0.0% | 1,603.3 | 1,602.7 | 0.0% |

All ten points hold within 0.4% on both sides, so the measurement harness and the simulator are internally consistent.

### 4.3 Maximum concurrent users (P95 ≤ 40 ms)

| Method | Max users | First breach |
|---|---|---|
| Real (this machine) | **175** | 200 |
| Simulated, raw | 200 | 250 |
| Simulated, calibrated | **175** | 200 |
| Analytic saturation point N* = (D + Z) · W / D | 147 users (measured D = 4.27 ms) / 166 users (model D = 3.75 ms) | n/a |

| Peak throughput | req/s |
|---|---|
| Real | 1,425.7 |
| Simulated, raw | 1,608.0 (+12.8%) |
| Simulated, calibrated | 1,426.5 (+0.1%) |

Populations were tested in steps of 25, so "175" means somewhere in 175–199.

---

## 5. SMT (hyperthreading) scaling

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

## 6. Open-loop saturation sweep (internal consistency)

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

## 7. Network latency model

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

## 8. AWS pricing constants

| Instance | Code ($/hr) | Published ($/hr) | Gap |
|---|---|---|---|
| c6i.large … c6i.32xlarge | 0.085 … 5.440 | same | 0% |
| r6i.16xlarge / r6i.32xlarge | 4.032 / 8.064 | same | 0% |
| m6i.32xlarge | 6.080 | 6.144 (us-east-1) | −1.0% |
| m6i.16xlarge | 3.040 | about 3.072 (inferred from linear pricing) | about −1.0% |
| hpc6id.32xlarge | 4.400 | about 6.035 (region not confirmed) | about −27% |

---

## 9. "1,000,000 req/s" hyperscale benchmark: what it really is

- Mean request cost: (40 + 220) / 2 = 130 MC, so 37.1 ms of CPU at 3.5 GHz.
- Fleet: 3,584 vCPUs, about 2,330 physical-core equivalents after SMT (× 0.65).
- **Sustainable capacity is about 62,700 req/s.**
- The benchmark offers 1M req/s for about 50 ms (50,000 requests), roughly **16× capacity**. Its results describe how a short overload burst drains, not a fleet serving 1M req/s.

---

## 10. What is and isn't validated

**Validated (on this host):**
- Discrete-event CPU queueing: throughput, mean and tail response time under open and closed workloads
- Little's law and request accounting
- Maximum concurrent users under a latency SLA, once service demand is calibrated

**Not validated:**
- Inter-region network RTTs (plausible, unmeasured)
- SMT gains on any cloud CPU; the Zen 3 constant conflicts with this host's measurement
- Memory hierarchy effects (the reason the raw model is about 11–13% optimistic)
- Real web-server overheads: HTTP parsing, network stack, connections, I/O, GC pauses
- Multi-server and distributed behaviour, and the routing algorithms compared with production load balancers
- Per-request RAM footprints (16–64 MB per request is an assumption)

**Recommended next steps:**
1. Replace the fixed SMT constant with a value measured at runtime (the concurrency sweep already measures it).
2. Fix the m6i and hpc6id prices.
3. Measure inter-region RTTs from EC2 (or Network Manager) and update `Location.getRegionalRttProfile`.
4. Validate end to end against a real HTTP service driven by a load generator (k6/JMeter/wrk), first on one node, then on several behind a real load balancer.

---

## 11. Reproducing these results

```bash
# Compile (see COMMANDS.md)
javac -d bin --module-path lib/javafx --add-modules javafx.controls,javafx.fxml,javafx.graphics \
      -cp "bin:lib/*:lib/javafx/*:lib/jmh/*" $(find submission -name "*.java")

# Sections 3, 5, 6 (takes several minutes; runs real CPU kernels)
java -cp "bin:lib/*:lib/javafx/*" submission.examples.ModelValidationExperiment

# Section 4 (about 90 s); optional args: [workers] [thinkMs] [slaP95Ms]
java -cp "bin:lib/*:lib/javafx/*" submission.examples.ConcurrentUserCapacityExperiment

# Engine invariants and regression tests
java -cp "bin:lib/*:lib/javafx/*" submission.ModelInvariantTests
```

Close other CPU-heavy programs before running the physical experiments; they compete for the same cores.

---

## Sources

- Lazowska et al., *Quantitative System Performance*: [Chapter 1](https://homes.cs.washington.edu/~lazowska/qsp/Images/Chap_01.pdf), [Chapter 3: Fundamental Laws](https://homes.cs.washington.edu/~lazowska/qsp/Images/Chap_03.pdf), [ACM listing](https://dl.acm.org/citation.cfm?id=2971)
- Little's law in load testing: [vinsguru](https://blog.vinsguru.com/jmeter-performance-testing-application-of-littles-law-to-workload-models/), [PerfMatrix](https://perfmatrix.com/littles-law-in-performance-testing/), [Virtual Users Calculator](https://jmeter.ai/calculators/virtual-users/), [How to Emulate Web Traffic (arXiv)](https://arxiv.org/pdf/1607.05356)
- EC2 pricing: [m6i.32xlarge (Vantage)](https://instances.vantage.sh/aws/ec2/m6i.32xlarge), [cloudprice.net](https://cloudprice.net/aws/ec2/instances/m6i.32xlarge), [hpc6id.32xlarge (Vantage)](https://instances.vantage.sh/aws/ec2/hpc6id.32xlarge), [Economize](https://www.economize.cloud/resources/aws/pricing/ec2/hpc6id.32xlarge/)
- Inter-region latency (no usable dataset found): [cloudping.info](https://cloudping.info/), [AWS: Monitoring Global Network Performance](https://aws.amazon.com/blogs/networking-and-content-delivery/monitoring-aws-global-network-performance/)
