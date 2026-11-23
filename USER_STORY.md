# Architectural Walkthrough: Sizing a 50,000-User Launch with SDSim

- **Scenario:** Sizing global application-tier capacity for a 50,000 concurrent active user launch
- **Traffic Model:** Closed-loop interactive user population ($Z = 3.5\text{ s}$ think time) yielding $14{,}286\text{ nominal req/s}$ ($20{,}000\text{ req/s}$ peak surge)
- **Workload:** Canonical measured enterprise mix ($50\%$ Fast Read, $30\%$ CRUD, $20\%$ Heavy Write; $\bar{D} = 13.135\text{ RC-MC}$)
- **Tool Evaluated:** SDSim Discrete Event Engine & [`EnterpriseCapacityPlanner.java`](file:///home/varaa/Documents/a_Coding/JPLB/submission/examples/EnterpriseCapacityPlanner.java)

---

## 1. The Design Dilemma: Three 256-vCPU Topologies

An engineering team preparing a global web service for 50,000 concurrent active users has an infrastructure budget sized for **256 vCPUs (128 physical cores)** and **512 GB RAM** on AWS `c6i` compute instances (Intel Xeon Platinum 8375C @ $3.5\text{ GHz}$). Inbound traffic is distributed globally: $50\%$ APAC (Mumbai), $25\%$ Europe (Frankfurt), and $25\%$ Americas (US-West).

The team debates three deployment options:

1. **Architecture A (Central Monolith):** 4x 64-vCPU `c6i.16xlarge` instances clustered in Mumbai (`ap-south-1`).
2. **Architecture B (Central Micro-Fleet):** 32x 8-vCPU `c6i.2xlarge` instances, also clustered in Mumbai.
3. **Architecture C (Geo-Distributed Fleet):** 16x 16-vCPU `c6i.4xlarge` instances split geographically: 8x in Mumbai, 4x in Frankfurt (`eu-central-1`), and 4x in Oregon (`us-west-2`).

### Correcting the Cost Assumption
On AWS EC2 on-demand, general-purpose `c6i` instances are billed at a flat rate of **$\$0.0425\text{ per vCPU-hour}$**. Because all three architectures provision exactly $256\text{ vCPUs}$:
$$\text{Cost} = 256\text{ vCPUs} \times \$0.0425 \times 730\text{ hours/month} = \$7{,}942.40\text{ / month}$$
The architectural choice is **cost-neutral on compute**. The decision comes down strictly to performance physics, operational complexity, and reliability.

---

## 2. Running the Screen: Real Output from `EnterpriseCapacityPlanner`

Using [`EnterpriseCapacityPlanner.java`](file:///home/varaa/Documents/a_Coding/JPLB/submission/examples/EnterpriseCapacityPlanner.java), the team runs a pre-generated shared trace of **45,000 requests** through each architecture under nominal traffic ($14{,}286\text{ req/s}$) and a $+40\%$ flash-crowd surge ($20{,}000\text{ req/s}$).

Execution command:
```bash
java -cp "bin:lib/*:lib/javafx/*" submission.examples.EnterpriseCapacityPlanner
```

The experiment executes in **1.4 seconds** and prints the following scorecard:

```text
====================================================================================================================
Architecture Design            Nominal P99  Surge P99  Pass Rate  Cluster Load Monthly Cost   SLA Status    
--------------------------------------------------------------------------------------------------------------------
Arch A: Central Monolith         204.23 ms   204.36 ms    100.0%       25.3% $     7,942/mo   REJECTED (FAIL)
Arch B: Central Micro-Fleet      204.33 ms   204.87 ms    100.0%       26.3% $     7,942/mo   REJECTED (FAIL)
Arch C: Geo-Distributed Fleet     11.75 ms    11.86 ms    100.0%       29.2% $     7,942/mo   APPROVED (SLA)
====================================================================================================================
```

### Regional Latency Breakdown (Nominal 14,286 req/s)
```text
Architecture                 Throughput P50 Lat  P95 Lat  P99 (All) APAC P99  EU P99    US P99    SLA Status
--------------------------------------------------------------------------------------------------------------------
Arch A: Central Monolith      12,519 r/s 116.03 ms 200.90 ms 204.23 ms  11.76 ms 125.25 ms 205.31 ms BREACH  
Arch B: Central Micro-Fleet   12,519 r/s 116.05 ms 200.98 ms 204.33 ms  12.03 ms 125.54 ms 205.49 ms BREACH  
Arch C: Geo-Distributed Fleet  14,194 r/s  3.73 ms 10.57 ms  11.75 ms  11.76 ms  11.75 ms  11.81 ms PASS    
```

---

## 3. What the Simulation Establishes

### A. WAN Round-Trip Time Dominates Compute
- **The Centralized Bottleneck:** In Architectures A and B, European and American users route across trans-oceanic fiber back to Mumbai. Calibrated AWS WAN RTT alone accounts for **$115\text{ ms}$** (Frankfurt–Mumbai) and **$195\text{ ms}$** (Oregon–Mumbai). Even with zero queue wait time, user response time cannot be lower than the physical speed of light in fiber.
- **SLA Violation:** With $50\%$ of users outside Asia, global P95 reaches **$200.90\text{ ms}$** and P99 reaches **$204.23\text{ ms}$**, failing the target $\text{P95} \le 40\text{ ms}$ and $\text{P99} \le 60\text{ ms}$ SLAs regardless of whether the backend has 4 large or 32 small instances.
- **The Edge Advantage:** By placing application servers locally in Frankfurt and Oregon with latency-aware routing ([`GeoProximityAlgorithm.java`](file:///home/varaa/Documents/a_Coding/JPLB/submission/GeoProximityAlgorithm.java)), Architecture C eliminates the cross-continental transit leg. Global P50 drops to **$3.73\text{ ms}$**, P95 drops to **$10.57\text{ ms}$**, and global P99 drops to **$11.75\text{ ms}$**—an immediate **$94\%$ tail-latency reduction at identical compute cost**.

### B. Queue Stability Under Surge
- Under a $20{,}000\text{ req/s}$ surge ($+40\%$ load), Architecture C's aggregate CPU load remains at **$29.2\%$**, and P99 only climbs from $11.75\text{ ms}$ to $11.86\text{ ms}$ with zero dropped requests. Because the cluster has 128 physical cores operating at an effective SMT throughput capacity of $\approx 44{,}000\text{ req/s}$, it operates well below its queue saturation knee.

---

## 4. What This Simulation Does NOT Model (Critical Limitations)

Before treating this simulation as a final architecture sign-off, engineers must account for the physical and architectural boundaries documented in [`SIMULATION_ACCURACY.md`](file:///home/varaa/Documents/a_Coding/JPLB/SIMULATION_ACCURACY.md):

### 1. The Database Is Omitted
- SDSim models compute duration, queue buffers, and regional network transit for stateless application servers. It **does not model database queries, disk I/O, lock contention, or connection pooling**.
- **The Cross-Region Write Reality:** If an application server in Frankfurt or Oregon must execute synchronous writes to a primary database in Mumbai (e.g. stateful wallet balance deductions), the cross-region round-trip delay ($115\text{--}195\text{ ms}$) will simply shift from the client leg to the database persistence leg. Geo-distributed application nodes only eliminate WAN latency for read paths, cached data, or locally partitioned writes.

### 2. Last-Mile Public Internet Latency Is Excluded
- SDSim's network model simulates transit between regions (e.g., client location coordinate to AWS ingress). It does not model mobile cellular latency, Wi-Fi jitter, DNS resolution, or TLS/TCP handshake handoffs, which typically add $15\text{--}60\text{ ms}$ of end-user variance before traffic ever reaches an AWS edge. Real user-perceived P99 latencies will reflect this last-mile baseline.

### 3. Unmodeled Microarchitectural Contention
- Physical validation experiments ([`ModelValidationExperiment.java`](file:///home/varaa/Documents/a_Coding/JPLB/submission/examples/ModelValidationExperiment.java#L526)) reveal that concurrent multi-core execution on real silicon averages **$4.26\text{ ms}$** per request versus the model's analytical **$3.76\text{ ms}$** ($+13.5\%$ slower). Under saturation ($\rho > 85\%$), unmodeled L3 cache contention and memory-bus saturation can cause real response times to be up to $50\%$ higher than the uncalibrated model.
- The $1.30\times$ SMT throughput gain used for Intel Ice Lake is a projected assumption from literature, not an empirically validated bare-metal measurement.

### 4. External Dependencies and Failures
- Real production systems experience third-party API latency (payment rails, card networks), garbage collection pauses, and network packet drops. Real traffic never experiences exactly zero drops or errors during an opening launch.

---

## 5. Practical Engineering Conclusion

SDSim did not eliminate the need for load testing; rather, it performed an **upstream architectural screening function**:

1. **Eliminated the Monolith in Minutes:** Within two seconds on a laptop, the discrete-event model mathematically proved that centralizing application servers in a single region would fundamentally breach latency SLAs for transatlantic users, ruling out Architectures A and B without spinning up a single cloud instance.
2. **Clarified Economics:** It demonstrated that geo-distributing general-purpose compute across three AWS regions is cost-neutral ($\$7{,}942/\text{mo}$ across all options), shifting the debate from cloud spend to data replication design.
3. **Focused the Staging Phase:** Instead of spending weeks benchmarking three topologies, the engineering team could focus staging efforts entirely on **validating the geo-distributed architecture**: verifying database write patterns, setting up Aurora Global replication, and running targeted physical load tests against the final deployment.
