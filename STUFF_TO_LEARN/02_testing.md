# 02 — Testing

SDSim is a good place to learn testing because it has **real bugs with known fixes**. Its 695-assertion suite passed while those bugs existed. The central lesson: a large number of passing tests says little; what matters is what the tests can catch.

## Part 1: Kinds of tests (and where SDSim uses each)

| Kind | What it checks | SDSim example to study |
|---|---|---|
| Unit test | One small piece in isolation | `ModelInvariantTests.testSmtGainOfOneDisablesSlowdown` |
| Invariant test | A property that must always hold | Accounting conservation: submitted = completed + dropped + in flight |
| Analytic oracle | Compare with a known formula | Little's law in `testClosedLoopLittlesLaw` |
| Regression test | A fixed bug stays fixed | `testOomCascadeDoesNotOverflowStack`, `testEndToEndClientTimeout` |
| Integration test | Several components together | `UnitTests` JDBC and transaction tests |
| Differential test | Two implementations must agree | (exercise) a C++ core vs the Java core on the same trace |
| Metamorphic test | Change the input in a known way, check the output changes predictably | (exercise) double arrival rate *and* capacity, so utilization stays the same |
| Property-based test | Random inputs, universal properties | (exercise) with jqwik |
| Validation test | Model vs reality | `HeterogeneousRankingValidation` against real HAProxy |

**Read:** `submission/ModelInvariantTests.java` top to bottom. For each test, write one sentence on what bug it would catch.

## Part 2: Re-find the bugs (the main exercise)

1. `git checkout 824cf80` (before the fixes).
2. Using only your own scripts (guide 01) and reading, find as many bugs as you can. Don't look at `712fb69` yet.
3. For each bug you find, **write a failing test first**, then fix it, then watch the test pass.
4. When you're stuck or done, `git checkout 712fb69` and compare with the regression tests in `ModelInvariantTests` (after the line "Regression tests for fixed engine, workload, and tooling bugs").
5. For each bug: why did the existing 695 assertions miss it? Write the answer in your log.

Hints, in case you want a direction rather than an answer:
- **Timeouts:** what time does it count from, and when is it checked?
- **Stack depth:** what happens when many queued requests all fail for lack of RAM?
- **Determinism:** does the same seed always give the same trace? Look at how a `Map` is iterated.
- **State across runs:** can a closed-loop user population be simulated twice?
- **Statistics:** what is P99 of 1..100 under the old percentile code?
- **Configuration:** does `CPU(…, 1.0)` really disable SMT?
- **Side effects:** what does the test suite do to `sdsim.db`?
- **Concurrency:** in the ParalleX engine, where does Least Connections send all the work?

## Part 3: Writing good tests

Practise these on SDSim code:
- **Arrange, act, assert:** one behaviour per test, and a name that states the behaviour ("timeout fires one second after the client sent it").
- **Test behaviour, not implementation:** assert on observable results (statuses, times, counts), not private fields, so refactoring doesn't break tests.
- **Exact vs approximate assertions:** when should a time be compared exactly, and when with a tolerance? Floating-point time in a discrete-event simulation is a good case study.
- **Deterministic randomness:** every random source should take a seed. Find the ones that still don't (`FUTURE_UPDATES.md` 1.3) and fix them, test-first.
- **Test isolation:** the suites once wiped the user's real database. Study how `DatabaseManager.swapInstance` and `createTemporary` fix that, then find other shared global state (static ID counters in `Server` and `Request`) that can leak between tests.
- **Test the tests:** temporarily break the code (flip a `<` to `<=`, remove a line) and check that some test fails. If none fails, the tests are too weak there.

## Part 4: JUnit 5 and a build tool

1. Add Maven or Gradle to the project (see guide 03).
2. Port `ModelInvariantTests` to JUnit 5 first, since it's the smallest. Use `@Test`, `assertEquals` with a tolerance, `@ParameterizedTest` for the looped assertions, and `@Nested` for grouping.
3. Port `ExhaustiveSuiteTests`. Replace each assertion loop with a parameterized test, and count how many genuinely distinct tests remain.
4. Keep GUI tests separate (JavaFX needs extra setup).

## Part 5: Advanced techniques

- **Property-based testing** with [jqwik](https://jqwik.net/). Example properties to state and test:
  - for any trace and any algorithm, the accounting identity holds;
  - no request completes before it arrives;
  - a server never has more running requests than cores;
  - RAM in use returns to zero after every run.
- **Metamorphic testing:** scale every arrival time by 2 and every service time by 2. Latencies should double and utilizations stay the same. Write the test, then think about why it might fail (hint: fixed network latency).
- **Mutation testing** with [PIT](https://pitest.org/): it changes your code automatically and reports which changes no test caught. Run it on `Simulation` and `SimulationStats`, and look at the surviving mutants.
- **Statistical tests:** how do you test code whose output is random? Use a fixed seed for exact checks, and use many seeds with confidence intervals for distribution checks (`FUTURE_UPDATES.md` 2.5: confidence-interval coverage against M/M/c).

## Part 6: Flaky and slow tests

- `testParallelExSpreadsLoadAndReportsOom` depends on thread timing. Can you make it fail by putting the machine under load? How would you make it robust without weakening what it checks?
- Time the suites. Which tests are slow, and why? (The 100,000-request out-of-memory cascade is deliberate.) Split fast unit tests from slow integration tests.
