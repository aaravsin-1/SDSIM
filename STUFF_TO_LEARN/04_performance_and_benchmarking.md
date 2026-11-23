# 04 — Performance and benchmarking

The skill that matters most for HPC and HFT jobs: **measure correctly, explain the numbers, then optimise.** Optimising without measurement is guessing.

## The method (use it every time)

1. **State the question:** "how many events per second can the simulation loop process with 10 million requests?"
2. **Control the environment:**
   - same machine, AC power, other programs closed;
   - fixed CPU governor if possible;
   - record JDK version, JVM flags, kernel and CPU.
3. **Warm up,** then measure. Repeat 10+ times and report mean ± confidence interval, not one run.
4. **Change one thing at a time,** keep a log, and keep the raw data.
5. **Explain the result** with a profile or counters before claiming why it changed.

**Read first:** Hoefler & Belli, *Scientific Benchmarking of Parallel Computing Systems* (2015) and Mytkowicz et al., *Producing Wrong Data Without Doing Anything Obviously Wrong* (2009). Both are summarised in `../reports/Simulator validation practices.md`.

## Microbenchmarks with JMH

JMH is in `lib/jmh/`, and `submission/benchmarks/JmhCpuCalibrationBenchmark.java` is an example.
- **Learn the pitfalls JMH protects you from:**
  - dead-code elimination (use `Blackhole`);
  - constant folding;
  - insufficient warm-up;
  - running in the same JVM as other benchmarks (forks).
- **Exercise:** benchmark `Event.compareTo`, `PriorityQueue` insertion and removal, and `SimulationStats.percentile` at different sizes. Plot time against n. Does it match the expected complexity?

## Profiling

| Tool | What it tells you |
|---|---|
| Java Flight Recorder (`-XX:StartFlightRecording`) + JDK Mission Control | CPU hotspots, allocation, GC, locks; built into the JDK |
| async-profiler | Low-overhead CPU and allocation flame graphs, including native frames |
| `perf record` / `perf report` | System-wide sampling, native code |
| VisualVM | Quick live overview |

**Exercise:**
1. Profile a 10-million-request simulation.
2. Find the top 5 CPU hotspots and the top 5 allocation sites. Suspects: a new `Time` object per event, boxing in collections, `ArrayList.remove` in `activeRequests`, string formatting in queries.
3. Fix one at a time, measuring events per second after each.

## Hardware counters

- `perf stat -e cycles,instructions,cache-references,cache-misses,branches,branch-misses java ...`
- Learn to read:
  - **IPC** (instructions per cycle): low IPC often means waiting on memory;
  - **cache-miss rate**;
  - **branch-miss rate**.
- **Exercise:** compare counters for `PriorityQueue<Event>` (pointers to objects scattered in memory) against your own array-based heap of primitives. Explain the difference in cache misses.

## Latency measurement (the HFT core skill)

- **Averages hide problems.** Report percentiles (P50, P99, P99.9, max) using [HdrHistogram](https://hdrhistogram.github.io/HdrHistogram/).
- **Coordinated omission:** if a load generator waits for a slow response before sending the next request, it stops measuring exactly when the system is slow.
  - Study how `HeterogeneousRankingValidation`'s load generator measures from the **scheduled** send time.
  - **Exercise:** break it on purpose (measure from the actual send time) and compare P99 during a stall.
  - **Watch:** Gil Tene, *How NOT to Measure Latency*.
- **Open vs closed loop:** the same server looks very different under each. Reproduce the effect with `ConcurrentUserCapacityExperiment` (closed) vs `HeterogeneousRankingValidation` (open).

## Real-system benchmarking: the HAProxy harness

`validation/run_ranking_validation.sh` is a complete real benchmark: core pinning, open-loop load, replications, shuffled order, confidence intervals.
- **Exercise 1:** read the script and explain every design choice. Why one thread per physical core? Why shuffle policy order? Why exclude the first 1,500 requests?
- **Exercise 2:** reproduce the results in `SIMULATION_ACCURACY.md` Section 5 on your machine. How close do you get?
- **Exercise 3 (open question):** the multi-second latency episodes were *guessed* to be CPU throttling. Prove or disprove it:
  - log frequency with `turbostat` or by sampling `/proc/cpuinfo` during runs;
  - log temperature with `sensors`;
  - check whether the episodes line up with frequency drops.

## Thermals and your hardware

A lost fan is a classic benchmarking injury. Sustained all-core load on a 15 W laptop chip leads to thermal throttling, and then your numbers measure the cooling, not the code.
- **Monitor:** `sensors`, `turbostat`, `watch -n1 "grep MHz /proc/cpuinfo"`.
- **Limit power:** `powerprofilesctl set power-saver`, or `cpupower frequency-set` (needs root) to cap frequency for repeatable runs.
- **Keep it reasonable:** short runs, cool-downs between them, and the laptop on a hard surface.
- **For serious benchmarking,** a desktop or a few hours on a cloud instance (cents per hour for small instances) gives stable clocks, more cores, and separate machines for the load generator and the system under test.

## Optimisation exercises on SDSim (measure each one)

1. **Events per second:** build a benchmark of the core loop and get a baseline.
2. **Remove allocation in the hot path:** no new `Time` per event, reuse `Event` objects or store primitive arrays.
3. **Write your own event queue:** a binary heap of primitive timestamps and indices, then a d-ary heap, then a calendar queue. Compare.
4. **Data layout:** store requests as arrays of fields (structure of arrays) instead of an array of objects. Measure the effect on cache misses.
5. **Statistics:** `SimulationStats` sorts all latencies. Replace it with HdrHistogram or a streaming quantile sketch, then measure memory and accuracy.
6. **Parallel replications:** run independent replications on separate threads. How does it scale from 1 to 6 to 12 threads? Explain the curve; your SMT measurements in `SIMULATION_ACCURACY.md` Section 6 are relevant.
