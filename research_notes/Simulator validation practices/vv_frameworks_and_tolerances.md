# V&V Frameworks and Accuracy Tolerances for Discrete-Event and Computer-Performance Simulation

Method note: The primary PDFs (Sargent WSC 2005, Law WSC 2019, Balci WSC 1997/1998, and Lazowska et al. QSP Chapters 1 and 2) were downloaded and text-extracted locally. Text in quotation marks is copied verbatim from those PDFs. Items marked "(search summary only)" come from search-engine summaries and were not checked against the full text. Notes under "Inferences" are my interpretation for SDSim, not claims from the sources.

---

## Q1. Canonical V&V frameworks: steps and techniques

### Takeaway
Sargent's "simplified modeling process" is the de facto canonical framework. It has four checks: conceptual model validity, computerized model verification, operational validity, and data validity. It comes with a named catalogue of about 17 techniques and an 8-step minimum procedure. Balci adds 15 principles. Law adds a 7-step practitioner process built around an "assumptions document", in which comparing model output to measurements of the real system ("results validation") is described as "the most definitive test."

### Cited Findings

**Definitions**
- Sargent adopts these definitions. Verification: "ensuring that the computer program of the computerized model and its implementation are correct." Validation (from Schlesinger et al. 1979): "substantiation that a computerized model within its domain of applicability possesses a satisfactory range of accuracy consistent with the intended application of the model." Credibility "is concerned with developing in (potential) users the confidence they require in order to use a model and in the information derived from that model." — [Sargent 2005, WSC](https://www.informs-sim.org/wsc05papers/014.pdf)
- Balci's definitions. Verification is "substantiating that the model is transformed from one form into another, as intended, with sufficient accuracy... building the model right." Validation is "substantiating that the model, within its domain of applicability, behaves with satisfactory accuracy consistent with the M&S objectives... building the right model." — [Balci 1997, WSC](https://www.informs-sim.org/wsc97papers/0135.PDF)
- Law's definition: "Validation is the process of determining whether a simulation model is an accurate representation of the system, for the particular objectives of the study." He adds that "a credible model is not necessarily valid, and vice versa." — [Law 2019, WSC](https://www.informs-sim.org/wsc19papers/146.pdf)
- DoD defines accreditation as "official certification that a model, simulation, or federation of models and simulations and its associated data are acceptable for use for a specific application" (DoDI 5000.61). — quoted in [Sargent 2005](https://www.informs-sim.org/wsc05papers/014.pdf)

**Sargent's four checks** (Figure 2: problem entity → conceptual model → computerized model)
- Conceptual model validation is "determining that the theories and assumptions underlying the conceptual model are correct and that the model representation of the problem entity is 'reasonable' for the intended purpose of the model." Its "primary validation techniques... are face validation and traces." The theories and assumptions (e.g., "linearity, independence of data, and arrivals are Poisson") "should be tested using mathematical analysis and statistical methods on problem entity data." — [Sargent 2005](https://www.informs-sim.org/wsc05papers/014.pdf)
- Computerized model verification "ensures that the computer programming and implementation of the conceptual model are correct." When a general-purpose language is used, verification focuses on whether "the simulation functions (e.g., the time-flow mechanism, pseudo random number generator, and random variate generators) and the computer model have been programmed and implemented correctly."
  - Sargent splits verification into static testing ("structured walk-throughs, correctness proofs") and dynamic testing ("traces, investigations of input-output relations using different validation techniques, internal consistency checks, and reprogramming critical components to determine if the same results are obtained").
  - — [Sargent 2005](https://www.informs-sim.org/wsc05papers/014.pdf)
- Operational validation is "determining whether the simulation model's output behavior has the accuracy required for the model's intended purpose over the domain of the model's intended applicability. This is where much of the validation testing and evaluation take place." — [Sargent 2005](https://www.informs-sim.org/wsc05papers/014.pdf)
- Data validity is "ensuring that the data necessary for model building, model evaluation and testing, and conducting the model experiments to solve the problem are adequate and correct." Sargent stresses this point: "If behavior data are not available, high model confidence usually cannot be obtained because sufficient operational validity cannot be achieved." — [Sargent 2005](https://www.informs-sim.org/wsc05papers/014.pdf)
- Sargent's operational-validity classification (Table 1):
  - Observable system, subjective approach: "comparison using graphical displays" and "explore model behavior."
  - Observable system, objective approach: "comparison using statistical tests and procedures."
  - Non-observable system, subjective approach: explore model behavior and compare to other models.
  - Non-observable system, objective approach: "comparison to other models using statistical tests."
  - On non-observable systems he says: "if a system is not observable... it is usually not possible to obtain a high degree of confidence in the model."
  - — [Sargent 2005](https://www.informs-sim.org/wsc05papers/014.pdf)

**Sargent's technique catalogue** (verbatim key phrases; "They can be used either subjectively or objectively")
- Animation: operational behavior displayed graphically over time.
- Comparison to Other Models: "simple cases of a simulation model are compared to known results of analytic models."
- Degenerate Tests: e.g., "does the average number in the queue of a single server continue to increase over time when the arrival rate is larger than the service rate?"
- Event Validity: model "events" compared to the real system's.
- Extreme Condition Tests: "model structure and outputs should be plausible for any extreme and unlikely combination of levels of factors."
- Face Validity: "Asking individuals knowledgeable about the system whether the model and/or its behavior are reasonable."
- Historical Data Validation: "part of the data is used to build the model and the remaining data are used to determine (test) whether the model behaves as the system does."
- Historical Methods: rationalism, empiricism, and positive economics.
- Internal Validity: "Several replication (runs) of a stochastic model are made to determine the amount of (internal) stochastic variability."
- Multistage Validation: Naylor & Finger (1967).
- Operational Graphics: performance measures (e.g., "number in queue and percentage of servers busy") shown as the model runs.
- Parameter Variability–Sensitivity Analysis: "The same relationships should occur in the model as in the real system... Those parameters that are sensitive... should be made sufficiently accurate prior to using the model."
- Predictive Validation: "The model is used to predict (forecast) the system's behavior, and then comparisons are made."
- Traces: entities "traced (followed) through the model to determine if the model's logic is correct."
- Turing Tests: "Individuals who are knowledgeable about the operations of the system being modeled are asked if they can discriminate between system and model outputs."
- Source for all items above: [Sargent 2005](https://www.informs-sim.org/wsc05papers/014.pdf)

**Sargent's recommended minimum procedure** (8 steps, abbreviated)
1. Agree in advance with sponsors and users on "the basic validation approach and a minimum set of specific validation techniques."
2. "Specify the amount of accuracy required of the simulation model's output variables of interest for the model's intended application prior to starting the development of the model or very early."
3. Test the assumptions and theories.
4. Perform face validity on the conceptual model in each iteration.
5. Explore model behavior in each iteration.
6. "In at least the last model iteration, make comparisons, if possible, between the simulation model and system behavior (output) data for at least a few sets of experimental conditions, and preferably for several sets."
7. Write validation documentation.
8. Schedule "periodic review of the model's validity."
- Sargent also recommends a separate summary "evaluation table for data validity, conceptual model validity, computer model verification, operational validity, and an overall summary," with evaluator confidence rated "low, medium, or high."
- He rejects scoring models: "a model may receive a passing score and yet have a defect," and "the subjectiveness of this approach tends to be hidden."
- — [Sargent 2005](https://www.informs-sim.org/wsc05papers/014.pdf)
- Sargent's four ways to decide validity: the development team decides; users are heavily involved; independent V&V (IV&V); or a scoring model, which he rejects. — [Sargent 2005](https://www.informs-sim.org/wsc05papers/014.pdf). The 2015 tutorial describes "three approaches." — [Sargent 2015, WSC](https://www.informs-sim.org/wsc15papers/182.pdf) (search summary only)

**Balci's 15 principles** (verbatim, numbered as in Balci 1997 Table 1)
1. "V&V must be conducted throughout the entire M&S life cycle."
2. "The outcome of VV&A should not be considered as a binary variable where the model or simulation is absolutely correct or absolutely incorrect."
3. "A simulation model is built with respect to the M&S objectives and its credibility is judged with respect to those objectives."
4. "V&V requires independence to prevent developer's bias."
5. "VV&A is difficult and requires creativity and insight."
6. "Credibility can be claimed only for the prescribed conditions for which the model or simulation is verified, validated and accredited."
7. "Complete simulation model testing is not possible."
8. "VV&A must be planned and documented."
9. "Type I, II and III errors must be prevented."
10. "Errors should be detected as early as possible."
11. "Multiple response problem must be recognized and resolved properly."
12. "Successfully testing each submodel (module) does not imply overall model credibility."
13. "Double validation problem must be recognized and resolved properly."
14. "Simulation model validity does not guarantee the credibility and acceptability of simulation results."
15. "A well-formulated problem is essential."
- Balci also says the framework underpins "over 77 V&V techniques for conventional simulation models," split into informal, static, dynamic, and formal. — [Balci 1997](https://www.informs-sim.org/wsc97papers/0135.PDF); same 15 principles in [Balci 1998](https://www.informs-sim.org/wsc98papers/006.PDF)

**Law's 7-step approach**
- The steps: (1) formulate problem; (2) collect information/data and construct an assumptions document; (3) "Is the assumptions document valid?", answered by a structured walk-through with SMEs; (4) program; (5) "Is the programmed model valid?"; (6) design, conduct, and analyze experiments; (7) document and present.
- Step 5 includes three checks:
  - Compare model output with measurements of the existing system, which Law calls "results validation."
  - Have SMEs review results for "face validity."
  - Run sensitivity analyses "to see which factors have the greatest impact."
- Law calls results validation "The most definitive test of a simulation model's validity."
- — [Law 2019, WSC](https://www.informs-sim.org/wsc19papers/146.pdf) (near-identical text in [Law 2022](https://www.informs-sim.org/wsc22papers/128.pdf))

**Performance-modeling cycle** (Lazowska et al., QSP Ch. 2, crediting Kienzle & Sevcik 1979)
- "There are three phases to such a study. In the validation phase, a baseline model of the existing system is constructed and its sufficiency established. In the projection phase, this model is used to forecast the effect on performance of the anticipated modifications. In the verification phase, the actual performance of the modified system is compared to the model's projections."
- Note the terminology: in QSP, "verification" means checking projections against the modified system after the fact. This differs from Sargent's and Balci's "code correctness" meaning.
- — [Lazowska et al. 1984, QSP Ch. 2](https://homes.cs.washington.edu/~lazowska/qsp/Images/Chap_02.pdf)

**Jain** (search summary only)
- Jain's course slides state three "rules of validation": do not trust analytical results until checked by simulation or measurement; do not trust simulation until checked by analysis or measurement; do not trust measurement until checked by simulation or analysis. — [Jain, WUSTL CSE567 slides](https://research.engineering.wustl.edu/~jain/cse567-06/ftp/k_03tam.pdf)

### Inferences
- For SDSim, Sargent's four checks map as follows:
  - Data validity: the input RTT matrices and SMT factors.
  - Conceptual model validity: the queueing structure, the SMT throughput model, and the assumption that latency is additive.
  - Computerized verification: event-loop correctness, RNG and seeding, and conservation laws.
  - Operational validity: comparison against real measurements.
- Cheap verification tests that fit SDSim directly:
  - Sargent's degenerate test (ρ>1 → unbounded queue).
  - "Comparison to other models": check M/M/1, M/M/c, and Erlang-C against analytic results.
  - Extreme-condition tests: zero load, one core, infinite RAM, zero RTT.
- The network-RTT and cloud-SMT components are currently in Sargent's "non-observable" cell, because no behavior data has been collected for them. By Sargent's own words, high confidence is not obtainable there until measurements exist.

### Gaps
- Banks, Carson, Nelson & Nicol's textbook (Discrete-Event System Simulation, Ch. 10/11) was not retrieved. That text gives the Naylor–Finger three-step approach and the t-test on mean differences in its bank-example validation. Not verified here.
- Balci's definitions of Type I/II/III errors and of the "double validation problem" were not in the WSC 1997/1998 text I extracted. They are in Balci's Handbook of Simulation chapter (1998), which I did not retrieve. Sargent does define Type I and Type II errors in the hypothesis-testing context (see Q5).
- Jain's book text on validation (Ch. 25, "Analysis of Simulation Results": verification techniques and validation via "expert intuition, real-system measurements, theoretical results") could not be fetched. The phrases are unverified.

---

## Q2. Concrete, quoted accuracy tolerances for performance and queueing models

### Takeaway
The most-cited figure comes from Lazowska et al. (1984): queueing network models are "accurate to within 5 to 10% for utilizations and throughputs and to within 10 to 30% for response times." The general DES literature deliberately gives no universal number. The acceptable range must be fixed per output variable, in advance, from the model's intended purpose. Law's worked examples accepted differences of 3% and under 1% for the specific decisions involved.

### Cited Findings
- **Lazowska, Zahorjan, Graham & Sevcik, QSP §1.4 (verbatim):** "In terms of accuracy, a large body of experience indicates that queueing network models can be expected to be accurate to within 5 to 10% for utilizations and throughputs and to within 10 to 30% for response times. This level of accuracy is consistent with the requirements of a wide variety of design and analysis applications. Of equal importance, it is consistent with the accuracy achievable in other components of the computer system analysis process, such as workload characterization." — [QSP Ch. 1](https://homes.cs.washington.edu/~lazowska/qsp/Images/Chap_01.pdf)
- **QSP, same section:** "The incremental cost of achieving greater accuracy is high - significantly higher than the incremental benefit, for a wide variety of applications." — [QSP Ch. 1](https://homes.cs.washington.edu/~lazowska/qsp/Images/Chap_01.pdf)
- **QSP §1.5, on violated assumptions:** "the inaccuracies resulting from violations of these assumptions typically are, at worst, comparable to those arising from other sources (e.g., inadequate measurement data)." — [QSP Ch. 1](https://homes.cs.washington.edu/~lazowska/qsp/Images/Chap_01.pdf)
- **QSP Ch. 2 case study 1, verification phase.** Model vs measured on the consolidated IBM 3033 (Table 2.1):

  | Measure | Workload | Model | Measured |
  |---|---|---|---|
  | CPU utilization | IMS-1 | 43% | 40% |
  | CPU utilization | IMS-2 | 31% | 32% |
  | CPU utilization | batch | 3% | 3% |
  | Response time | IMS-1 | 0.84 s | 1.3 s |
  | Response time | IMS-2 | 0.79 s | 0.89 s |
  | Throughput | batch | 2 jobs/hr | 1.7 jobs/hr |

  - The total CPU-utilization row extracted from the scan was garbled, so it is omitted.
  - Lazowska et al. call these results "typical of those that can be expected in a study such as this: the projections of the model are sufficiently accurate to be of great utility in planning, and the discrepancy in utilizations is less than the discrepancy in response times."
  - Note that the IMS-1 response-time error is about 35% (my arithmetic), so even the authors' "typical" example sits at the edge of the 10–30% band.
  - — [QSP Ch. 2](https://homes.cs.washington.edu/~lazowska/qsp/Images/Chap_02.pdf)
- **QSP, relative vs absolute accuracy:** "When used in studies involving system modification, queueing network models may project relative performance with greater accuracy than absolute performance." In the example, the original model gave 4.8 s against 5.2 s measured. The modified model gave 5.0 s, a projected degradation of 4%; the measured degradation was 7.5%. — [QSP Ch. 2](https://homes.cs.washington.edu/~lazowska/qsp/Images/Chap_02.pdf)
- **QSP, on input accuracy:** "The accuracy of a model's performance projections can be no greater than the accuracy of the workload projections furnished as input." — [QSP Ch. 2](https://homes.cs.washington.edu/~lazowska/qsp/Images/Chap_02.pdf)
- **Sargent on general DES:** "A model is considered valid for a set of experimental conditions if the model's accuracy is within its acceptable range, which is the amount of accuracy required for the model's intended purpose... The amount of accuracy required should be specified prior to starting the development of the model or very early." — [Sargent 2005](https://www.informs-sim.org/wsc05papers/014.pdf)
- **Law on general DES:** "The accuracy required from the model will depend on its intended use and the utility function of the decision-maker."
  - Example 7 (USAF LCOM): model availability 0.873 vs historical 0.9, "3 percent different... considered acceptable because an availability of 0.873 would still allow enough bombers to be available."
  - Example 8 (furnace): model throughput "differed from the historical monthly throughput by less than one percent."
  - Example 10 (model-to-model): the old model was within a stated percentage of system data, and "results differed by less than 6 percent" between new and old models, giving "reasonable confidence."
  - — [Law 2019](https://www.informs-sim.org/wsc19papers/146.pdf)
- **Menascé & Almeida** (search summary only): a performance model "is said to be validated if the performance metrics (e.g., response time, resource utilizations, and throughputs) calculated by the model match the measurements of the actual system within a certain acceptable margin of error." A third-party summary attributes "generally 10–20%" to this line of work, but I could not confirm a primary-source number. — [Almeida & Menascé, "Capacity planning: an essential tool for managing Web services"](https://www.researchgate.net/publication/3426592_Capacity_planning_An_essential_tool_for_managing_Web_services); [academia.edu summary of Capacity Planning for Web Services](https://www.academia.edu/50413970/Capacity_Planning_for_Web_Services_Techniques_and_Methodology)
- **Applied example** (search summary only): a vertical-search-engine capacity-planning paper reports a response-time model error of 23%, called "reasonably small for response time estimates, as suggested in Menasce et al." — [arXiv 1006.5059](https://arxiv.org/pdf/1006.5059)

### Inferences
- SDSim's 11–16% raw / 15% calibrated CPU error, read against QSP:
  - If the metric is throughput or utilization, it exceeds the 5–10% band.
  - If the metric is response or latency time, it sits comfortably inside the 10–30% band.
  - The report should state which metric the 11–16% refers to.
- QSP's 5–10% / 10–30% are empirical "experience" figures for analytic separable queueing-network models of 1970s–80s mainframes. They are a widely cited benchmark, not a standard. They also do not cover tail latency (p95/p99), where errors are typically larger. No source I found gives a tolerance for percentiles.
- Both Sargent and Law argue that the tolerance should come from the decision the model supports. A SDSim "validated" claim should therefore name the tolerance per output variable (e.g., throughput ±10%, mean latency ±20–30%) and fix it before the comparison is run.

### Gaps
- No verbatim numeric tolerance from Menascé & Almeida's books (Capacity Planning for Web Services, 2002; Performance by Design, 2004) was obtained. The often-repeated "utilization within 10%, response time within 20%" is not confirmed by a primary source here.
- No primary-source tolerance specific to network-latency (RTT) models or SMT models was found.
- Jain's book was not checked for numeric tolerances.

---

## Q3. Calibration vs validation; in-sample vs out-of-sample

### Takeaway
Every source separates "data used to build or parameterize the model" from "data used to judge it." Sargent's historical-data validation explicitly holds out part of the data. QSP warns that matching the baseline does not guarantee correct projections, and builds confidence through repeated validation across measurement intervals and a later check of predictions. Oberkampf (NAFEMS) is blunt that validating on calibration data is self-deception.

### Cited Findings
- **Sargent, Historical Data Validation:** "part of the data is used to build the model and the remaining data are used to determine (test) whether the model behaves as the system does." Data are needed "for building the conceptual model, for validating the model, and for performing experiments." — [Sargent 2005](https://www.informs-sim.org/wsc05papers/014.pdf)
- **Sargent, Predictive Validation:** "The model is used to predict (forecast) the system's behavior, and then comparisons are made between the system's behavior and the model's forecast." — [Sargent 2005](https://www.informs-sim.org/wsc05papers/014.pdf)
- **QSP on in-sample fit:**
  - On measurements serving double duty: "device utilizations are workload measures (they are used to calculate service demands) and also performance measures (they are used to assess the accuracy of the model)." This is the in-sample overlap risk.
  - "Unfortunately, the absence of such discrepancies does not guarantee that the model will project properly the effect of system or workload modifications. Confidence in a model's predictive abilities may come from two sources. The first is repetitive validation over a number of measurement intervals, perhaps involving selected modifications... The second is completion of the verification phase."
  - — [QSP Ch. 2](https://homes.cs.washington.edu/~lazowska/qsp/Images/Chap_02.pdf)
- **QSP on two sources of projection error:** "the omission or mis-representation of (retrospectively) significant system characteristics, and the evolution of the system in a way that differs from that which was anticipated." — [QSP Ch. 2](https://homes.cs.washington.edu/~lazowska/qsp/Images/Chap_02.pdf)
- **Law on modifying a validated model:** a model of an existing system is validated and then modified to represent the proposed system. "The greater the commonality between the existing and proposed systems, the greater our confidence in the model of the proposed system. There is no completely definitive approach for validating the model of the proposed system." — [Law 2019](https://www.informs-sim.org/wsc19papers/146.pdf)
- **Oberkampf (NAFEMS, 2023):**
  - Validation: "Model validation is a model accuracy assessment relative to experimental data."
  - Calibration: "is really a model improvement activity. It is adding information, usually from experimental data, to the model to improve its accuracy."
  - On using calibration data for validation: "You're fooling yourself. Don't do that." Instead, "find some experimental data that has not been used for calibration."
  - — [NAFEMS blog, W. Oberkampf](https://www.nafems.org/blog/posts/model-calibration-and-model-validation-whats-the-difference/)
- **Law on time and reuse:** "Each time a simulation model is being considered for a new application its validity needs to be reexamined... the passage of time may have invalidated certain model assumptions or parameters." — [Law 2019](https://www.informs-sim.org/wsc19papers/146.pdf)

### Inferences
- SDSim's "15% calibrated" figure is an in-sample number if it was computed on the same measurements used to fit the parameters. In that case it measures goodness of fit, not validity.
- A defensible protocol would do the following:
  - Calibrate on one set of configurations (e.g., some core counts or load levels).
  - Report error on held-out configurations (Sargent's historical-data validation).
  - Ideally, also predict a change before measuring it (QSP's "verification phase" or Sargent's predictive validation).
- The raw (uncalibrated) 11–16% is arguably the more honest out-of-sample figure, as long as no parameters were tuned to those measurements.
- QSP's point about relative accuracy suggests reporting SDSim's accuracy for deltas (e.g., "+1 server → −X% latency") as well as for absolute values. Many load-balancer decisions are comparative.

### Gaps
- I did not find a computer-performance source that quantifies how much in-sample error understates out-of-sample error.
- I did not retrieve ASME V&V 10/20 or Oberkampf & Roy's book, which formalize calibration vs validation further.

---

## Q4. Scoping validity: domain of applicability and partial validation

### Takeaway
Validity is always conditional on purpose and on a set of experimental conditions. Sargent, Balci, and Law all say that validated submodels do not imply a validated whole, and that credibility "can be claimed only for the prescribed conditions" tested.

### Cited Findings
- **Sargent on scope:**
  - "If the purpose of a model is to answer a variety of questions, the validity of the model needs to be determined with respect to each question. Numerous sets of experimental conditions are usually required to define the domain of a model's intended applicability. A model may be valid for one set of experimental conditions and invalid in another."
  - "If a test determines that a model does not have sufficient accuracy for any one of the sets of experimental conditions, then the model is invalid. However, determining that a model has sufficient accuracy for numerous experimental conditions does not guarantee that a model is valid everywhere in its applicable domain."
  - "It is often too costly and time consuming to determine that a model is absolutely valid over the complete domain... tests and evaluations are conducted until sufficient confidence is obtained."
  - — [Sargent 2005](https://www.informs-sim.org/wsc05papers/014.pdf)
- **Balci:** Principle 6: "Credibility can be claimed only for the prescribed conditions for which the model or simulation is verified, validated and accredited." Principle 12: "Successfully testing each submodel (module) does not imply overall model credibility." Principle 2: the outcome "should not be considered as a binary variable." — [Balci 1997](https://www.informs-sim.org/wsc97papers/0135.PDF)
- **Law:** "There is no such thing as absolute model validity, nor is it even desired... A simulation model should always be developed for a particular set of objectives. In fact, a model that is valid for one objective may not be for another." — [Law 2019](https://www.informs-sim.org/wsc19papers/146.pdf)
- **Sargent on documentation:** a separate evaluation table for each of data validity, conceptual validity, verification, and operational validity, with evaluator confidence "low, medium, or high." — [Sargent 2005](https://www.informs-sim.org/wsc05papers/014.pdf)

### Inferences
- A SDSim claim scoped in line with these sources might read like this example: "Server/CPU submodel: operationally validated against measurements on [machine X], for [workload Y], at [load range Z], with mean-latency error ≤ N% (out-of-sample). Network RTT and cloud SMT submodels: conceptual/face validity only; operationally unvalidated (non-observable in Sargent's sense). End-to-end model: not validated."
- Per Balci Principle 12, even if the network and SMT parts were each validated, the composite geo-distributed model would still need its own end-to-end comparison.
- A per-component evaluation table with low/medium/high confidence, following Sargent, is a ready-made format for SDSim's README or validation report.

### Gaps
- None significant. The sources agree on this point.

---

## Q5. Statistical tests and criteria for operational validity

### Takeaway
Sargent ranks three approaches: graphs (subjective, most common), confidence intervals on model–system differences, and hypothesis tests, with formal attention to model-user vs model-builder risk. Law argues that confidence intervals on differences beat hypothesis tests, because "model = system" is known to be false. Kleijnen gives specialised tests for trace-driven models.

### Cited Findings
- **Sargent's three approaches:** "(1) the use of graphs to make a subjective decision, (2) the use of confidence intervals to make an objective decision, and (3) the use of hypothesis tests." Confidence intervals and tests are preferable, but are often impractical because "(a) the statistical assumptions required cannot be satisfied... (data independence and normality) and/or (b) there is an insufficient quantity of system data... As a result, the use of graphs is the most commonly used approach." — [Sargent 2005](https://www.informs-sim.org/wsc05papers/014.pdf)
- **Sargent on graphs:** histograms, box plots, and scatter-plot "behavior graphs" of "mean, variance, maximum, distribution, and times series." Graph data "do not need to be independence nor satisfy any statistical distribution requirement." — [Sargent 2005](https://www.informs-sim.org/wsc05papers/014.pdf)
- **Sargent on confidence intervals:**
  - Confidence intervals (c.i.), simultaneous intervals (s.c.i., via Bonferroni), and joint confidence regions (j.c.r.) "for the differences between means, variances, and distributions" of model and system outputs "can be used as the model range of accuracy."
  - Data collection should use "replication and (nonoverlapping) batch means."
  - Interval width trades off against confidence level and sample size.
  - — [Sargent 2005](https://www.informs-sim.org/wsc05papers/014.pdf) (method from Balci & Sargent 1984b)
- **Sargent on hypothesis tests:**
  - Hypotheses: H0 "Model is valid for the acceptable range of accuracy under the set of experimental conditions"; H1 "Model is invalid."
  - Type I error (α) is "model builder's risk." Type II error (β) is "model user's risk," which "is extremely important and must be kept small."
  - Using operating-characteristic curves: "an inaccurate model has a high probability of being accepted if a small sample size of observations is used, and an accurate model has a low probability of being accepted if a large sample size."
  - — [Sargent 2005](https://www.informs-sim.org/wsc05papers/014.pdf) (Balci & Sargent 1981)
- **Law on standard tests:** "the output processes of almost all real-world systems and simulations are nonstationary... and autocorrelated... classical statistical tests based on independent, identically distributed (IID) observations are not directly applicable."
  - Also: "we question whether hypothesis tests, as compared with constructing confidence intervals for differences, are even the appropriate statistical approach. Since the model is only an approximation to the actual system, a null hypothesis that the system and model are the 'same' is clearly false. We believe that it is more useful to ask whether or not the differences between the model and the system are significant enough to affect any conclusions."
  - Law (2015) covers "inspection, confidence-interval, and time-series approaches."
  - — [Law 2019](https://www.informs-sim.org/wsc19papers/146.pdf)
- **Law on Turing tests:** SMEs examine model and system data sets "without knowing which data sets are which" (Schruben 1980). — [Law 2019](https://www.informs-sim.org/wsc19papers/146.pdf)
- **Kleijnen, Bettonvil & Van Groenendaal (1998)** (search summary only)
  - For trace-driven simulation, they regress the differences (simulated − real) on the sums (simulated + real) and test intercept = 0 and slope = 0, which jointly test equal means and equal variances. The test assumes normal i.i.d. outputs.
  - The naive test (regress simulated on real and expect a 45° line through the origin) "rejects valid models too often" and can behave perversely.
  - — [Management Science 44(6):812–819](https://ideas.repec.org/a/inm/ormnsc/v44y1998i6p812-819.html); [WSC 1996 companion](https://www.informs-sim.org/wsc96papers/047.pdf)
- **Kleijnen, Cheng & Bettonvil (2001), bootstrap tests** (search summary only): bootstrapping the difference between average simulated and real responses showed acceptable Type I/II error rates on single-server queues. A WSC 2000 comparison of six validation statistics found that "bootstrapping the simplest statistic" keeps the correct Type I rate with relatively high power. — [WSC 2000](https://www.informs-sim.org/wsc00papers/116.PDF)
- **Kleijnen 1995 survey** (search summary only): verification by tracing and per-module statistical testing, and by testing final outputs against analytical results. Validation compares simulated and real data with "simple tests," including graphical and Schruben–Turing tests. — [Kleijnen 1995, EJOR 82(1):145–162](https://research.tilburguniversity.edu/en/publications/verification-and-validation-of-simulation-models/)

### Inferences
- For SDSim, the closest fit to these sources is:
  - Run n independent replications (different seeds) of the simulator, and n repeated real measurements, per configuration.
  - Report a confidence interval on the difference (or on the ratio) of means per configuration, with a Bonferroni-adjusted level across configurations.
  - Declare a configuration "within tolerance" when the whole confidence interval lies inside the pre-declared acceptable range (e.g., ±10% throughput). That framing is equivalence-testing style.
  - This follows Law's preference and controls Sargent's "model user's risk," which a plain t-test failing to reject does not.
- Because SDSim can replay real request traces, Kleijnen's trace-driven regression or bootstrap tests are directly applicable.
- Theil's U was named in the brief, but I found no primary V&V source here that recommends it. It comes from econometric forecasting (Theil 1966) and appears in system-dynamics validation, not in the DES or performance V&V canon surveyed here. If used, it should be framed as a supplementary error metric, not a validation test.

### Gaps
- No primary-source text found recommending Theil's U for DES or performance-model validation.
- I did not read the full texts of Kleijnen's 1995, 1998, or 2001 papers; the details above come from abstracts and search summaries.
- I did not retrieve Law (2015, Simulation Modeling and Analysis, 5th ed.) Ch. 5 for the specific "correlated inspection" and confidence-interval procedures and their wording.
