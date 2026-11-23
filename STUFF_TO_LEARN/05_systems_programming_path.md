# 05 — The systems programming path (HPC, HFT, low latency)

Once you know the codebase and can measure it, go one level down. Each project here uses something you've already built, so you can check correctness against the Java version.

## Project A: rewrite the simulation core in C++ or Rust

- **Scope:** event queue, servers with cores and FIFO queues, round robin, Least Connections and P2C, and Poisson traces read from a file. No GUI, no database.
- **Correctness:** differential testing. Export a trace from SDSim, run both implementations, and compare per-request start and completion times exactly or within a tolerance. Every difference is either a bug or a design decision you should be able to explain.
- **Performance:** events per second against your optimised Java (guide 04).
  - Where does the native version win, and why?
  - Where doesn't it? (A well-warmed JVM is often close for this kind of code.)
- **Learn on the way:**
  - memory layout (structs vs object graphs);
  - allocators and arena allocation;
  - move semantics or ownership;
  - building with CMake or Cargo;
  - sanitizers (`-fsanitize=address,undefined`) and `valgrind`.

## Project B: lock-free, low-latency ParalleX engine

`ParallelExLoadBalancer` uses `CompletableFuture`, thread pools and `synchronized`. Rebuild it the way trading systems handle work:
- **Single-writer principle:** each piece of state is written by one thread only.
- **Ring buffers:** study the LMAX Disruptor design; implement a single-producer, single-consumer ring buffer yourself, then a multi-producer one.
- **Busy-spinning vs blocking:** measure the latency/CPU trade-off.
- **Thread pinning and isolation:** `taskset`, and kernel parameters like `isolcpus` and `nohz_full` (read about them even if you can't set them on your laptop).
- **Memory ordering:** learn the Java Memory Model (`VarHandle` acquire/release) or C++ `std::memory_order`. Write a test that fails with relaxed ordering on purpose. Note that x86 hides many ordering bugs that ARM exposes.
- **False sharing:** put two counters on the same cache line, measure, then pad them apart and measure again.
- **Measure:** HdrHistogram of end-to-end latency per request, P50 to P99.99.

## Project C: your own HTTP backend in C or Rust

The HAProxy test uses Java's `com.sun.net.httpserver` as the backend. Write your own:
1. **Version 1:** blocking sockets with one thread per connection.
2. **Version 2:** an event loop with `epoll`, non-blocking sockets and a worker pool for the CPU kernels.
3. **Optional version 3:** `io_uring`.

Then swap it into `validation/run_ranking_validation.sh` and compare with the Java backend: tail latency, CPU per request, behaviour under overload. This teaches sockets, HTTP parsing, back-pressure and kernel interaction, the things the simulator *doesn't* model (`FUTURE_UPDATES.md` 4.2).

## HPC-flavoured topics

- **Roofline analysis** of the kernels in `submission/examples/EnterpriseKernels.java`: is each one compute-bound or memory-bound? Measure FLOPs and bytes moved per operation, then place each on a roofline for your CPU.
- **SIMD:** vectorise the hashing kernel with the Java Vector API (`jdk.incubator.vector`) or C++ intrinsics, and check the speed-up against the theoretical vector width.
- **Parallel replications at scale:** run many simulation replications with OpenMP (C++) or MPI across machines. It's embarrassingly parallel, so it's a good first MPI program. Measure strong and weak scaling.
- **NUMA:** you probably don't have a NUMA machine, but read about it, and try it on a large cloud instance if you get the chance.

## HFT-flavoured topics

- **The latency budget:** where do microseconds go between a packet arriving and a response leaving? NIC, kernel, user space, and your code.
- **Kernel bypass:** read about DPDK, Solarflare/OpenOnload and AF_XDP. Understand why they exist, even if you can't run them.
- **Clocks:** `System.nanoTime` vs `clock_gettime(CLOCK_MONOTONIC)` vs `rdtsc`. Measure the overhead and resolution of each on your machine.
- **Jitter:** measure the latency distribution of a do-nothing loop pinned to one core. Find the outliers and work out their cause: timer interrupts, SMT siblings, frequency changes.

## Networking (building on ns-3)

- You already know ns-3's model of networks. Compare it with SDSim's latency-only model:
  - what does SDSim leave out (packets, congestion, TCP)?
  - when would that matter for load-balancing results?
- **Exercise:** use `tc netem` to add delay and jitter to the loopback interface during the HAProxy test (`FUTURE_UPDATES.md` 5.4), and compare with SDSim's network models.

## A portfolio that shows these skills

By the end, you'd have:
- a measured, profiled and optimised simulator, with a write-up of what you changed and the numbers before and after;
- a native-code core with differential tests against the Java version;
- a lock-free engine with latency histograms;
- your own epoll HTTP server benchmarked behind HAProxy;
- honest validation reports (`SIMULATION_ACCURACY.md`).

That's evidence of exactly the skills HPC and HFT teams look for: measuring correctly, explaining the numbers, and making things faster without breaking them.
