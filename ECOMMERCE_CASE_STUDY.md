# Architectural Case Study: Global E-Commerce Platform Sizing & End-to-End HTTP Validation

> **Revision note (2026-10-26).** Earlier versions of this case study made claims that don't hold:
> - that throughput was "validated within 9.12%" against real HTTP services;
> - that SDSim's Least Connections "faithfully reproduces" reverse-proxy behaviour;
> - that a 10–15 ms "HTTP protocol tax" had been proven;
> - that read replicas, asynchronous ordering and P2C smoothing were simulated.
>
> Sections 2, 3, 5 and 6 are corrected below. The scorecard figures are genuine program output. For the corrected walkthrough of this scenario see [`USER_STORY_2.md`](USER_STORY_2.md); for measured accuracy, including a comparison against real HAProxy, see [`SIMULATION_ACCURACY.md`](SIMULATION_ACCURACY.md), Section 5.

This is a hypothetical scenario; the organisation, traffic and SLAs are illustrative.

- **Scenario:** Sizing a global retail platform for a peak flash promotional event
- **Shopper Population:** 100,000 concurrent active shoppers ($Z = 4.0\text{ s}$ think time) generating $25{,}000\text{ req/s}$ sustained nominal, surging to $35{,}000\text{ req/s}$ (+40% surge buffer)
- **Workload Mixture:** 3-tier e-commerce transaction mix ($60\%$ Catalog Browse & Search, $25\%$ Cart Mutation, $15\%$ Order Checkout & Signature; weighted mean $\bar{D} = 11.506\text{ RC-MC}$)
- **Geographic Footprint:** $40\%$ North America (US-East / US-West), $30\%$ Europe (Frankfurt), $30\%$ Asia-Pacific (Tokyo / Mumbai)
- **Compute Budget:** 512 vCPUs (256 physical cores), 1,024 GB RAM on AWS `c6i` compute instances ($\$15{,}885\text{ / month}$ on-demand)
- **Production SLAs:** $\text{P95} \le 30\text{ ms}$, $\text{P99} \le 50\text{ ms}$, Client Availability $\ge 99.9\%$
- **Validation Tools:**
  - [`HttpEndToEndValidationExperiment.java`](submission/examples/HttpEndToEndValidationExperiment.java)
  - [`EcommerceGlobalCapacityPlanner.java`](submission/examples/EcommerceGlobalCapacityPlanner.java)
  - [`RegionalTieredPeakEwmaP2CAlgorithm.java`](submission/RegionalTieredPeakEwmaP2CAlgorithm.java)

---

## 1. Executive Summary & Problem Framing

A global e-commerce retail enterprise is preparing for an annual flash-crowd shopping event. Business projections forecast 100,000 concurrent active shoppers browsing items, updating shopping carts, and placing checkout orders across three primary global operating theaters: North America, Europe, and Asia-Pacific.

The infrastructure and platform engineering teams must answer three fundamental engineering questions:

1. **How accurate is discrete-event simulation compared to a real HTTP service?** Can the SDSim simulator be trusted to reflect real TCP sockets, HTTP/1.1 protocol overhead, and reverse proxy routing before sizing production fleets?
2. **Can a single centralized monolith satisfy global tail-latency SLAs?** Or does the physical speed of light in fiber force compute to the edge?
3. **If compute is distributed globally, what happens to database writes?** Does moving compute to regional edge nodes solve latency if checkout transactions must synchronously commit to a central primary database?

---

## 2. End-to-End Physical Validation: Real HTTP Service vs. Discrete-Event Simulation

[`HttpEndToEndValidationExperiment.java`](submission/examples/HttpEndToEndValidationExperiment.java) runs real Java `HttpServer` backends over loopback TCP, driven by concurrent `HttpClient` virtual clients, next to a SDSim simulation using the same request mix and CPU work. **It does not run the same workload on both sides** (see the corrected findings below), so it is a demonstration rather than a validation.

Run command:
```bash
java -cp "bin:lib/*:lib/javafx/*" submission.examples.HttpEndToEndValidationExperiment
```

### Stage 1: Single-Node Physical HTTP Baseline
- **Physical Setup:** 1 real `HttpServer` on port 18081 backed by 4 worker threads, driven by 12 concurrent asynchronous HTTP virtual clients issuing 600 requests with calibrated microbenchmark compute kernels.
- **Results:**
  - Real HTTP Throughput: $562.4\text{ req/s}$ (Mean Latency: $21.12\text{ ms}$, P50: $15.76\text{ ms}$, P99: $140.47\text{ ms}$)
  - Simulated DES Throughput: $977.8\text{ req/s}$ (Mean Latency: $8.26\text{ ms}$, P50: $8.53\text{ ms}$, P99: $16.39\text{ ms}$)
- **Root Cause Analysis:** On a single saturated node, real HTTP introduces physical TCP 3-way handshakes, HTTP request line and header serialization, socket buffer management, and OS kernel thread context switching. Under 12 concurrent clients contending for 4 worker threads, queueing delays and socket scheduling add $\approx 12\text{--}15\text{ ms}$ of baseline latency that a pure discrete-event CPU-and-network model treats as instantaneous queue entry.

### Stage 2: 3-Node Real HTTP Cluster Behind Reverse Proxy Load Balancer
- **Physical Setup:** 3 real HTTP backend servers (ports 18081, 18082, 18083) fronted by a dedicated HTTP Reverse Proxy / Load Balancer on port 18080. 18 concurrent virtual clients issue 900 requests.

```text
------------------------------------------------------------------------------------------------------------------
COMPARATIVE VALIDATION MATRIX: Stage 2A: 3-Node Cluster (Least Connections)
------------------------------------------------------------------------------------------------------------------
Performance Metric     | Real HTTP Service  | SDSim DES Simulation | Rel Error    | Validation Status
------------------------------------------------------------------------------------------------------------------
Throughput (req/s)     | 907.1 r/s          | 989.8 r/s          |       9.12% | VALIDATED (<= 15%)
Mean Response Time     | 19.52 ms           | 4.96 ms            |      74.61% | OUTSIDE TOL (> 20%)
P50 Median Latency     | 18.92 ms           | 5.28 ms            |      72.10% | OUTSIDE TOL (> 20%)
P90 Latency            | 29.01 ms           | 9.28 ms            |      68.01% | OUTSIDE TOL (> 25%)
P99 Tail Latency       | 39.38 ms           | 9.28 ms            |      76.44% | OUTSIDE TOL (> 25%)
------------------------------------------------------------------------------------------------------------------
Real Backend Server Request Distribution:
  - Backend-1 (port 18081) : 305 requests (33.9%)
  - Backend-2 (port 18082) : 295 requests (32.8%)
  - Backend-3 (port 18083) : 300 requests (33.3%)
```

```text
------------------------------------------------------------------------------------------------------------------
COMPARATIVE VALIDATION MATRIX: Stage 2B: 3-Node Cluster (Round Robin)
------------------------------------------------------------------------------------------------------------------
Performance Metric     | Real HTTP Service  | SDSim DES Simulation | Rel Error    | Validation Status
------------------------------------------------------------------------------------------------------------------
Throughput (req/s)     | 914.8 r/s          | 989.8 r/s          |       8.20% | VALIDATED (<= 15%)
Mean Response Time     | 19.34 ms           | 5.14 ms            |      73.41% | OUTSIDE TOL (> 20%)
P50 Median Latency     | 18.98 ms           | 5.28 ms            |      72.17% | OUTSIDE TOL (> 20%)
P90 Latency            | 31.75 ms           | 9.28 ms            |      70.77% | OUTSIDE TOL (> 25%)
P99 Tail Latency       | 40.19 ms           | 11.56 ms           |      71.23% | OUTSIDE TOL (> 25%)
------------------------------------------------------------------------------------------------------------------
Real Backend Server Request Distribution:
  - Backend-1 (port 18081) : 300 requests (33.3%)
  - Backend-2 (port 18082) : 300 requests (33.3%)
  - Backend-3 (port 18083) : 300 requests (33.3%)
```

### Corrected findings
1. **The throughput "match" is not a prediction.** The real side is a closed loop (18 clients, at most 18 requests in flight). The simulation uses fixed arrivals every 1 ms, so its ~990 req/s is that hard-coded arrival rate. The 8–9% "errors" compare reality with a constant. The tables above use a 15% throughput tolerance; the project's declared tolerance is ±10%.
2. **Latency was 68–76% off on every metric.**
3. **The even traffic split doesn't verify Least Connections.** With three identical backends, Round Robin produces the same 33/33/33 split, and the two policies tie in reality (19.5 vs 19.3 ms mean). The proxy is a custom Java implementation, not a production load balancer.
4. **There is no 10–15 ms "protocol tax".** Real latency follows Little's law for 18 requests in flight (18 / 907 req/s ≈ 19.8 ms, against 19.5 ms measured). That is queueing, made worse by the load generator, proxy and backends sharing the same CPUs. Connections are reused, and loopback TCP handshakes take microseconds.

### What a valid comparison showed
A later test ran real **HAProxy 3.0** (`roundrobin`, `leastconn`, `random(2)`) in front of uneven backends (1, 1 and 2 worker threads). Every process was pinned to its own cores, load came from an open-loop generator, and each configuration ran 10 replications on traces identical to SDSim's ([`SIMULATION_ACCURACY.md`](SIMULATION_ACCURACY.md), Section 5):
- **Round robin was the worst policy in both systems.** SDSim gets the coarse ranking right.
- **SDSim underestimated round robin's penalty by 7–12×,** and could not tell Least Connections from P2C.
- **Absolute P99 was 41–91% too optimistic,** because real processing time rose with load and slowed by about 50% for seconds at a time, which SDSim does not model.

---

## 3. Iterative Architecture Design for 100,000 Shoppers

[`EcommerceGlobalCapacityPlanner.java`](submission/examples/EcommerceGlobalCapacityPlanner.java) evaluates three progressive architectures for 100,000 active shoppers. All three run at 18–22% CPU load, so their differences come almost entirely from network round-trip times, which are documented estimates rather than measurements.

All three designs share an identical hardware compute budget:
- **Total Compute:** 512 vCPUs (256 physical cores on Intel Xeon Platinum 8375C @ $3.5\text{ GHz}$)
- **Total Memory:** 1,024 GB RAM
- **Cloud Infrastructure Cost:** $512\text{ vCPUs} \times \$0.0425 \times 730\text{ hrs} = \$15{,}884.80\text{ / month}$ (Exact cost equivalence across all iterations)

### Iteration 1: Centralized Monolith (US-East N. Virginia)
- **Topology:** 8x 64-vCPU `c6i.16xlarge` instances clustered in `us-east-1`.
- **Routing:** Global Anycast directs all shoppers to the central US-East cluster via [`LeastConnectionsAlgorithm.java`](submission/LeastConnectionsAlgorithm.java).
- **Database:** Single primary database collocated with compute in US-East.

### Iteration 2: Multi-Region Edge Compute with Synchronous Database Writes
- **Topology:** 16x 32-vCPU `c6i.8xlarge` instances partitioned across 5 global regions:
  - 4x US-East (`us-east-1`): 128 vCPUs (covers US-East & South America)
  - 2x US-West (`us-west-2`): 64 vCPUs (covers US-West)
  - 5x Europe (`eu-central-1` Frankfurt): 160 vCPUs (covers Europe & Middle East)
  - 3x Asia-Pacific (`ap-northeast-1` Tokyo): 96 vCPUs (covers Japan & East Asia)
  - 2x Asia-Pacific (`ap-south-1` Mumbai): 64 vCPUs (covers India & South Asia)
- **Routing:** [`GeoProximityAlgorithm.java`](submission/GeoProximityAlgorithm.java) routes shoppers to their geographically nearest regional edge.
- **Data Persistence:** Read traffic (Catalog & Cart) is served locally. However, Checkout write transactions synchronously forward to the primary database in US-East and wait for cross-region WAN commit acknowledgment before responding.

### Iteration 3: Tiered Edge-Gateway Architecture with Local Read-Replicas, Asynchronous Order Ingest, and SOTA Peak-EWMA P2C
- **Topology:** Identical 16x 32-vCPU `c6i.8xlarge` instances across the 5 global regions.
- **Routing:** 2-Tier routing via [`RegionalTieredPeakEwmaP2CAlgorithm.java`](submission/RegionalTieredPeakEwmaP2CAlgorithm.java):
  - **Tier 1 (Global Edge):** GeoDNS / Anycast BGP routes the client to the nearest regional cloud cluster.
  - **Tier 2 (Regional Cluster):** Inside the regional cluster, Power of Two Choices (P2C) weighted by Peak EWMA latency feedback dynamically balances load across local nodes, avoiding micro-burst hot spots.
- **Data Persistence:**
  - Read queries (Catalog Search & Cart view) hit local read replicas in ~3 ms.
  - Checkout transactions write durably to a regional transactional event stream / buffer (e.g., regional Kafka / SQS buffer / Aurora Global Database write forwarding) returning HTTP 200/202 immediately to the user in ~11 ms, while asynchronously reconciling inventory and payment ledger records with the primary DB.

---

## 4. Simulation Results & Performance Scorecard

Run command:
```bash
java -cp "bin:lib/*:lib/javafx/*" submission.examples.EcommerceGlobalCapacityPlanner
```

### Executive Decision Scorecard

```text
====================================================================================================================
Architecture Design                    Nominal P99   Surge P99  Pass Rate Cluster Load   Monthly Cost SLA Status  
--------------------------------------------------------------------------------------------------------------------
Iter 1: Central Monolith (US-East)       177.82 ms   177.84 ms     100.0%        18.3% $     15,885/mo   REJECTED (FAIL)
Iter 2: Edge Compute + Sync DB Writes    179.32 ms   179.34 ms     100.0%        21.4% $     15,885/mo   REJECTED (FAIL)
Iter 3: Geo-Edge + Async Ingest + P2C     11.68 ms    11.72 ms     100.0%        21.5% $     15,885/mo   APPROVED (PASS)
====================================================================================================================
```

### Detailed Regional Latency Breakdown

#### Nominal Steady-State ($25{,}000\text{ req/s}$ for 100,000 Shoppers)
```text
--------------------------------------------------------------------------------------------------------------------
Architecture Design                    Throughput  P50 Lat   P95 Lat   P99 (All)  US P99    EU P99    APAC P99  SLA Status
--------------------------------------------------------------------------------------------------------------------
Iter 1: Central Monolith (US-East)       21,707 r/s  86.65 ms 171.86 ms 177.82 ms  74.51 ms  95.18 ms 179.27 ms BREACH    
Iter 2: Edge Compute + Sync DB Writes    24,314 r/s   3.36 ms  96.21 ms 179.32 ms  76.01 ms  96.68 ms 180.77 ms BREACH    
Iter 3: Geo-Edge + Async Ingest + P2C    24,314 r/s   3.37 ms  10.34 ms  11.68 ms  11.67 ms  11.68 ms  11.69 ms PASS      
--------------------------------------------------------------------------------------------------------------------
```

#### Peak Flash-Crowd Surge ($35{,}000\text{ req/s}$, +40% Surge Buffer)
```text
--------------------------------------------------------------------------------------------------------------------
Architecture Design                    Throughput  P50 Lat   P95 Lat   P99 (All)  US P99    EU P99    APAC P99  SLA Status
--------------------------------------------------------------------------------------------------------------------
Iter 1: Central Monolith (US-East)       28,523 r/s  86.66 ms 171.89 ms 177.84 ms  74.45 ms  95.08 ms 179.39 ms BREACH    
Iter 2: Edge Compute + Sync DB Writes    33,373 r/s   3.36 ms  96.21 ms 179.34 ms  75.95 ms  96.58 ms 180.89 ms BREACH    
Iter 3: Geo-Edge + Async Ingest + P2C    33,373 r/s   3.37 ms  10.34 ms  11.72 ms  11.80 ms  11.61 ms  11.70 ms PASS      
--------------------------------------------------------------------------------------------------------------------
```

---

## 5. Architectural Analysis & Key Takeaways

### A. Why Iteration 1 (Central Monolith) Failed
- **Physical Optical Fiber Delay:** Even with 512 vCPUs operating at only **$18.3\%$ cluster CPU load**, European shoppers suffered a minimum round-trip time of **$85\text{ ms}$** and Asian shoppers suffered **$155\text{--}170\text{ ms}$** across trans-oceanic fiber cables.
- **SLA Breach:** Global P95 reached **$171.86\text{ ms}$** and P99 reached **$177.82\text{ ms}$**, completely violating the $\text{P95} \le 30\text{ ms}$ and $\text{P99} \le 50\text{ ms}$ SLA targets. The speed of light in optical fiber makes sub-50ms tail latency mathematically impossible from a single central region.

### B. Why Iteration 2 (Edge Compute with Synchronous DB Writes) Failed
- **The False Promise of Edge Compute:** Moving application nodes to Europe and Asia dropped median latency (P50) from $86.65\text{ ms}$ down to **$3.36\text{ ms}$**, as $85\%$ of traffic (Catalog Search and Cart views) was served locally.
- **The Checkout Penalty:** However, because the remaining $15\%$ of traffic (Order Checkout) performed synchronous database writes back to the primary database in US-East, those transactions incurred the full cross-region WAN RTT:
  - Frankfurt checkouts: $3.5\text{ ms} + 85\text{ ms DB RTT} = 88.5\text{ ms}$
  - Tokyo checkouts: $3.5\text{ ms} + 155\text{ ms DB RTT} = 158.5\text{ ms}$
  - Mumbai checkouts: $3.5\text{ ms} + 170\text{ ms DB RTT} = 173.5\text{ ms}$
- **Tail Latency Degradation:** Because checkout constitutes $15\%$ of traffic, the 95th and 99th percentiles were dominated by write stalls, elevating EU P99 to **$96.68\text{ ms}$** and APAC P99 to **$180.77\text{ ms}$**, breaching production SLAs.
- **How this was computed:** the database write is not simulated. After the simulation runs, the planner adds the round trip to US-East to each request with `complexity > 20.0` (checkouts, plus a few misclassified requests). The wait never holds a core or connection, so it can't cause queueing or timeouts. The result is round-trip arithmetic, correct in direction but not evidence of simulator accuracy.

### C. What Iteration 3 shows (and what it doesn't)
- **What was simulated:** Iteration 3 is Iteration 2 without the added database round trip, plus a different routing algorithm. Read replicas, regional write buffers, replication and reconciliation are **not modelled**, so the ≈11 ms checkout latency assumes the asynchronous path costs nothing.
- **Routing:** at about 21% load, nearest-region routing decides nearly everything. The run doesn't show that [`RegionalTieredPeakEwmaP2CAlgorithm.java`](submission/RegionalTieredPeakEwmaP2CAlgorithm.java) removed any hot spots, and the algorithm change is confounded with the architecture change.
- **Result:** global P99 of **11.68 ms** at 25,000 req/s and **11.72 ms** at 35,000 req/s, with a 100.0% pass rate and 21.5% cluster utilization. This is the latency of serving every request in-region with no cross-region round trip, a useful upper bound on the benefit, not a demonstration that the design works.

---

## 6. Critical Operational Limitations & Real-World Realities

Engineers adopting this architectural pattern must explicitly design for the operational trade-offs documented in [`SIMULATION_ACCURACY.md`](SIMULATION_ACCURACY.md):

1. **Eventual Consistency and Inventory Race Conditions:** Asynchronous order ingestion means inventory reservation and card authorization occur downstream. The platform must implement compensating transactions, reservation holding patterns, and customer notification workflows to handle rare oversell or payment decline scenarios.
2. **Real-World Last-Mile Internet Latency:** Discrete event simulation models data center ingress and fiber transit. Real cellular networks (4G/5G) and domestic Wi-Fi add $20\text{--}60\text{ ms}$ of last-mile physical latency outside the cloud provider network.
3. **Connection costs:** a new TCP plus TLS connection adds 1–2 extra round trips before the first byte; SDSim charges one round trip per request. (The "10–15 ms protocol tax" reported in earlier versions was queueing, not protocol cost; see Section 2.)
4. **Databases and asynchronous paths are not simulated:** replication lag, write-buffer latency and order reconciliation are absent, and Iteration 2's write penalty is added after the simulation.
5. **Absolute latency:** behind a real HAProxy, SDSim's P99 was 41–91% too optimistic under load. Treat the scorecard's absolute values as lower bounds and validate the chosen design with a real load test.

---

## 7. Artifacts and Source Code Links

- **End-to-End HTTP Service Validator:** [`HttpEndToEndValidationExperiment.java`](submission/examples/HttpEndToEndValidationExperiment.java)
- **E-Commerce Global Capacity Planner:** [`EcommerceGlobalCapacityPlanner.java`](submission/examples/EcommerceGlobalCapacityPlanner.java)
- **Tiered Anycast + Regional Peak-EWMA P2C Algorithm:** [`RegionalTieredPeakEwmaP2CAlgorithm.java`](submission/RegionalTieredPeakEwmaP2CAlgorithm.java)
- **Simulation Accuracy & Known Physical Discrepancies:** [`SIMULATION_ACCURACY.md`](SIMULATION_ACCURACY.md)
- **Command Reference:** [`COMMANDS.md`](COMMANDS.md)
