# Architectural Walkthrough: Sizing a 100,000-User E-Commerce Flash Promotion with SDSim

> **Revision note (2026-10-26).** An earlier version of this walkthrough overstated what SDSim had validated. It claimed throughput was "validated" against real HTTP services and that a 10–15 ms "HTTP protocol tax" had been measured. It said SDSim's Least Connections "accurately reflects reverse proxy behavior", and that simulation "eliminated speculative cloud testing bills". It also implied that read replicas and asynchronous ordering were simulated. Those claims are corrected below. The architecture scorecard is unchanged: it reproduces exactly with the current code. Section 2 now reports a proper comparison against a real HAProxy. Full details are in [`SIMULATION_ACCURACY.md`](SIMULATION_ACCURACY.md), Section 5.

This is a **hypothetical scenario** that shows how SDSim can screen architecture options. The organisation, traffic figures and SLAs are illustrative. Every number quoted from SDSim is real program output.

- **Scenario:** sizing global application-tier capacity for a 100,000-shopper flash promotion
- **Traffic model:** 100,000 concurrent shopping sessions with 4.0 s think time, giving 25,000 req/s nominal and 35,000 req/s at peak surge
- **Workload mix:** 60% catalog browse/search, 25% cart update, 15% checkout with cryptographic signature (weighted mean demand 11.506 RC-MC, 3.29 ms at 3.5 GHz)
- **Compute budget:** 512 vCPUs (256 physical cores) and 1,024 GB RAM on AWS `c6i` instances, $15,885/month at on-demand list price
- **Target SLAs:** P95 ≤ 30 ms, P99 ≤ 50 ms, pass rate ≥ 99.9%
- **Programs used:**
  - [`EcommerceGlobalCapacityPlanner.java`](submission/examples/EcommerceGlobalCapacityPlanner.java): discrete-event architecture comparison
  - [`RegionalTieredPeakEwmaP2CAlgorithm.java`](submission/RegionalTieredPeakEwmaP2CAlgorithm.java): nearest-region routing, then Peak-EWMA P2C within the region
  - [`HeterogeneousRankingValidation.java`](submission/examples/HeterogeneousRankingValidation.java) with [`validation/run_ranking_validation.sh`](validation/run_ranking_validation.sh): SDSim vs. real HAProxy
  - [`HttpEndToEndValidationExperiment.java`](submission/examples/HttpEndToEndValidationExperiment.java): an earlier, superseded comparison (see Section 2.3)

---

## 1. The design question: three 512-vCPU architectures

Shoppers are split 40% North America, 30% Europe and 30% Asia-Pacific. The compute budget is fixed:
$$\text{Monthly cost} = 512\text{ vCPUs} \times \$0.0425 \times 730\text{ h} = \$15{,}884.80$$

Three options:

1. **Iteration 1, central monolith:** 8× 64-vCPU `c6i.16xlarge` in `us-east-1`, with [`LeastConnectionsAlgorithm`](submission/LeastConnectionsAlgorithm.java).
   *Argument:* keeping compute next to the primary database simplifies connection pools and avoids replication lag.
2. **Iteration 2, regional compute with synchronous database writes:** 16× 32-vCPU `c6i.8xlarge` across 5 regions (4 US-East, 2 US-West, 5 Frankfurt, 3 Tokyo, 2 Mumbai), with [`GeoProximityAlgorithm`](submission/GeoProximityAlgorithm.java). Checkout writes go synchronously to the primary database in US-East.
3. **Iteration 3, regional compute with asynchronous checkout:** the same 16-instance fleet with [`RegionalTieredPeakEwmaP2CAlgorithm`](submission/RegionalTieredPeakEwmaP2CAlgorithm.java). Reads use local replicas, and checkouts are acknowledged after a regional durable write, then replicated to the primary asynchronously.

---

## 2. How far can SDSim be trusted for this?

### 2.1 What is validated (from `SIMULATION_ACCURACY.md`)

- **One machine, below ~80% load:** CPU queueing is within tolerance (throughput ±1%, mean response time within ±20%).
- **Near saturation:** SDSim is 12–15% optimistic on capacity, and response time can be off by up to 58%.
- **Network:** inter-region round-trip times are plausible (above the speed-of-light minimum) but **not measured**.
- **Databases, replication, queues and I/O are not modelled.**

### 2.2 Load-balancing policies vs. a real HAProxy

To test whether SDSim ranks routing policies correctly, the same request traces were run through:
- **Real:** HAProxy 3.0.30 in front of three real HTTP backends with 1, 1 and 2 worker threads;
- **Simulated:** SDSim's matching algorithms.

The test covered `roundrobin`, `leastconn` and `random(2)` (P2C) at 550 and 700 req/s, with 10 replications each, every component pinned to its own CPU cores, and an open-loop load generator.

| Load | Policy | Real P99 (95% CI) | SDSim P99 | Error |
|---|---|---|---|---|
| 550 req/s | Round robin | 65.9 ± 25.7 ms | 20.8 ms | −69% |
| 550 req/s | Least connections | 26.9 ± 10.6 ms | 15.8 ms | −41% |
| 550 req/s | P2C | 29.9 ± 12.2 ms | 16.0 ms | −47% |
| 700 req/s | Round robin | 489 ± 242 ms | 53.5 ms | −89% |
| 700 req/s | Least connections | 217 ± 171 ms | 19.4 ms | −91% |
| 700 req/s | P2C | 91 ± 108 ms | 20.2 ms | −78% |

What this shows:
- **Round robin is the worst policy on uneven backends in both systems.** SDSim gets this right.
- **SDSim underestimates how much worse round robin is** by 7–12×.
- **SDSim cannot tell Least Connections from P2C.** It predicts a gap under 1 ms. The real systems' order flipped between the two loads, and neither real difference was statistically significant.
- **Absolute P99 behind a real proxy is 41–91% too optimistic.** Real per-request processing time rose with load (+10–16%). The real system also had multi-second episodes where processing slowed by about 50%, probably from the laptop CPU throttling. SDSim models neither.
- **SDSim's Least Connections breaks ties differently from HAProxy's.** SDSim always picks the first server; HAProxy rotates among tied servers. SDSim therefore sends more traffic to a small backend than HAProxy does.

In short, SDSim's coarse ranking held up against a real proxy, but its latency magnitudes did not.

### 2.3 Superseded experiment: `HttpEndToEndValidationExperiment`

The first version of this walkthrough relied on this experiment. Its conclusions do not hold:
- **The throughput "match" is a hard-coded constant.** The real side ran a closed loop with 18 clients (at most 18 requests in flight). The simulation used fixed arrivals every 1 ms, so the simulated ~990 req/s is that arrival rate, not a model prediction.
- **Latency was 68–76% off on every metric.**
- **The "10–15 ms protocol tax" is queueing, not protocol cost.** Real latency follows Little's law for 18 requests in flight (18 / 907 req/s ≈ 19.8 ms, against 19.5 ms measured). The load generator, proxy and backends also shared the same CPUs. Connections are reused, and loopback TCP handshakes take microseconds.
- **It could not test ranking.** With three identical backends, Least Connections and Round Robin tie in reality (19.5 vs 19.3 ms mean). An even 33/33/33 traffic split is also what Round Robin produces. The proxy was our own Java code, not HAProxy.

---

## 3. Scorecard from `EcommerceGlobalCapacityPlanner`

A shared trace of **50,000 requests** was simulated for each architecture at nominal load (25,000 req/s) and at surge (35,000 req/s):

```bash
java -cp "bin:lib/*:lib/javafx/*" submission.examples.EcommerceGlobalCapacityPlanner
```

```text
====================================================================================================================
Architecture Design                    Nominal P99   Surge P99  Pass Rate Cluster Load   Monthly Cost SLA Status
--------------------------------------------------------------------------------------------------------------------
Iter 1: Central Monolith (US-East)       177.82 ms   177.84 ms     100.0%        18.3% $     15,885/mo   REJECTED (FAIL)
Iter 2: Edge Compute + Sync DB Writes    179.32 ms   179.34 ms     100.0%        21.4% $     15,885/mo   REJECTED (FAIL)
Iter 3: Geo-Edge + Async Ingest + P2C     11.68 ms    11.72 ms     100.0%        21.5% $     15,885/mo   APPROVED (PASS)
====================================================================================================================
```

Per-region results at surge (35,000 req/s):
```text
Architecture Design                    Throughput  P50 Lat   P95 Lat   P99 (All)  US P99    EU P99    APAC P99  SLA Status
Iter 1: Central Monolith (US-East)       28,523 r/s  86.66 ms 171.89 ms 177.84 ms  74.45 ms  95.08 ms 179.39 ms BREACH
Iter 2: Edge Compute + Sync DB Writes    33,373 r/s   3.36 ms  96.21 ms 179.34 ms  75.95 ms  96.58 ms 180.89 ms BREACH
Iter 3: Geo-Edge + Async Ingest + P2C    33,373 r/s   3.37 ms  10.34 ms  11.72 ms  11.80 ms  11.61 ms  11.70 ms PASS
```

### What was actually simulated

These details decide how much weight each result can carry:
- **All three iterations run at 18–22% CPU load.** That's far below the region where SDSim's queueing errors grow, and the CPU is never the bottleneck. **The differences between them come almost entirely from network round-trip times.**
- **Iteration 2's database write is not simulated.** After the simulation finishes, the planner adds the round trip from the serving region to US-East to the latency of each checkout ([`EcommerceGlobalCapacityPlanner.java:290`](submission/examples/EcommerceGlobalCapacityPlanner.java#L290)). The wait never occupies a core or a connection, so it cannot cause queueing or timeouts. Checkouts are identified by `complexity > 20.0`, which misclassifies a small fraction of requests because request sizes vary by ±15%.
- **Iteration 3's read replicas and asynchronous checkout are not modelled.** Iteration 3 differs from Iteration 2 only in that no database round trip is added, plus a different routing algorithm. Replication lag, regional write buffers and the eventual reconciliation do not exist in the simulation.
- **The routing algorithm changes together with the architecture,** so this comparison says nothing about P2C versus Geo-Proximity. At about 21% load, both pick the nearest region almost every time.
- **The network figures are unvalidated inputs.** US-East to Mumbai (170 ms) is a documented estimate. US-East to Tokyo (about 152 ms) has no documented value, so the model computes it as 1.35 × the great-circle fiber round trip. Neither is a measurement.

---

## 4. What the results establish

### A. Distance sets a floor that a central deployment cannot beat (sound)
Iteration 1 runs at 18% CPU load, yet European P99 is 95 ms and Asia-Pacific P99 is 179 ms. That's network round-trip time, not compute. Even the speed-of-light minimum from US-East to Mumbai is about 132 ms round trip, so a single-region deployment cannot meet a 50 ms P99 for distant users. This conclusion depends only on physics and on round-trip figures being roughly right, so it is robust.

### B. Synchronous cross-region writes put the round trip back on the critical path (sound, but arithmetic)
In Iteration 2, regional serving drops median latency to 3.4 ms. But adding the round trip to US-East to each checkout lifts European P99 to 96.6 ms and Asia-Pacific P99 to 180.9 ms. The conclusion is correct and well known, but the simulator contributes little here: it is the round-trip time added to 15% of requests. Because the write wait is not simulated, any effect it would have on queueing or concurrency is missing.

### C. Asynchronous checkout meets the latency SLA, if it is correct and affordable (an assumption, not a result)
Iteration 3's 11.7 ms P99 in every region is what you get when **no** cross-region round trip is on the request path. The simulation shows the latency benefit of taking the database write off the critical path. It does not show that the asynchronous design is feasible, consistent, or free of its own latency (regional durable writes, replication, reconciliation). Those need their own design and testing.

---

## 5. What this does NOT model

1. **Databases, replicas and queues:** no read-replica lag, write-buffer latency, replication, or reconciliation of asynchronous orders (payment validation, inventory, compensating transactions).
2. **Last-mile internet:** mobile and home connections add roughly 20–60 ms that is not modelled. The SLAs above would have to account for it.
3. **HTTP and connection costs:** new TCP and TLS connections cost extra round trips; SDSim charges one round trip per request.
4. **Variable server speed:** CPU throttling, noisy neighbours, GC pauses. In the HAProxy comparison these produced multi-second congestion episodes that SDSim cannot reproduce (Section 2.2).
5. **Measured network data:** round-trip times are documented estimates with no measured distributions or tails.

---

## 6. Practical conclusion

Used carefully, SDSim did two useful things in this scenario:

1. **It screened the options quickly.** In seconds, it showed that a single-region deployment and synchronous cross-region writes put 95–180 ms of network round trip on many users' requests. Those conclusions rest mainly on physics and arithmetic, so they are robust despite SDSim's validation gaps.
2. **It pointed engineering effort in the right direction:** taking the cross-region database write off the checkout path is what matters, not the choice of routing algorithm.

What it did not do:
- It did not prove Iteration 3 will meet the SLA in production.
- It did not replace load testing.
- It did not show that P2C routing contributed anything.

Before committing to Iteration 3, the team should:
1. **Load test it for real:** build the asynchronous checkout path and run a scaled-down regional deployment with an open-loop generator.
2. **Measure the inputs:** real inter-region round-trip distributions, and per-request processing time on the target instances.
3. **Check the routing choice on real infrastructure:** the HAProxy comparison above shows SDSim can be trusted for "round robin is worst on uneven servers", not for fine distinctions between better policies.
