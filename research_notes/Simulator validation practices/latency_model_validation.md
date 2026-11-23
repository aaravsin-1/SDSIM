# Validating Latency and Capacity Models of Networked Services (for SDSim)

Scope: how queueing and simulation models of web services and microservices are validated against real systems, how their inputs (service demand, SMT gain, inter-region RTT) are measured, and what end-to-end validation should look like. The goal is to apply these practices to SDSim, the Java discrete-event load-balancer and server simulator.

Note on sourcing: about 20 searches and fetches were done. Some primary PDFs could not be fetched (CACM and the Barroso PDF returned 403 or a bot-check page, and the Oracle SMT blog returned 403). Where a figure comes from well-known content of such a paper that was not re-read in this session, the entry says so.

## 1. How models of web services and microservices are validated against testbeds, and what error levels they report

### Takeaway
The most directly comparable work, uqSim (Cornell, ISPASS 2019), validates in two ways. First, it checks that the simulator reproduces the whole load-latency curve, including the saturation knee. Second, it reports absolute gaps in mean and P99 latency below saturation: about 0.17 ms mean and 0.83 ms tail for a 2-tier service, and 1.55 ms mean and 2.32 ms tail for a 3-tier service with MongoDB. Classic analytical work reports mean response-time errors around 5-30% and rarely reports tail error. Past saturation, simulators diverge from real systems because they do not model timeouts, reconnections, or OS noise.

### Cited Findings
- **uqSim's validation criteria.** (1) The simulator must reproduce the real system's load-latency curve, including its saturation point. (2) It must capture the magnitude of end-to-end average and tail latency. — [uqSim, Zhang et al., arXiv 1911.02122 / ISPASS 2019](https://arxiv.org/pdf/1911.02122)
- **uqSim's testbed and load.** Load came from an open-loop generator built by modifying wrk2. It ran on a dedicated server with 16 threads and 320 connections "to ensure no client-side saturation", with exponentially distributed inter-arrival times and value sizes. Each microservice thread or process was pinned to a dedicated physical core "to avoid interference from the OS scheduler". Real results are averaged over 3 runs. — [uqSim](https://arxiv.org/pdf/1911.02122)
- **uqSim error figures.**
  - 2-tier NGINX + memcached, before saturation: mean latency off by 0.17 ms on average, tail latency by 0.83 ms.
  - 3-tier NGINX + memcached + MongoDB, which is disk-I/O bound: mean off by 1.55 ms, tail by 2.32 ms.
  - Errors are reported as absolute ms differences, not percentages, and only below saturation. — [uqSim](https://arxiv.org/pdf/1911.02122)
- **uqSim load-balancing validation (NGINX proxy, round robin).** Saturation scales linearly from 35 kQPS to 70 kQPS for scale-out of 4 and 8, then sub-linearly: scale-out of 16 saturates at about 120 kQPS, "as the cores handling the interrupts (soft_irq) saturate before the NGINX instances". The simulator captured this pattern. Because the bottleneck was network interrupt handling, a CPU-only model of the backends would miss it. — [uqSim](https://arxiv.org/pdf/1911.02122)
- **Where uqSim diverges from reality.**
  - In the Thrift RPC test, beyond saturation "the simulator expects latency that increases more gradually with load compared to the real system… the simulator does not capture timeouts and the associated overhead of reconnections".
  - In the power-management case study, the real system was "more noisy… due to effects not modeled… request timeouts, TCP/IP contention, and operating system interference from scheduling and context switching". QoS-violation rates were 0.6% simulated vs 1.5% real at a 0.1 s decision interval, 2.2% vs 2.7% at 0.5 s, and 5.0% vs 6.0% at 1 s. — [uqSim](https://arxiv.org/pdf/1911.02122)
- **Why one queue per server is not enough.** BigHouse models each application as a single queue fed by profiled inter-arrival and service distributions. uqSim argues this "introduces nonnegligible errors when simulating microservices because intra-microservice stages cannot be captured by a single queue". A memcached request passes through TCP/IP rx, epoll or libevent, processing, and tx stages. uqSim instead models each microservice as multiple execution stages, each with its own queue and processing-time histogram "collected through profiling". — [uqSim](https://arxiv.org/pdf/1911.02122)
- **uqSim reproduces the Tail-at-Scale effect.** In a fan-out simulation where a fraction of servers is 10x slower, "for cluster sizes greater than 100 servers, 1% of slow servers is sufficient to drive tail latency high, consistent with [Dean & Barroso]". — [uqSim](https://arxiv.org/pdf/1911.02122)
- **DeathStarBench** (Gan et al., ASPLOS 2019) is the reference microservice suite: social network, media service, e-commerce, banking, and IoT/UAV swarm. Its paper studies tail-at-scale effects in real deployments. The search did not find tail-error numbers for a simulator validated against DeathStarBench itself. — [DeathStarBench, arXiv 1905.11055](https://arxiv.org/pdf/1905.11055)
- **Analytical multi-tier model (Urgaonkar et al., Penn State).** For many scenarios, including caching at one tier, predicted average response times fell within the 95% confidence intervals of the observed averages. This uses measured confidence intervals as the acceptance band. — [Penn State, "An analytical model for multi-tier internet services"](https://pure.psu.edu/en/publications/an-analytical-model-for-multi-tier-internet-services-and-its-appl/)
- **Other reported mean-error levels.**
  - A network-driven model of a simple web application had less than 15% error on average response time. — [Clemson, hima-ccn2004](https://people.computing.clemson.edu/~jmarty/papers/hima-ccn2004.pdf)
  - A queueing-network model for big-data applications had relative response-time error of up to 30.59% in the worst case. — [D-SPACE4Cloud, arXiv 1605.07083](https://arxiv.org/pdf/1605.07083)
- **LQN validation.** A Toronto Metropolitan University thesis validated a layered queueing network model of an Apache-PHP-PostgreSQL application against load-test measurements. The snippet did not give error numbers. — [TMU thesis](https://rshare.library.torontomu.ca/articles/thesis/Performance_measurement_and_analytic_modeling_of_a_web_application/14665065)
- **Direction of error matters.** An optimistic model, one that underestimates response time, leads capacity planning to provision fewer resources than needed. — [ICPE 2011 p259](https://research.spec.org/icpe_proceedings/2011/proceedings/p259.pdf)
- **Menascé's method.** Menascé, Almeida and Dowdy (*Performance by Design*, 2004) build workload, performance and cost models; the performance model predicts response times, utilisations and throughputs and is calibrated and validated against measurements. — [Menascé cs672 slides](https://cs.gmu.edu/~menasce/cs672/slides/cs672-PerformanceEngineeringMethodology.pdf); [book TOC](https://cs.gmu.edu/~menasce/perfbyd/toc.html)

### Inferences
- **SDSim's validation protocol should follow uqSim's.**
  - Sweep offered load from low to past saturation with an open-loop generator.
  - Overlay the simulated and measured curves of mean and P99 latency against offered load.
  - Report the error in the saturation knee (QPS) and the per-point absolute and relative error for mean and P99 below saturation.
  - Treat behaviour past saturation as qualitative only, since none of these models capture timeouts or retries.
- **Rough acceptance bands the literature would support.** Saturation throughput within about 5-10%. Mean latency within about 10-20% below roughly 80% utilization. P99 within about 20-30%, or within measured run-to-run confidence intervals. These bands are my synthesis. No single source sets them, and I could not verify the commonly quoted Menascé rule of thumb ("utilization within 10%, response time within 20%").
- **SDSim's known gaps matter.** It models no HTTP overhead, I/O, databases, or GC. uqSim's 3-tier error is roughly 3x its 2-tier error, and the 3-tier service was bounded by disk I/O. The interrupt bottleneck in the load-balancer experiment would also be invisible to SDSim. Expect larger errors once a real backend with a database is in the loop.
- **Per-stage histograms.** Profiled per-stage service-time histograms (empirical distributions) are preferable to a single mean or exponential distribution, especially for tail prediction.

### Gaps
- I did not find a single survey tabulating P95/P99 prediction error across published microservice simulators or models. Most papers show tail agreement graphically.
- I could not verify the Menascé "10% / 20%" validation thresholds from a primary source.
- I did not fetch later microservice performance-model papers (for example Sage, Seer, Murphy, or ML tail-latency predictors), so their error numbers are not included.

## 2. How per-request service demand is measured and validated

### Takeaway
There are three families of methods. The Service Demand Law (D = U/X) uses per-resource utilization and throughput measured at steady state. Regression and other estimators fit demands across load levels and request classes. Direct profiling or instrumentation measures per-stage time. The standard comparison (Spinner, Casale, Brosig and Kounev, 2015) finds that accuracy depends on monitoring window size, number of request classes, load level, collinearity, and model mismatch. Demands are validated by feeding them into the model and checking predicted response time and utilization at load levels not used for fitting.

### Cited Findings
- **Spinner, Casale, Brosig and Kounev**, "Evaluating approaches to resource demand estimation", *Performance Evaluation* 92 (2015), pp. 51-71. It surveys the field, classifies estimation approaches, and compares seven of them experimentally. The factors studied are monitoring window size, number of workload classes, load level, collinearity, and model mismatch. The LibReDE library implements these estimators but is no longer maintained. — [Imperial repository](https://spiral.imperial.ac.uk/entities/publication/47deb39e-4647-4fc8-b622-442cc571c038); [Würzburg news](https://se.informatik.uni-wuerzburg.de/news/single/news/article-accepted-for-publication-in-the-elsevier-performance-evaluation-journal/)
- **Measured vs estimated demands.** A related ICPE 2014 paper, "Comparing the Accuracy of Resource Demand Measurement and Estimation Techniques", compares direct measurement against estimation. — [fortiss](https://fortiss.org/en/results/scientific-publications/details/comparing-the-accuracy-of-resource-demand-measurement-and-estimation-techniques); [ICPE 2014 PDF](https://research.spec.org/icpe_proceedings/2014/p227.pdf)
- **uqSim's approach.** It takes per-stage processing-time distributions from offline profiling ("processing time histograms collected through profiling"). For power management, it supplies separate histograms per CPU frequency, so the demand input explicitly depends on frequency. — [uqSim](https://arxiv.org/pdf/1911.02122)
- **SMT and turbo confound utilization-based estimates.** Under SMT, a logical CPU's utilization no longer maps linearly to consumed capacity. Musabbir, Krishnamurthy and Casale found that SMT's effect on a TPC-W multi-tier application "strongly depends on the workload mix". — [RPO, Musabbir/Krishnamurthy/Casale, IM 2013](https://www.doc.ic.ac.uk/~gcasale/content/pdfs/im13rpo.pdf)

### Inferences
- **Microbenchmark-derived demand needs a production cross-check.** SDSim's CPU demand comes from JMH microbenchmarks. JMH measures hot, warmed, isolated code paths. It excludes HTTP parsing, syscalls, TLS, serialization, cache and TLB misses under contention, and GC. JMH-derived demand is therefore likely a lower bound.
  - Recommended cross-check: run the real HTTP service at several steady open-loop rates.
  - Measure per-process CPU time (for example from /proc or getrusage) and divide by completed requests to get the Service Demand Law estimate D = U/X.
  - Compare that with the JMH figure. The ratio gives an "overhead factor" to calibrate, or a missing HTTP and syscall stage to model.
- **Use several load levels.** Fit or measure D at three or more load levels. If D rises with load, contention such as cache, lock or GC is present, and a constant-demand model will under-predict the knee.
- **Validate on held-out load levels.** Calibrate demand at one or two load points, then predict throughput, utilization and P99 at other load points and compare.
- **Disable confounders while calibrating.** Pin frequency or disable turbo and SMT when measuring demand. Then measure SMT and turbo effects separately as multiplicative factors (see section 3).

### Gaps
- I did not obtain the quantitative accuracy comparison from Spinner et al. (which estimator was best and by what margin). Read the paper for numbers.
- I found no source quantifying the gap between JMH-measured and in-situ per-request CPU demand for Java HTTP services.

## 3. Real SMT/Hyper-Threading throughput gains on server workloads

### Takeaway
Measured SMT gains on server workloads range from about 0% (or slightly negative) up to about 40-50%, depending on workload, microarchitecture, and utilization. Cloudflare measured +43% requests/s in the lab on AMD EPYC 7642 (Zen 2) running an HTTPS edge workload at 100% CPU. Older Xeon web-server studies found 10-30%. SMT also inflates extreme tail latency. SDSim's assumed 1.30 and 1.35 factors are plausible only for throughput-bound, latency-tolerant, mixed workloads at high utilization. SDSim's own measured +1.5% is consistent with compute-bound microbenchmarks, where two threads contend for the same execution units.

### Cited Findings
- **Cloudflare, AMD EPYC 7642 (Zen 2, 48 cores / 96 threads), 2021.**
  - Lab, 10 KiB cached assets over HTTPS, driven to 100% CPU: SMT alone +43% requests/s, Core Performance Boost (turbo) alone +40%, both together +86%.
  - Production at peak, 4 identical servers: SMT alone +41% raw (+80% after an estimated normalization for CPU utilization), CPB+SMT +86% raw. The production baseline was skewed by load-balancer assignment.
  - Tail latency: SMT "gradually increased latency at tail percentiles", and beyond p99.99 latency was more than 150% above baseline.
  - Power: SMT alone added about 7% power, so performance per watt was best with SMT only. — [Cloudflare blog, "Measuring Hyper-Threading and Turbo Boost"](https://blog.cloudflare.com/measuring-hyper-threading-and-turbo-boost/)
- **Princeton and IBM, Apache and Flash web servers.** POWER5 gained 40-50% from SMT, while Xeon gained only 10-30%. Cache size and memory bandwidth were the key factors. — [Princeton TR-793-07](https://www.cs.princeton.edu/techreports/2007/793.pdf); [IBM Research](https://research.ibm.com/publications/evaluating-the-impact-of-simultaneous-multithreading-on-network-servers-using-real-hardware)
- **SIGMETRICS 2005 study on real Xeon hardware.** Enabling SMT usually gave only slight gains and sometimes caused performance loss. Reported via search snippet; the full text was not read. — [Princeton tech report 487](https://www.cs.princeton.edu/research/techreps/487)
- **TPC-W multi-tier testbed.** SMT's impact on web-server response times "can be dramatic, up to 50% on average on some configurations", and it depends on the request mix. Dynamically toggling SMT by mix improved latency by up to 40% over the best static setting. — [RPO, IM 2013](https://www.doc.ic.ac.uk/~gcasale/content/pdfs/im13rpo.pdf)
- **Cloud workloads in a production-like environment (arXiv 2010.05031).** SMT configurations showed small differences in supported QPS at 20% utilization. Only one workload (silo) showed a 1.23x gain. Intra-core interference grows with CPU utilization. — [arXiv 2010.05031](https://arxiv.org/pdf/2010.05031)
- **Web search.** Partitioning one query across SMT contexts improved both throughput and tail latency by 1.3x on a real platform. Running one query per context raised throughput but hurt latency. — [UCY SMT workshop paper](https://www2.cs.ucy.ac.cy/carch/xi/papers/smt_paper_workshop_final.pdf)
- **Early Xeon web/DB test (AnandTech, around 2002).** HT gains of about 23-36%. This is old and vendor-era evidence, cited only for historical range. — [AnandTech](https://at-web1.www.anandtech.com/show/1032/12)

### Inferences
- **Make SMT gain an input, not a constant.** The literature supports treating SMT gain as a workload-dependent measured value. A defensible prior is about 1.0-1.15 for compute-bound, cache-resident code (which matches the local +1.5%) and about 1.2-1.45 for I/O- and network-heavy server stacks (Cloudflare +41-43%). No source found supports a fixed 1.30 for Ice Lake or 1.35 for Zen 3. These look like folklore or vendor "up to 30%" figures, which I could not source in this session.
- **Measurement protocol** (following Cloudflare):
  - Use the same host and binary. Disable SMT in BIOS or with `echo off > /sys/devices/system/cpu/smt/control`.
  - Fix frequency or disable turbo so the SMT and turbo effects are not conflated.
  - Use the real HTTP stack, not a JMH kernel.
  - Drive each configuration to its maximum sustainable throughput with an open-loop generator, with P99 and P99.9 under a target SLO.
  - Repeat at least 3 times and report the ratio of maximum throughput.
  - Also record the latency curve. SMT can raise per-request service time (each hardware thread is slower), so latency at low load may worsen even when peak throughput improves.
- **Model SMT in two parts.** Rather than only multiplying capacity, model both an aggregate throughput gain G and an increase in per-thread service time when the sibling thread is busy (roughly 2/G for two busy siblings). This captures the tail-latency penalty Cloudflare observed.

### Gaps
- I found no recent (2019-2026) peer-reviewed study giving SMT gains specifically for Ice Lake or Zen 3 on web or microservice workloads. The Oracle "tricky thing about SMT" blog was blocked (403).
- I could not retrieve an Intel primary document with its official Hyper-Threading gain claim.

## 4. Sourcing and validating inter-region network latency inputs

### Takeaway
Use AWS Network Manager Infrastructure Performance (AWS-probe P50 RTT per Region pair in 5-minute bins, available via API) as the authoritative median. Supplement it with your own instance-to-instance probes to capture tails, host overhead, and payload effects. Inter-region latency is not a constant. Studies show "jagged" shifts of about 10% on AWS cross-region paths, shifts of about 20% that persist for hours, route changes on 10-second timescales, and rare multi-second outliers. A fixed-RTT model is defensible only for medians.

### Cited Findings
- **AWS Network Manager Infrastructure Performance.**
  - It reports inter-Region, inter-AZ, and intra-AZ latency. Each value is the median (P50) of all AWS-managed probe measurements in each 5-minute interval.
  - The values are round-trip latency of synthetic traffic and include both the physical network and host-to-network latency.
  - API: `GetAwsNetworkPerformanceData` with `Metric=aggregate-latency`, `Statistic=p50`. P50 is the only supported statistic, so the service gives no tail information.
  - The dashboard labels each link healthy or degraded. — [AWS docs, how it works](https://docs.aws.amazon.com/network-manager/latest/infrastructure-performance/how-nmip-works.html); [AWS CLI docs](https://docs.aws.amazon.com/network-manager/latest/infrastructure-performance/nmip-performance-cli.html)
  - A practitioner article reports a 45-day history window and about 50 ms for us-west-1 to us-east-2. This is secondary and should be verified. — [AWS Insider, 2024](https://awsinsider.net/articles/2024/12/10/measuring-network-performance-across-aws-regions-and-availability-zones.aspx)
- **"Cloudy Forecast" (arXiv 2309.13169, 2023).** TCP echo at 100 rounds/s per node, 8-node clusters, about 138 million points over 6 hours.
  - AWS intra-region RTT: median 270 µs same-subnet and 555 µs cross-AZ; P99 395 / 755 µs; P99.99 760 / 1905 µs; maximums about 830 ms.
  - Across providers, P99 is often about 2x the mean and P99.99 can reach about 25-36x the mean.
  - AWS East1-East2 cross-region latency was "jagged", with about 1.5 ms swings (about 10% of the average). East1-West showed about 0.75 ms steps on AWS and about 3 ms shifts on Azure.
  - Changes of about 20% can persist for hours. Payload size matters: a median difference of nearly 200 µs between 512 B and 4096 B.
  - Its recommendations: do not assume normal distributions, model tails explicitly, expect regime changes within minutes, and validate against your own deployment. — [Cloudy Forecast, arXiv 2309.13169](https://arxiv.org/html/2309.13169)
- **Path changes.** In a large cloud provider's network, inter-region flows commonly change paths at 10-second intervals or faster. — [Reda et al., "Path persistence in the cloud", SIGCOMM CCR April 2020](https://ccronline.sigcomm.org/2020/ccr-april-2020/path-persistence-in-the-cloud-a-study-of-the-effects-of-inter-region-traffic-engineering-in-a-large-cloud-providers-network/)
- **CloudCast.** Latency was measured every minute across AWS, GCP, and Azure for almost a year. Each cloud showed "a unique set of link latency behaviors along time". — [CloudCast, arXiv 2201.06989](https://arxiv.org/abs/2201.06989v1)
- **Cornell WAN memo (informal).** It compares one-way latency with half the ping RTT. It sampled North Virginia-Singapore 100 times over 5 s every 30 minutes and saw packets taking up to 6 s at one point. — [Cornell WAN memo](https://www.cs.cornell.edu/~weijia/papers/wan-memo.pdf)
- **ThousandEyes (industry, not peer-reviewed).** Measured over 30-day windows, AWS showed less inter-region stability in Asia than other providers. — [SDxCentral on ThousandEyes](https://www.sdxcentral.com/news/azure-tops-aws-gcp-in-cloud-performance-says-thousandeyes/)

### Inferences
- **Replace the hard-coded RTTs with a dated, sourced table.** Pull P50 per Region pair from `GetAwsNetworkPerformanceData` over a multi-week window. Store the median of the 5-minute P50s plus their P5-P95 spread, and record the date of retrieval.
- **Collect tails yourself.** Infrastructure Performance gives only P50. Run your own probes, for example a TCP echo tool or `hping`/`ping` between EC2 instances in each Region pair, at about 10-100 Hz for at least 24 h to get P99 and P99.9 and diurnal variation.
- **Model RTT as a distribution.** Use median plus jitter, with occasional regime shifts of about ±10-20%, rather than a constant. For a geo-routing simulator, at minimum run sensitivity analyses with each RTT varied by ±20%.
- **One RTT is not request latency.** An HTTP request over a fresh TLS connection costs about 2-3 RTTs (TCP handshake, TLS 1.3 handshake, request). A reused connection costs about 1 RTT. SDSim should state which case it models. This is standard protocol behaviour and is not taken from the sources above.

### Gaps
- I did not obtain a public, citable long-term dataset of AWS inter-region P99 latencies.
- Retention and exact probe methodology for Network Manager should be confirmed in current AWS docs.

## 5. Credible end-to-end validation: load generators, coordinated omission, open vs closed, warm-up, comparing distributions

### Takeaway
Credible validation uses an open-loop, constant-rate generator that measures latency from each request's intended send time (wrk2 and HdrHistogram style), so coordinated omission does not hide stalls. The workload model (open, closed, or partly open) must match how the simulator generates arrivals. Run long enough after warm-up, repeat runs, and compare full latency distributions (percentile-by-percentile across a load sweep), not only means.

### Cited Findings
- **Coordinated omission.** Gil Tene describes it as a measurement flaw that "can often render percentile data useless" and is "usually hard to deduce… purely from the final data reported". — [Tene, mechanical-sympathy post](https://groups.google.com/g/mechanical-sympathy/c/icNZJejUHfE/m/BfDekfBEs_sJ)
- **How wrk2 corrects it.** wrk2 generates constant throughput (`-R` rate) and "measures response latency from the time the transmission *should* have occurred". In its README example, a 1.4 s server stall (^Z on httpd) gives a corrected P99 of 1.27 s against an uncorrected 6.04 ms, about 200x. Even a quiet run shows corrected P50/P99 of 6.21/10.52 ms against uncorrected 2.68/5.43 ms.
  - wrk2 uses a 10 s calibration period; runs shorter than 10-20 s may not be useful.
  - Its latencies are accurate to only about ±1 ms because of OS sleep granularity. — [wrk2 README](https://github.com/giltene/wrk2)
- **HdrHistogram** offers `record_corrected_value(value, expected_interval)` to back-fill samples missed by closed-loop measurement. — [HdrHistogram Python](https://pypi.org/project/hdrhistogram/)
- **Schroeder, Wierman and Harchol-Balter, "Open Versus Closed: A Cautionary Tale" (NSDI 2006).** Eight principles:
  1. At the same load, closed systems have much lower mean response time than open systems, by orders of magnitude at high load.
  2. Closed systems converge to open systems only slowly as the multiprogramming level (MPL) grows. With service-time C² = 8, even MPL 1000 stays well below open-system response times.
  3. Service-time variability strongly affects open systems and barely affects closed ones.
  4. Scheduling helps open systems far more. In the open auction trace, PSJF beat FCFS by more than 10x; in the closed system there was little difference.
  5. In closed systems, scheduling matters only at moderate load (about 0.7-0.85) with high MPL.
  6. Scheduling reduces harm from variability in both models, but less in closed systems.
  7. Partly-open systems behave as open when there are about 5 or fewer requests per session and as closed at about 10 or more; the crossover is about 5-20 depending on C².
  8. Think time has little effect in partly-open systems.

  Of 10 real web traces, 6 fit an open model, 2 fit a closed model, and 2 were ambiguous. — [Schroeder et al., NSDI 2006](https://www.usenix.org/legacy/event/nsdi06/tech/full_papers/schroeder/schroeder_html/)
- **Practice in uqSim.** An open-loop generator (modified wrk2), a dedicated client host sized so it cannot saturate, exponential inter-arrivals, core pinning, and averages over 3 runs. — [uqSim](https://arxiv.org/pdf/1911.02122)

### Inferences
- **Choosing a load generator.**
  - wrk2 (HTTP, open-loop, CO-corrected) is the reference choice for validating SDSim's HTTP path.
  - k6 with constant-arrival-rate executors and Gatling with open injection profiles are also open-model.
  - JMeter thread groups and Locust users are closed-loop by default. Their latency percentiles under-report stalls (coordinated omission) and their offered load is not independent of the system.
  - Use closed-loop tools only if SDSim models a closed population, and then compare against a closed model.
  - Tool characterizations here are from general knowledge; no fetched source was used.
- **Arrival process.** If SDSim generates Poisson arrivals (open), validate with an open generator at the same rate. Schroeder's principles say open and closed comparisons can differ by orders of magnitude near saturation.
- **Run protocol.**
  - Warm up the JVM (JIT, class loading, connection pools, TLS sessions) for at least 30-60 s, and discard that data. wrk2 alone requires a 10 s calibration.
  - Hold each load level for long enough to collect at least 10^4-10^5 samples, so that P99 is stable (100+ samples beyond P99).
  - Run at least 3 repetitions and report confidence intervals.
  - Discard the same warm-up from the simulator output.
- **Comparing distributions.**
  - Compare P50, P90, P99 and P99.9 at each offered load. Report absolute and relative error, and the error in the saturation knee.
  - Overlay the measured and simulated CDFs on a log-latency axis. Quantile-quantile plots or a KS/Wasserstein distance can summarize distribution-level fit.
  - Check simulated utilization against measured utilization (for example from `mpstat`) at each load. A latency match at the wrong utilization is a coincidence.
- **Check the client host.** Monitor the load generator's own CPU. uqSim used 16 threads and 320 connections on a dedicated host to avoid client saturation.

### Gaps
- I did not fetch Gil Tene's "How NOT to Measure Latency" talk or primary k6, JMeter, or Locust documentation. The open vs closed tool characterizations above are from general knowledge, not verified sources.
- I found no published standard for "how long is enough" for tail percentiles, beyond the sample-count rule of thumb above.

## 6. What "The Tail at Scale" and related work imply simple models miss

### Takeaway
Tail latency in real services is driven by sources of variability that simple FCFS queueing models with stationary service distributions do not include: GC and background daemons, shared-resource contention (SMT siblings, caches, memory bandwidth, network), power and frequency management, maintenance, and queueing in lower layers. Fan-out amplifies them. A model that gets mean latency right can underestimate P99 by large factors unless it injects these rare slow events explicitly.

### Cited Findings
- **Dean and Barroso (CACM, February 2013).** The following figures are well-known content of the paper; it was not re-fetched in this session because the CACM and Barroso PDFs were blocked:
  - If a server has 1-in-100 requests slower than 1 s, a request fanning out to 100 such servers has about a 63% chance of being slower than 1 s (1 − 0.99^100).
  - In a Google measurement, a single leaf's P99 was 10 ms. Waiting for all leaves gave a P99 of 140 ms, and waiting for 95% of leaves gave 70 ms.
  - Hedged requests in BigTable, sent after a 10 ms delay, cut P99.9 latency from 1,800 ms to 74 ms while sending only about 2% more requests.
  - Listed sources of variability: shared resources, daemons, global resource sharing, maintenance activities, queueing, power limits, garbage collection, and energy management. — [Dean & Barroso, "The Tail at Scale", CACM 2013](https://cacm.acm.org/research/the-tail-at-scale/); [Google Research page](https://research.google/pubs/the-tail-at-scale/)
- **uqSim reproduces the fan-out effect.** With 1% of servers slowed 10x, clusters over 100 servers have tail latency dominated by stragglers. — [uqSim](https://arxiv.org/pdf/1911.02122)
- **Unmodeled effects inflate real tails.** uqSim lists request timeouts, TCP/IP contention, and OS scheduling and context switching as reasons the real system is noisier than the simulator. — [uqSim](https://arxiv.org/pdf/1911.02122)
- **SMT sibling contention** raised Cloudflare's latency beyond p99.99 by more than 150%. — [Cloudflare](https://blog.cloudflare.com/measuring-hyper-threading-and-turbo-boost/)
- **Network tails are heavy.** Cloud network P99.99 can be about 25-36x the mean, and rare events reach hundreds of ms to seconds. — [Cloudy Forecast](https://arxiv.org/html/2309.13169)
- **Variability hurts open systems more.** Open systems are much more sensitive to service-time variability (C²) than closed ones, so heavy-tailed service times matter most under realistic open traffic. — [Schroeder et al.](https://www.usenix.org/legacy/event/nsdi06/tech/full_papers/schroeder/schroeder_html/)

### Inferences
- **What SDSim currently cannot predict.**
  - SDSim has no GC, I/O, database, or HTTP overhead, and constant RTTs.
  - It may match mean latency and throughput but will systematically under-predict P99 and P99.9.
  - Its P99 predictions should be labelled as lower bounds until stall injection is added and validated.
- **Add a "hiccup" or stall process.** Measure JVM pauses with GC logs or jHiccup on the real service. Inject them into SDSim as server-wide pauses with a measured frequency and duration distribution. Do the same for network jitter (RTT distribution plus rare spikes) and slow-server events (a small fraction of servers slowed by a factor k).
- **Validate tails specifically.** Run fan-out and load-balancing scenarios on a testbed with a deliberately induced slow server (for example a CPU hog or tc netem delay on one backend). Check that SDSim reproduces the P99 change, as uqSim did, rather than validating only in well-behaved conditions.
- **Model hedging and tied requests.** If SDSim evaluates load-balancing algorithms, these are worth modelling, because they are the main tail-mitigation techniques in the literature.

### Gaps
- The Tail at Scale numbers above could not be re-verified against the primary text in this session (403 errors). They should be checked against the CACM article before final publication.
- I did not find quantitative published JVM GC pause distributions for typical microservices to use as default inputs. Measure them locally.
