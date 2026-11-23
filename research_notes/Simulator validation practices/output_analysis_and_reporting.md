# Statistical Output Analysis, Reproducibility, and Reporting Standards for Simulation and Performance-Evaluation Studies

Scope note: this covers sources on statistically sound output analysis and on reporting and reproducibility, applied to SDSim, a Java discrete-event simulator of load balancers. SDSim currently uses fixed seeds, mostly single runs, one 10-replication Student-t 95% CI experiment, finite request batches with throughput measured over a drain tail, fixed warm-up windows, nearest-rank percentiles, and pre-generated shared traces (CRN).

Primary sources read in full text:
- Law, WSC 2004 tutorial
- Law, WSC 2023 tutorial
- Alexopoulos & Kim, WSC 2002 tutorial
- Nakayama, WSC 2008 tutorial
- Mahajan & Ingalls, WSC 2004
- Hoefler & Belli, SC'15
- Mytkowicz et al., ASPLOS'09
- Raj Jain's lecture slides on common mistakes
- Pawlikowski's 2011 talk slides, which summarise the 2002 IEEE Communications Magazine survey
- Heather, Monks et al. 2025, which reprints the full STRESS-DES checklist
- the ETAPS artifact-badge page, which restates ACM badging v1.1

---

## Q1. Terminating vs. steady-state simulations: warm-up/initialization bias, replications vs. batch means, run length and replication count

### Takeaway
First classify each experiment as terminating or steady-state; the methods differ.
- **Terminating simulations:** analyse by independent replications, where each run is one IID observation, with the t-interval.
- **Steady-state simulations:** also need a warm-up deletion, chosen by Welch's graphical method or MSER-5. Then use replication/deletion with n replications, or batch means from one long run with 10-30 batches.
- **The method never to use:** computing a t-CI from correlated observations within a single run. Law shows this can drop 95% nominal coverage to 7.2%.

### Cited Findings

**Definitions**
- Terminating simulation: "one for which there is a 'natural' event E that specifies the length of each run (replication)". The event is specified before any runs are made. "Since the initial conditions for a terminating simulation generally affect the desired measures of performance, these conditions should be representative of those for the actual system." — [Law, WSC 2004](https://www.informs-sim.org/wsc04papers/009.pdf)
- Law's terminating example is a factory with an order to produce 2000 parts: E = {2000 parts have been completed}, and T is the time to complete them. This maps directly onto a "finite request batch" experiment. — [Law, WSC 2004](https://www.informs-sim.org/wsc04papers/009.pdf)
- A nonterminating simulation has no natural event E. A steady-state parameter is a characteristic of the limiting distribution F(y), which "does not depend on the initial conditions I". — [Law, WSC 2004](https://www.informs-sim.org/wsc04papers/009.pdf)
- Initial-transient problem: the sample mean is "a biased estimator of ν for all finite values of m". The usual remedy is to delete the first l observations and estimate from Y(m,l). If l is too small, bias remains. If l is "larger than necessary", the estimator has "an unnecessarily large variance". — [Law, WSC 2004](https://www.informs-sim.org/wsc04papers/009.pdf)

**Warm-up selection**
- Welch's procedure is "the simplest and most general technique for determining l". It is graphical, based on "making multiple replications of the simulation in a pilot study", and finds where the transient-mean curve "flattens out". — [Law, WSC 2004](https://www.informs-sim.org/wsc04papers/009.pdf)
- Welch parameters: run length m, number of replications n, and window w. Law & Kelton suggest "the minimum value of w so that graph appears smooth"; w = 10 sufficed in the study. Welch is subjective: the authors had 25 users eyeball plots and averaged their answers. — [Mahajan & Ingalls, WSC 2004](https://www.informs-sim.org/wsc04papers/080.pdf)
- MSER (White 1997) chooses the truncation point d* that minimises the marginal standard error of the remaining data. MSER-5 (Spratt 1998) applies this to batch means of size 5 and "needs only one replication". In the comparison, MSER-5 worked well for Type II and Type III models, but no single method won in every case. — [Mahajan & Ingalls, WSC 2004](https://www.informs-sim.org/wsc04papers/080.pdf)
- Alexopoulos & Kim describe Welch's moving-average plot. They warn that "the choice of w may be a difficult problem for congested systems with output time series having autocorrelation functions with very long tails". — [Alexopoulos & Kim, WSC 2002](https://www.informs-sim.org/wsc02papers/012.pdf)

**Replication/deletion and its parameters**
- Replication/deletion: make n replications of length m, where "m should be much larger than l", and average observations l+1..m in each replication to get IID X_j. "There is no definitive way of picking the run length m here, as there was for terminating simulations." — [Law, WSC 2004](https://www.informs-sim.org/wsc04papers/009.pdf)
- Worked example: Welch gave l = 15 days, with n = 10 replications of m = 115 days. The resulting 90% CI was 120.29 ± 0.63, less than 1% of the point estimate. "if... we wanted to decrease the half-length by a factor of 3, then a total of approximately 90 replications would be required." — [Law, WSC 2004](https://www.informs-sim.org/wsc04papers/009.pdf)
- Replication count scaling: going from n to 4n replications halves the CI half-length. In the DMV example, cutting the half-length from 1.10 to 0.37 needs about 225 (= 9 × 25) replications. — [Law, WSC 2023](https://www.informs-sim.org/wsc23papers/124.pdf)
- Caveats on replication/deletion:
  - "The systematic error ... cannot be reduced by increasing the number of replications k".
  - The CI is "asymptotically valid only if l/ln k → ∞", so the truncation must grow as more runs are added (Fishman 2001).
  - The method is "potentially wasteful of data".
  - Source: [Alexopoulos & Kim, WSC 2002](https://www.informs-sim.org/wsc02papers/012.pdf)

**Sequential stopping rules**
- Absolute precision (Chow–Robbins): start with k0 ≥ 5 runs and stop when the half-width ≤ β. — [Alexopoulos & Kim, WSC 2002](https://www.informs-sim.org/wsc02papers/012.pdf)
- Relative precision (Law & Kelton): start with k0 ≥ 10 runs and stop when half-width/|mean| drops below γ/(1+γ), with α ≤ 0.15. — [Alexopoulos & Kim, WSC 2002](https://www.informs-sim.org/wsc02papers/012.pdf)
- Pawlikowski: "The only practical solution for producing credible results from simulation: sequential on-line data analysis of statistical errors at consecutive checkpoints". The simulation "is continued until statistical errors of results become satisfactorily small". His examples contrast results with relative errors ≤ 25% against ≤ 1%, both at 0.95 confidence. — [Pawlikowski, SFU talk 2011](https://www.sfu.ca/~ljilja/cnl/guests/11erskine__mytalk_SFU.pdf)
- Hoefler & Belli on stopping:
  - For normal data, n = (s·t(n−1,α/2) / (e·x̄))² gives the number of measurements for relative error e.
  - For non-normal data, "recomput[e] the 1−α CI ... after each n_i = i·k measurements and stop ... once the required interval is reached".
  - "n > 5 measurements are needed to assess confidence intervals nonparametrically."
  - A compact reporting form: "We collected measurements until the 99% confidence interval was within 5% of our reported means."
  - Source: [Hoefler & Belli, SC'15](https://htor.inf.ethz.ch/publications/img/hoefler-scientific-benchmarking.pdf)

**Batch means and other single-run methods**
- Batch means splits one run of n = kb observations into k batches of size b. "The main problem with the application of the batch means method in practice is the choice of the batch size b". Schmeiser (1982) "concludes that selecting between 10 and 30 batches should suffice for most simulation experiments". — [Alexopoulos & Kim, WSC 2002](https://www.informs-sim.org/wsc02papers/012.pdf)
- Batching rules:
  - Fixed Number of Batches (FNB) and SQRT are the static rules; "the SQRT rule tends to seriously" under-cover in practice.
  - The dynamic LBATCH/ABATCH procedures (Fishman & Yarberry 1997) use von Neumann's test for batch-mean correlation.
  - LABATCH.2 is the implementation.
  - Source: [Alexopoulos & Kim, WSC 2002](https://www.informs-sim.org/wsc02papers/012.pdf)
- In the warm-up comparison study, batch sizes were doubled until autocorrelation and normality tests passed, with "the number of batches ... at least 20". — [Mahajan & Ingalls, WSC 2004](https://www.informs-sim.org/wsc04papers/080.pdf)
- Single-replicate alternatives are batch means, spectral, standardized time series, and regenerative methods. "the regenerative method does not suffer from initialization bias" but has ratio-estimator bias. — [Nakayama, WSC 2008](https://www.informs-sim.org/wsc08papers/009.pdf)

**The approach to avoid**
- Law ran 500 experiments on an M/M/1 queue at ρ = 0.9. Each was one run of 15,000 min with a 5,000-min warm-up and an iid t-CI computed from within-run data. "only 36 of the resulting 500 confidence intervals did, in fact, contain 9 ... estimated coverage probability was a shockingly low 7.2 percent as compared to the desired 95 percent". — [Law, WSC 2023](https://www.informs-sim.org/wsc23papers/124.pdf)
- Law's seven pitfalls:
  1. "Belief that one run of a simulation model gives the 'answers.'"
  2. Within-run iid formulas, which give "gross underestimation of variances".
  3. "Failure to have a warmup period for steady-state analyses".
  4. No CI.
  5. Misunderstanding what a CI means.
  6. "Making one replication for each of two alternative system configurations that are being compared".
  7. "Evaluating the performance of a system based only on means".
  - Source: [Law, WSC 2023](https://www.informs-sim.org/wsc23papers/124.pdf)

### Inferences
- **How to classify SDSim's experiments:**
  - "Finite request batch, measured until drained" is a terminating simulation. E = {all N requests completed}, so the warm-up is not a bias issue but part of the defined measure. The throughput over the drain tail is then a property of the batch, not a steady-state throughput.
  - If the intended claim is a steady-state throughput or latency at an offered load, the experiment should be treated as nonterminating. Warm-up should be chosen by Welch or MSER-5 rather than a fixed window, and drain-tail observations should be excluded.
  - Reports should state which interpretation applies. STRESS-DES 4.1 requires this; see Q5.
- **Fixed warm-up windows:** these should at least be justified with a Welch plot or MSER-5 for representative load levels. High-utilization cases (ρ ≥ 0.9) need longer warm-up, and Welch is unreliable for long-memory autocorrelation.
- **Fixed seed with a single run:** this gives a repeatable but statistically uncharacterised point estimate, which is Law's pitfall #1. Use n ≥ 10 independent replications with distinct seeds, or batch means with 10-30 batches. Grow n until the relative half-width meets a target, for example 5% at 95%.

### Gaps
- I did not obtain Law's textbook (6th ed., 2024) text directly. The "n ≥ 10 initial replications" and relative-precision procedure come via Alexopoulos & Kim's summary of Law & Kelton (2000).
- I found no source-backed rule-of-thumb ratio of run length to warm-up length. A secondary snippet said "at least four times longer than the estimated length of the initial transient" and "five to ten [replications] as a minimum", but the primary source was not confirmed, so treat both as unverified.
- Mahajan & Ingalls classify models as Type I/II/III. Their definitions were not extracted in detail.

---

## Q2. Confidence intervals for means and especially percentiles (P95/P99); sample sizes for stable tail estimates

### Takeaway
For means, use the t-interval on IID per-replication (or batch) means. For quantiles, use the distribution-free order-statistic (binomial) CI:
- rank r = ⌊nq − z·√(nq(1−q))⌋
- rank s = ⌈nq + z·√(nq(1−q))⌉

Quantile estimation is "a harder problem than the estimation of steady-state means". Tail quantiles need hundreds of observations even for a crude CI. With autocorrelated within-run latencies, the CI should come from replications, not from pooling all requests.

### Cited Findings
- Mean CI: X̄(n) ± t_{n−1,1−α/2}·√(S²(n)/n). This is exact if the data are normal and approximate otherwise; "if the distribution of the Xi's is reasonably symmetric, then the coverage probability will be close to 1−α". — [Law, WSC 2004](https://www.informs-sim.org/wsc04papers/009.pdf)
- Quantile point estimator, terminating case: X̂_q = X_(nq) if nq is an integer, otherwise X_(⌊nq⌋+1). This is the nearest-rank definition. — [Law, WSC 2023](https://www.informs-sim.org/wsc23papers/124.pdf)
- Quantile CI: P(X_(r) ≤ x_q ≤ X_(s)) ≈ 1−α, with r = ⌊nq + z_{α/2}√(nq(1−q))⌋ and s = ⌈nq + z_{1−α/2}√(nq(1−q))⌉ (Conover 1999, pp. 143-148). Example: from 100 replications, x̂_0.95 = X_(95) = 25 and the 90% CI is [X_(91), X_(99)] = [22, 27]. — [Law, WSC 2023](https://www.informs-sim.org/wsc23papers/124.pdf)
- "It is possible to compute point estimates and confidence intervals for steady-state probabilities and quantiles using the three statistical expressions ... (see chapter 9 in Law 2024 for details). However, in the case of quantiles, we will also need to use order statistics." — [Law, WSC 2023](https://www.informs-sim.org/wsc23papers/124.pdf)
- For steady-state quantiles: "quantile estimation is a harder problem than the estimation of steady-state means". The methods (Iglehart 1976; Seila 1982; Heidelberger & Lewis 1984) "differ in the way the variance of the sample quantile is estimated". — [Alexopoulos & Kim, WSC 2002](https://www.informs-sim.org/wsc02papers/012.pdf)
- Probabilities are means of indicators. Law's lobby example used 100 replications, and tightening that CI would need ≈ 324 replications. — [Law, WSC 2023](https://www.informs-sim.org/wsc23papers/124.pdf)
- Hoefler & Belli on medians and percentiles:
  - "In contrast to CIs around the mean that assume a normal distribution, one cannot calculate standard errors. However, nonparametric CIs can be computed". They "may be asymmetric".
  - Median CI ranks (Le Boudec): ⌊(n − z√n)/2⌋ to ⌈1 + (n + z√n)/2⌉. "Confidence intervals for other percentiles can be computed similarly".
  - For "latency-critical applications, the 99th percentile is often more important than the mean". Quantile regression is recommended for studying effects across percentiles.
  - Source: [Hoefler & Belli, SC'15](https://htor.inf.ethz.ch/publications/img/hoefler-scientific-benchmarking.pdf)
- Rule 6: "Do not assume normality of collected data ... without diagnostic checking". Shapiro-Wilk is most powerful but "may be misleading for large sample sizes", so a Q-Q plot should be checked. Right-skewed, always-positive latencies are often log-normal. — [Hoefler & Belli, SC'15](https://htor.inf.ethz.ch/publications/img/hoefler-scientific-benchmarking.pdf)
- On outliers: "We suggest to avoid removal of outliers and instead use robust measures such as percentiles." — [Hoefler & Belli, SC'15](https://htor.inf.ethz.ch/publications/img/hoefler-scientific-benchmarking.pdf)

### Inferences
These numbers are computed from the cited order-statistic formula. They are not quoted from a source.
- **Minimum n for a two-sided 95% CI on P99:** the upper rank s must be ≤ n. That requires 0.01n ≥ 1.96·√(0.0099n), or n ≳ 381 observations.
- **Minimum n for a two-sided 95% CI on P95:** the same condition gives n ≳ 73.
- **Minimum n for a one-sided distribution-free bound:** having the maximum bound P99 with 95% confidence needs 1 − 0.99ⁿ ≥ 0.95, so n ≥ 299.
- **Practical target:** to get a CI with only a few ranks of slack on each side, plan for thousands of IID observations for P99.
- **Correlation inflates these numbers.** Request latencies within a run are autocorrelated, especially under load, so the effective n is far smaller than the request count. SDSim should compute P95/P99 per replication and then form a t-CI across replication percentiles, which follows Law's statement that the replication approach applies to quantiles. Alternatively it could use batch quantiles, or bootstrap over replications.
- SDSim's nearest-rank percentile matches Law's estimator definition, so it is defensible. Reports should state the definition and pair it with an order-statistic or replication-based CI.

### Gaps
- I did not retrieve Chen & Kelton or the Heidelberger-Lewis steady-state quantile procedures in detail.
- I did not retrieve sectioning/batching approaches for quantile CIs (e.g., Nakayama's work on quantile CIs). These would be the rigorous route for steady-state P99 from single long runs.
- I found no source giving a definitive "N samples for stable P99" rule. The numbers above are derived.

---

## Q3. Comparing alternatives: CRN, paired-t, multiple comparisons, ranking and selection

### Takeaway
- **Two alternatives:** pair replications and use a paired-t CI on the differences Z_j = X_1j − X_2j. This is valid with or without CRN, and CRN shrinks the variance of the difference.
- **More than two alternatives, or several metrics:** control familywise error with Bonferroni (individual α_s summing to α).
- **Picking "the best" of many algorithms:** use indifference-zone ranking-and-selection procedures. KN (Kim & Nelson 2001) allows CRN; Subset+Rinott does not.

### Cited Findings
- Paired comparison: Z_j = X_1j − X_2j are IID with E(Z) = d = µ1 − µ2, and the CI is Z̄(n) ± t_{n−1,1−α/2}√(S²_Z(n)/n). In the example, 5 vs 6 clerks with n = 25 gives a 95% CI of 4.39 ± 0.99, so the difference is significant. — [Law, WSC 2023](https://www.informs-sim.org/wsc23papers/124.pdf)
- CRN "can improve simulations comparing two or more systems by running the simulations ... using the same stream of (uniform) random numbers. In general this leads to fairer comparisons ... The goal is to induce positive correlation among the resulting estimators, which can be advantageous when estimating differences". — [Nakayama, WSC 2008](https://www.informs-sim.org/wsc08papers/009.pdf)
- CRN "induces positive correlation among the competitors and decreases the variance of the difference". "Although CRN makes statistical procedures more complicated when there are more than two systems, under appropriate statistical procedures CRN makes comparison sharper". — [Alexopoulos & Kim, WSC 2002](https://www.informs-sim.org/wsc02papers/012.pdf)
- Bonferroni: P{all µ_s ∈ I_s} ≥ 1 − Σα_s. Three 95% CIs give joint confidence ≥ 85%. Using 99% individual intervals gives a joint ≥ 97%. — [Nakayama, WSC 2008](https://www.informs-sim.org/wsc08papers/009.pdf)
- Four classes of comparison problems exist (Goldsman & Nelson 1998):
  - grouping similar performers
  - comparing to a standard
  - comparing to a default
  - selecting the best
  - Source: [Alexopoulos & Kim, WSC 2002](https://www.informs-sim.org/wsc02papers/012.pdf)
- How indifference-zone procedures work:
  - IZ procedures find a system "at least a user-specified amount [δ] better", guaranteeing correct selection with probability ≥ 1−α. δ is "a practically significant difference worth detecting".
  - Basic observations should be within-run means or batch means, so that they are IID and approximately normal.
  - Rinott (1978) is "one of the simplest and most popular IZ procedures". Nelson & Matejcik (1995) extend it to CRN, but this requires sphericity.
  - Kim & Nelson (2001) KN is fully sequential, allows CRN, and is "efficient when hundreds of systems are compared".
  - Source: [Alexopoulos & Kim, WSC 2002](https://www.informs-sim.org/wsc02papers/012.pdf)
- Hoefler & Belli on comparison:
  - Rule 7: "Compare nondeterministic data in a statistically sound way, e.g., using non-overlapping confidence intervals or ANOVA."
  - Non-overlap implies significance, but "The converse is not true, i.e., overlapping confidence intervals may still allow the difference to be statistically significant."
  - The t-test and ANOVA require iid normal data with similar variances.
  - Kruskal-Wallis is for comparing medians of non-normal data.
  - "None of the 95 analyzed papers compared medians in a statistically sound way."
  - Source: [Hoefler & Belli, SC'15](https://htor.inf.ethz.ch/publications/img/hoefler-scientific-benchmarking.pdf)
- Law's pitfall: "Making one replication for each of two alternative system configurations that are being compared." — [Law, WSC 2023](https://www.informs-sim.org/wsc23papers/124.pdf)

### Inferences
- **SDSim's shared pre-generated traces are CRN, which is good practice.** But one shared trace per comparison is still n = 1, so there is no estimate of variance of the difference.
- **Recommended setup:** generate n independent traces (seeds), run every algorithm on each trace, and report paired-difference CIs per metric.
- **With k algorithms and several metrics:** apply Bonferroni across the reported pairwise CIs, or use KN-style R&S if the claim is "algorithm X is best".
- **CRN and synchronisation:** CRN helps only if random-number use stays synchronised across algorithms. Pre-generated traces achieve this for arrivals and service demands. Any randomness inside an algorithm, such as random choice or power-of-two choices, should draw from a separate stream. STRESS-DES 5.2 asks for reporting "how seeds (or random number streams) are distributed".

### Gaps
- I did not retrieve Law's chapter 10 material on all-pairwise comparisons or Tukey's method, nor guidance on Holm vs Bonferroni.
- I did not retrieve explicit guidance on how CRN interacts with percentile comparisons, as opposed to mean comparisons.

---

## Q4. Commonly cited mistakes in performance evaluation

### Takeaway
Jain lists 22 mistakes and Law lists 7 output-analysis pitfalls. Hoefler & Belli give 12 rules backed by a survey of 95 HPC papers, in which only 2 reported CIs around the mean. Pawlikowski found 77% of simulation-based networking papers (1992-98) showed no evidence of statistical analysis. Mytkowicz et al. show that innocuous setup changes can flip conclusions. The recurring failures are:
- single runs
- missing variability and CIs
- wrong summaries
- unreported setup
- unexamined bias

### Cited Findings

**Jain's 22 common mistakes** — [Jain, CSE567 slides "Common Mistakes and How to Avoid Them"](https://research.engineering.wustl.edu/~jain/cse567-08/ftp/k_02mst.pdf)
1. No Goals
2. Biased Goals
3. Unsystematic Approach
4. Analysis Without Understanding the Problem
5. Incorrect Performance Metrics
6. Unrepresentative Workload
7. Wrong Evaluation Technique
8. Overlook Important Parameters
9. Ignore Significant Factors
10. Inappropriate Experimental Design
11. Inappropriate Level of Detail
12. No Analysis
13. Erroneous Analysis
14. No Sensitivity Analysis
15. Ignoring Errors in Input
16. Improper Treatment of Outliers
17. Assuming No Change in the Future
18. Ignoring Variability
19. Too Complex Analysis
20. Improper Presentation of Results
21. Ignoring Social Aspects
22. Omitting Assumptions and Limitations

- Jain also gives a companion checklist, including "Is the analysis statistically correct?", "Has the sensitivity analysis been done?", and "Has the variance of the results been analyzed?". — [Jain slides](https://research.engineering.wustl.edu/~jain/cse567-08/ftp/k_02mst.pdf)
- A course deck cites this as Box 2.1, p. 22 of the textbook. Numbering differs slightly between versions; one merges "no goals or biased goals". — [KFUPM COE 587 slides](https://faculty.kfupm.edu.sa/coe/ashraf/RichFilesTeaching/COE131_587/Part_1_COE_131_587_OverviewOfPerformanceEvaluation.pdf)

**Hoefler & Belli, "Scientific Benchmarking of Parallel Computing Systems: Twelve ways to tell the masses when reporting performance results" (SC'15)** — [PDF](https://htor.inf.ethz.ch/publications/img/hoefler-scientific-benchmarking.pdf)
- Rule 1: When publishing parallel speedup, report if the base case is a single parallel process or best serial execution, as well as the absolute execution performance of the base case.
- Rule 2: Specify the reason for only reporting subsets of standard benchmarks or applications or not using all system resources.
- Rule 3: Use the arithmetic mean only for summarizing costs. Use the harmonic mean for summarizing rates. Survey: 51 of 95 applicable papers use summarizing.
- Rule 4: Avoid summarizing ratios; summarize the costs or rates that the ratios base on instead.
- Rule 5: "Report if the measurement values are deterministic. For nondeterministic data, report confidence intervals of the measurement." Survey: only 15 papers mention any measure of variance, and "Only two out of 95 papers report confidence intervals around the mean."
- Rule 6: Do not assume normality of collected data without diagnostic checking.
- Rule 7: Compare nondeterministic data in a statistically sound way, e.g., using non-overlapping CIs or ANOVA.
- Rule 8: "Carefully investigate if measures of central tendency such as mean or median are useful to report."
- Rule 9: "Document all varying factors and their levels as well as the complete experimental setup (e.g., software, hardware, techniques) to facilitate reproducibility and provide interpretability."
- Rule 10: For parallel time measurements, report all measurement, synchronization, and summarization techniques.
- Rule 11: "If possible, show upper performance bounds to facilitate interpretability of the measured results."
- Rule 12: "Plot as much information as needed to interpret the experimental results. Only connect measurements by lines if they indicate trends and the interpolation is valid."
- Note on wording: the rule texts for 1-4, 6, 9 and 10 were partly paraphrased from the extracted PDF text. Rules 5, 7, 8, 11 and 12 are verbatim.
- Other findings in the same paper:
  - "the state of the art is poor; hard to interpret experiments are a serious problem".
  - PLDI'11: "39 out of 42 papers reporting execution times did not mention uncertainty".
  - SIGMOD'08: of 78 accepted papers, 54 participated in a repeatability experiment and "only 44 could be (partially) repeated independently".
  - On warm-up: "the first measurement iteration should be excluded from the average computation. It will not affect the median or other ranks if enough measurements are taken".
- The subtitle plays on Bailey's 1991 "Twelve Ways to Fool the Masses When Giving Performance Results on Parallel Computers".

**Mytkowicz, Diwan, Hauswirth, Sweeney, "Producing Wrong Data Without Doing Anything Obviously Wrong!" (ASPLOS'09)** — [PDF](https://huang.isis.vanderbilt.edu/cs8395/readings/producing-wrong-data.pdf)
- Measurement bias is "significant and commonplace". It occurred on all architectures tried (Pentium 4, Core 2, m5 O3CPU), both compilers (gcc, icc), and most SPEC CPU2006 C programs.
- Changing UNIX environment size changes execution time "frequently by about 33% and once by almost 300%". The cause is stack alignment.
- Link order: for perlbench, the measured O3 speedup ranged from 0.92 to 1.10 depending on link order: "we may think we have a 7% slowdown when in fact we have a 8% speedup!"
- In a survey of 133 papers from ASPLOS, PACT, PLDI and CGO, "none of the papers with experimental results adequately consider measurement bias".
- Remedies: "setup randomization" to avoid bias, and "causal analysis" to detect it.

**Pawlikowski's surveys on credibility** — [Pawlikowski, SFU talk 2011](https://www.sfu.ca/~ljilja/cnl/guests/11erskine__mytalk_SFU.pdf)
- Survey A covered 2246 networking papers from INFOCOM, IEEE Trans. Comms, IEEE/ACM ToN and Performance Evaluation, 1992-98, published as Pawlikowski et al., IEEE Communications Magazine, Jan 2002. Over 51% reported simulation results, and "77% of papers that reported results based on simulation gave no evidence at all that simulation output data were statistically analysed."
- Survey B covered 1772 papers from 2008-10. About 66% of simulation papers gave evidence of statistical analysis, but in "90% of papers of 2010" there was "no information given what type of simulation was conducted (steady-state or terminating?), nor which PRNG was used."
- Kurowski, Camp and Colagrosso ("MANET Simulation Studies: The Incredibles") studied 151 MobiHoc papers from 2000-05. 75.5% used simulation, 12% had sound statistical analysis, and fewer than 15% reported repeatable studies.

### Inferences
SDSim's current practice maps onto several of these mistakes:
- Single runs: Law #1, Jain #18 "Ignoring Variability", Hoefler Rule 5.
- An undeclared terminating vs steady-state nature: Pawlikowski's 90% finding.
- Possibly unreported PRNG and seed policy: Pawlikowski, STRESS 5.2.
- Comparisons on a single CRN trace: Law pitfall #6.

The Mytkowicz result applies to SDSim's real-HTTP-socket validation and any wall-clock benchmarks, which depend on JVM, JIT, GC and OS. It applies less to pure virtual-time DES outputs. For JVM measurements, setup randomization (heap layout, JIT warm-up, process restarts) and repeated JVM invocations are the analogue.

### Gaps
- I did not retrieve Bailey's 1991 original "Twelve ways to fool the masses" list. It was out of scope beyond the attribution above.
- I did not access the Pawlikowski et al. 2002 IEEE Communications Magazine paper directly. Its figures come from the author's own 2011 slides, which cite it.
- Jain's textbook text was not accessed directly; the list comes from the author's own lecture slides.

---

## Q5. Reproducibility and reporting standards (ACM badging, STRESS, ODD, Pawlikowski)

### Takeaway
- **STRESS-DES (Monks et al. 2019)** is the directly applicable reporting checklist for a discrete-event simulator. It has 20 items, and items 4.1-4.3 and 5.1-5.4 require the following:
  - terminating vs non-terminating status
  - the warm-up method
  - run length
  - replications or batch means with justification
  - PRNG and seed/stream allocation
  - software versions
  - hardware and run time
- **ACM badging (v1.1, 2020)** defines Available, Functional, Reusable, Reproduced and Replicated badges.
- **Pawlikowski's guidelines:**
  - a valid model
  - a well-tested long-cycle PRNG
  - a described statistical analysis
  - sequential control of statistical error

### Cited Findings

**STRESS**
- STRESS (Strengthening the Reporting of Empirical Simulation Studies): Monks, Currie, Onggo, Robinson, Kunc & Taylor, *Journal of Simulation* 13(1):55-67, 2019, DOI 10.1080/17477778.2018.1442155. It provides three 20-item checklists: STRESS-DES, STRESS-ABS and STRESS-SD. Its motivation is that incomplete reporting leaves many simulation studies non-reproducible. — [IDEAS/RePEc record](https://ideas.repec.org/a/taf/tjsmxx/v13y2019i1p55-67.html); [Loughborough repository](https://repository.lboro.ac.uk/articles/journal_contribution/Strengthening_the_reporting_of_empirical_simulation_studies_Introducing_the_STRESS_guidelines/9503495/1)
- STRESS-DES items, quoted from the appendix reprint in [Heather, Monks et al. 2025, arXiv:2501.13137](https://arxiv.org/pdf/2501.13137):
  - 1.1 Purpose.
  - 1.2 Outputs: "Define all quantitative performance measures ... using equations where necessary. Specify how and when they are calculated during the model run along with how any measures of error such as confidence intervals are calculated."
  - 1.3 Experimentation aims: scenario-based analysis, design of experiments, or simulation optimisation.
  - 2.1-2.5 Model logic:
    - 2.1 diagram
    - 2.2 base logic
    - 2.3 scenarios
    - 2.4 algorithms ("Pseudo-code may be used")
    - 2.5.1-2.5.5 entities, activities, resources, queues (discipline, balking and similar rules), entry/exit
  - 3.1-3.4 Data:
    - 3.1 data sources
    - 3.2 pre-processing
    - 3.3 input parameters, with distributions and parameters
    - 3.4 assumptions
  - **4.1 Initialisation:** "Report if the system modelled is terminating or non-terminating. State if a warm-up period has been used, its length and the analysis method used to select it. For terminating systems state the stopping condition. State what if any initial model conditions have been included, e.g., pre-loaded queues and activities. Report whether initialisation of these variables is deterministic or stochastic."
  - **4.2 Run length:** "Detail the run length of the simulation model and time units."
  - **4.3 Estimation approach:** "State the method used to account for the stochasticity: For example, two common methods are multiple replications or batch means. Where multiple replications have been used, state the number of replications and for batch means, indicate the batch length and whether the batch means procedure is standard, spaced or overlapping. For both procedures provide a justification for the methods used and the number of replications/size of batches."
  - 5.1 Software: OS, software and language versions, and library versions.
  - **5.2 Random sampling:** "State the algorithm used to generate random samples ... e.g. Mersenne Twister. If common random numbers are used, state how seeds (or random number streams) are distributed among sampling processes."
  - 5.3 Model execution: the event-processing mechanism, priority rules, and parallel/distributed details.
  - 5.4 System specification: "State the model run time and specification of hardware used."
  - 6.1 Sharing: "Describe how someone could obtain the model ... Provide, where possible, the link and DOIs."
- Empirical evidence from reproducing 8 published open DES models:
  - STRESS-DES adherence ranged from 61% to 92% of criteria per study, with no relationship to reproduction success.
  - Initialisation, random sampling and execution details "were often incomplete or unclear".
  - "Random seeds were not included in three studies," which made it impossible to tell whether discrepancies came from stochastic variability or code issues.
  - Software versions (5.1) and run-time details (5.4) were especially helpful.
  - Source: [Heather et al. 2025](https://arxiv.org/pdf/2501.13137)

**ACM badging (v1.1, 24 Aug 2020), as restated by ETAPS** — [ETAPS Artifact Badges](https://etaps.org/about/artifact-badges)
- *Artifacts Evaluated – Functional*: "documented, consistent, complete, exercisable" (paraphrased by ETAPS as documented, relevant, reasonably complete and runnable), with evidence of verification and validation.
- *Artifacts Evaluated – Reusable*: meets the Functional criteria and is carefully documented and structured to facilitate reuse.
- *Artifacts Available*: permanently archived in a public repository with a DOI.
- *Results Reproduced*: main results obtained by a different team using the author-supplied artifacts.
- *Results Replicated*: main results obtained by a different team without the authors' artifacts.
- Results must agree "within an acceptable tolerance" and not change the main claims.
- A conference call phrases the aim as generating results "independently within an allowed tolerance such that the main claims of the paper are validated". — [CCS 2025 call for artifacts](https://sigsac.org/ccs/CCS2025/call-for-artifacts/)
- One conference page (MODELS 2024) appears to swap the Reproduced/Replicated meanings. The ETAPS wording above matches ACM v1.1. — [MODELS 2024 AE](https://conf.researchr.org/track/models-2024/models-2024-artifact-evaluation)
- ACM SIGSIM PADS runs a reproducibility and artifact evaluation track, which is the relevant venue for simulation artifacts. — [PADS 2025 AE](https://sigsim.acm.org/conf/pads/2025/blog/artifact-evaluation)

**Pawlikowski's guidelines for credible publication** — [Pawlikowski, SFU talk 2011](https://www.sfu.ca/~ljilja/cnl/guests/11erskine__mytalk_SFU.pdf)
- "make sure that your simulation program represents valid simulation model".
- "use well tested PRNG with sufficiently long cycle".
- "describe your statistical analysis of simulation output data in the paper, and/or refer to a technical report". Results "can be credible only if they are obtained with acceptable (i.e. sufficiently low) statistical errors."
- On the PRNG: linear PRNGs should use at most √L of their cycle L. Recommended "21st century" PRNGs include MRG32k3a and WELL (Well Equidistributed Long-period Linear) generators.

### Inferences
- **SDSim's accuracy reports should cover:**
  - every STRESS-DES 4.x and 5.x item
  - the Java PRNG (e.g., java.util.Random is a 48-bit LCG, while SplittableRandom/L64X128 are alternatives)
  - the seed and stream allocation per arrival, service and algorithm-internal process
  - JDK version, OS and hardware
  - wall-clock run time
- **To target ACM "Available" plus "Functional/Reusable" equivalents:** archive the code at a tagged commit with a DOI (e.g., Zenodo), together with scripts that regenerate every table and figure from seeds.
- **On the java.util.Random period:** its 2^48 period and LCG lattice structure fall in the class Pawlikowski warns against for long runs. This is my inference from his √L rule, not a direct source statement about Java.

### Gaps
- **ODD protocol:** I did not research it. It is designed for agent-based and individual-based models (Grimm et al. 2006/2010/2020) and is less relevant to a DES load-balancer simulator than STRESS-DES. I have no cited findings.
- I could not fetch the ACM policy page directly (HTTP 403), so ACM's own definitions of repeatability, reproducibility and replicability are not quoted here. The badge definitions come from ETAPS's restatement.
- I did not obtain the full text of the STRESS paper's general good-practice principles, only the checklist via reprint.

---

## Q6. What a credible simulation accuracy/validation report should contain

### Takeaway
A credible report is a synthesis of the sources above. It should:
- declare the simulation type and estimation design
- report every estimate with its CI and the method that produced it
- use enough independent replications, with the count or stopping rule justified
- compare alternatives with paired CIs and multiplicity control
- report percentiles with order-statistic or replication-based CIs
- give full setup, PRNG and seed, software, hardware and code-access details so that a third party can reproduce the numbers within tolerance

### Cited Findings
- Output definitions and error-measure calculation (STRESS-DES 1.2); terminating vs non-terminating status, warm-up method and stopping condition (4.1); run length (4.2); replications or batch means with justification (4.3); PRNG and CRN stream allocation (5.2); software and hardware (5.1, 5.4); sharing (6.1). — [STRESS-DES via Heather et al. 2025](https://arxiv.org/pdf/2501.13137)
- "Report if the measurement values are deterministic. For nondeterministic data, report confidence intervals" (Rule 5). Document "all varying factors and their levels as well as the complete experimental setup" (Rule 9). Show upper performance bounds, i.e., analytical models, to aid interpretability (Rule 11). Plot enough to interpret results; box and violin plots are illustrated (Rule 12). — [Hoefler & Belli, SC'15](https://htor.inf.ethz.ch/publications/img/hoefler-scientific-benchmarking.pdf)
- A confidence level should be paired with a relative-error target, e.g., "99% confidence interval was within 5% of our reported means". — [Hoefler & Belli, SC'15](https://htor.inf.ethz.ch/publications/img/hoefler-scientific-benchmarking.pdf)
- Law's pitfalls checklist:
  - no single-run answers
  - no within-run iid CIs
  - a warm-up for steady-state analyses
  - always report CIs
  - interpret CIs correctly
  - more than one replication per compared configuration
  - not means only; include probabilities and quantiles
  - Source: [Law, WSC 2023](https://www.informs-sim.org/wsc23papers/124.pdf)
- Validation against known truth: in Law's examples the CI contains the analytically known value, e.g., a throughput of 120 jobs/day and a CI of [119.66, 120.92]. The M/M/1 known value w = 9 is used to measure CI coverage across 500 macro-replications. — [Law, WSC 2004](https://www.informs-sim.org/wsc04papers/009.pdf); [Law, WSC 2023](https://www.informs-sim.org/wsc23papers/124.pdf)
- Jain's checklist items: "Is the analysis statistically correct?", "Has the sensitivity analysis been done?", "Would errors in the input cause an insignificant change in the results?", "Have the outliers ... been treated properly?", "Has the variance of the results been analyzed?" and "Omitting Assumptions and Limitations" (mistake #22). — [Jain slides](https://research.engineering.wustl.edu/~jain/cse567-08/ftp/k_02mst.pdf)
- Law also authored "How to Build Valid and Credible Simulation Models" (WSC 2008), the companion tutorial on model validation. I located it but did not analyse it. — [Law, WSC 2008](https://www.informs-sim.org/wsc08papers/007.pdf)

### Inferences
Proposed structure for a SDSim simulation accuracy report:
1. Purpose and claims, stated as testable tolerances (e.g., "simulated mean latency within X% of analytic M/M/c").
2. Model description and assumptions (STRESS 2.x, 3.x).
3. Simulation type per experiment. For terminating experiments, give the stopping event, such as "batch of N requests drained". For steady-state experiments, give the warm-up method and its diagnostics (Welch plot or MSER-5 output).
4. Estimation design: replication count and its justification (pilot, then n for a target relative half-width, or a sequential stopping rule). Use batch means only with 10-30 batches and a correlation check.
5. PRNG, seed list and stream allocation, including how CRN traces are generated and shared.
6. Results:
   - mean ± t-CI across replications
   - P50/P95/P99 with the percentile definition (nearest-rank) and a CI (replication-based or order-statistic)
   - observation counts per percentile
   - paired-difference CIs for algorithm comparisons, with the Bonferroni-adjusted level stated
7. Validation against analytic queueing results (M/M/1, M/M/c, JSQ limits) as known-truth checks. This should include CI coverage checks (macro-replications showing about 95% of CIs contain the true value), following Law's M/M/1 coverage experiment.
8. Validation against the real system (the HTTP socket tests). Address setup randomization and measurement bias per Mytkowicz, and JVM warm-up per Hoefler.
9. Sensitivity analysis and limitations.
10. Artifact: tagged commit or DOI, scripts that regenerate every number, JDK, OS and hardware, and run times.

**Specific fixes to SDSim's current practice:**
- Replace single runs with n ≥ 10 replications, the floor Law uses in his examples and the starting k0 for Law & Kelton's relative-precision procedure. Increase n until the target precision is met.
- Use CRN across algorithms per replication rather than a single shared trace.
- Pair percentile point estimates with CIs, and avoid claiming P99 from fewer than about 400 effectively independent samples.

### Gaps
- I found no single standard specifically for "simulator accuracy reports" in computer-systems simulation, such as validating an architectural or network simulator against hardware. The structure above is a synthesis.
- I did not retrieve sources on model validation techniques beyond output analysis: Sargent's verification and validation papers, Law's 2008 tutorial content, and Turing-type tests.
