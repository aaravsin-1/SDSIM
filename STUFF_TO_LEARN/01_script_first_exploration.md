# 01 — Script-first exploration

Learn SDSim the way you learned ns-3: write small simulation scripts, run them, and let each surprise send you into the source.

## Setup

Put your scripts in `submission/examples/` (package `submission.examples`), or in a folder of your own that you add to the compile command.

```bash
javac -d bin -cp "bin:lib/*" submission/examples/MyFirstSim.java
java -cp "bin:lib/*" submission.examples.MyFirstSim
```

## Templates to read first

These are SDSim's equivalent of ns-3's `first.cc` and `second.cc`. Read one, run it unchanged, then modify it.

| Example | Concepts it introduces |
|---|---|
| `submission/examples/BasicClusterExample.java` | `Specs`, `CPU`, `RAM`, `Server`, `Request`, `Work`, `LoadBalancer`, `Simulation`, `SimulationStats` |
| `submission/Unit.java` | The smallest possible custom script |
| `submission/examples/ReliabilityAndTimeoutExample.java` | `ReliabilityPolicy`: timeouts and retries |
| `submission/examples/CustomAlgorithmExample.java` | Implementing `LoadBalancingAlgorithm` |
| `submission/examples/AwsMultiRegionExample.java` | `Location`, latency models, `AwsInstanceType` |
| `submission/examples/ConcurrentUserCapacityExperiment.java` | Real hardware vs simulation, closed-loop users |
| `submission/examples/HeterogeneousRankingValidation.java` | Real HAProxy vs simulation, open-loop load |

## The script progression

Each script has a **goal**, a **prediction to write down first**, and **questions** that should send you into specific source files.

### Script 1: one server, a burst of requests
- **Goal:** create one server and 10 requests that all arrive at t = 0. Print each request's start and completion times.
- **Predict:** the finish time with 1 core, then with 4 cores.
- **Questions:**
  - Why isn't 4 cores exactly 4× faster? Look at `CPU.calculateDuration`: what is `physicalCores`, and what does `Specs.standard` assume?
  - Where does the queue live? Find `backlogQueue` in `Server`.
  - In what order do events run when several share the same timestamp? Look at `Event.compareTo`.

### Script 2: a load sweep
- **Goal:** use `RequestHelper.createPoissonStream` to send Poisson arrivals at 20%, 40%, … 95% of capacity, and record mean and P99 latency at each.
- **Predict:** compute capacity yourself from cores, clock speed and request complexity, and predict where latency starts to rise sharply.
- **Questions:**
  - Compare your results with M/M/c theory (Erlang C). Where does the simulation deviate, and why? Is the service time really exponential here?
  - How is a percentile computed? Read `SimulationStats.percentile`. Why "nearest rank"?

### Script 3: uneven servers, three policies
- **Goal:** three servers with 1, 2 and 4 cores. Run round robin, Least Connections and P2C on **the same** trace.
- **Predict:** which policy wins on P99, and by roughly how much.
- **Questions:**
  - Why does `WorkloadTrace.cloneTrace` matter for a fair comparison? What would go wrong without it?
  - How does each algorithm choose? Read `LoadBalancer.route`, then each `*Algorithm.java`.
  - What is `Server.currentLoad()`, and why does it take the max of two values?
  - Compare your result with `SIMULATION_ACCURACY.md` Section 5. Where does the real HAProxy disagree?

### Script 4: timeouts, retries and overload
- **Goal:** overload one server with timeouts and retries enabled. Track how many requests complete, time out, or are retried.
- **Predict:** what happens to useful throughput (successful requests per second) as you raise the retry count.
- **Questions:**
  - When exactly does a timeout fire? Find `REQUEST_TIMEOUT` handling in `Simulation`.
  - What happens to a request that times out while it's running on a core?
  - How do "attempts" and "logical success rate" differ in `SimulationStats`?

### Script 5: closed-loop users
- **Goal:** model N users with think time Z using `WorkloadTrace.createClosedUserPopulation` and `Simulation.setClosedUserSessions`. Sweep N.
- **Predict:** throughput from Little's law, X = N / (R + Z).
- **Questions:**
  - How is a user's next request scheduled? Find `scheduleNextSessionRequest`.
  - What happens to a user whose request is dropped?
  - Why does `init()` call `reset()` on the sessions?

### Script 6: geography
- **Goal:** clients in Mumbai, Frankfurt and US West; servers in two regions. Compare round robin with Geo-Proximity.
- **Predict:** the network round-trip each client pays under each policy.
- **Questions:**
  - Switch between `GEODESIC_PROPAGATION` and `CALIBRATED_RTT`. Where does each number come from? Read `Location` and `LoadBalancer.oneWayLatencySeconds`.
  - Which algorithms ignore the latency model the load balancer is using (`FUTURE_UPDATES.md` 3.5)?

### Script 7: your own routing algorithm
- **Goal:** implement a policy of your own, for example "least load per core" or "join the shortest expected wait", and compare it with Least Connections on script 3's fleet.
- **Questions:**
  - Which callbacks does `LoadBalancingAlgorithm` give you, and when are they called?
  - Is your algorithm deterministic with a fixed seed? How would you prove it?

### Script 8: rebuild a big experiment
- **Goal:** recreate a small version of `EnterpriseCapacityPlanner` from scratch, without copying, then diff it against the original.
- **Questions:**
  - What did the original do that you didn't think of?
  - What did you do better?

## Break it on purpose

Edge cases show how code really works, and you may find bugs:
- a queue limit of 0;
- zero RAM, or a request needing more RAM than the server has;
- a 1 ms timeout;
- 100,000 requests at the same instant;
- a server marked `OFFLINE`;
- an empty server list;
- negative or zero complexity;
- a retry count of 50.

For each one, predict the outcome, run it, and log any behaviour that looks wrong. Then write a test for it (guide 02).

## Keep a map

As you discover classes, keep a hand-drawn or text diagram of how they relate, like Node, NetDevice and Application in ns-3. Suggested starting skeleton to fill in:

```
Simulation ── owns ──> LoadBalancer ── uses ──> LoadBalancingAlgorithm
    │                       │
    │                       └── routes to ──> Server ── has ──> Specs (CPU, RAM)
    └── processes Events (ARRIVAL, DISPATCH, COMPLETION, TIMEOUT) for Requests (Work)
```
