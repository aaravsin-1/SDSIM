# STUFF_TO_LEARN

A self-study plan that uses SDSim as a practice codebase, aimed at systems programming (HPC, HFT, low-latency and performance engineering).

**Ground rules**
- Write the code yourself. These notes give exercises, questions and pointers into the code, not solutions.
- Learn script-first (the ns-3 way): write a simulation, run it, then go into the source to explain what you saw.
- Predict before you run. Write down what you expect, then explain any gap. That one habit trains testing, debugging and benchmarking at once.
- Keep a learning log (`STUFF_TO_LEARN/log.md`): what you tried, what surprised you, what you measured.

## Guides

| File | What it covers |
|---|---|
| [`01_script_first_exploration.md`](01_script_first_exploration.md) | Learning the codebase by writing simulation scripts, ns-3 style |
| [`02_testing.md`](02_testing.md) | Unit tests, invariants, regression, property-based, metamorphic and mutation testing, using SDSim's real bugs |
| [`03_core_software_skills.md`](03_core_software_skills.md) | Git, debugging, design, refactoring, build systems, CI, code review |
| [`04_performance_and_benchmarking.md`](04_performance_and_benchmarking.md) | Measurement methodology, profiling, hardware counters, latency measurement, thermals |
| [`05_systems_programming_path.md`](05_systems_programming_path.md) | Going lower-level: C++/Rust, concurrency, memory, SIMD, networking, HPC and HFT topics |
| [`06_reading_list.md`](06_reading_list.md) | Books, papers and talks, mapped to the guides above |

## Suggested order

| Weeks | Focus |
|---|---|
| 1–2 | Guide 01, scripts 1–4; start the log |
| 3–4 | Guide 01, scripts 5–8; guide 02, parts 1–3 (testing basics, re-finding the bugs) |
| 5–6 | Guide 03 (git bisect, build system, JUnit migration); guide 02, parts 4–6 |
| 7–9 | Guide 04: benchmark and optimise the event loop with numbers |
| 10+ | Guide 05: rewrite the core in C++ or Rust; lock-free ParalleX; your own C/Rust HTTP backend in the HAProxy test |

There's no deadline. Go deep where it's fun.

## Useful facts about this repo

- **Compile everything:**
  `javac -d bin --module-path lib/javafx --add-modules javafx.controls,javafx.fxml,javafx.graphics -cp "bin:lib/*:lib/javafx/*:lib/jmh/*" $(find submission -name "*.java")`
- **Run a script:** `java -cp "bin:lib/*" submission.examples.YourScript`
- **Existing test suites:** `submission/UnitTests.java`, `submission/ExhaustiveSuiteTests.java`, `submission/ModelInvariantTests.java`. They use a hand-rolled harness, not JUnit; replacing it is one of the exercises.
- **Before and after the big bug-fix pass:** commit `824cf80` is before, `712fb69` is after. Ideal for "find the bug yourself" exercises.
- **Known open problems with acceptance criteria:** [`../FUTURE_UPDATES.md`](../FUTURE_UPDATES.md).
- **Measured accuracy and real-system experiments:** [`../SIMULATION_ACCURACY.md`](../SIMULATION_ACCURACY.md).
