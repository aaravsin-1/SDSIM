# 03 — Core software engineering skills

The everyday skills that separate someone who can write code from someone who can work in a real systems codebase. Each section has exercises on SDSim.

## Git, beyond commit and push

- **Read history:** `git log --oneline`, `git show <commit>`, `git log -p -- submission/Simulation.java`. How did the simulation engine evolve?
- **`git bisect`:** the best debugging tool most people never use.
  - **Exercise:** pick one bug from guide 02. Write a script that exits non-zero when the bug is present, then run `git bisect run ./check.sh` across history to find the commit that introduced it.
- **Branches and small commits:** do each exercise on its own branch, and make each commit one logical change with a message explaining *why*.
- **Interactive staging:** `git add -p` to split unrelated changes into separate commits.
- **Reading diffs critically:** review `git show 712fb69` as if you were the reviewer. What would you question?

## Debugging

- **A debugger, not just print statements:** set breakpoints in `Simulation.handleCompletion` and step through one request's life. Learn conditional breakpoints (stop only when `req.rid == 42`) and watch expressions. IntelliJ, VS Code or `jdb` all work.
- **The scientific method:** observe, form a hypothesis, predict, test, repeat. Write the hypothesis down before changing code.
- **Minimise reproductions:** cut a failing scenario down to the smallest one that still fails. Most of the regression tests in `ModelInvariantTests` are minimal reproductions; study how small they are.
- **Assertions as executable documentation:** add `assert` statements for invariants (e.g. active cores ≤ cores) and run with `java -ea`.

## Design

Use SDSim as a source of real design problems:
- **Global mutable state:** `Server` and `Request` get IDs from static counters reset by `resetIdCounter()`. Why is this a problem for tests and for running two simulations at once? Redesign it (`FUTURE_UPDATES.md` 7.2).
- **Encapsulation:** many fields are `public` and mutable (`Server.inFlightRequests`, `Request.status`). List every place that writes them. Which writes are legitimate? Design an API that makes illegal states hard to reach.
- **Immutability:** what would change if `Work` and `Specs` were immutable records?
- **Interfaces and extension points:** `LoadBalancingAlgorithm` is a good interface. What makes it good? What's missing (`FUTURE_UPDATES.md` 3.5)?
- **Legacy code:** `SPECS`, `Request.done`, `Server.schedule`, `Simulation.runBatch`. How do you remove legacy code safely? (Tests first, then deletion, then a check that nothing used it.)
- **Error handling:** find places that swallow exceptions (`catch (Exception ignored)`). When is that acceptable? What should happen instead?

## Refactoring safely

1. Make sure tests cover the behaviour you're about to touch. Add tests if not.
2. Change structure in small steps, without changing behaviour. Run tests after each step.
3. Commit each step.

**Exercise:** refactor `Simulation.run()` further: extract the stop-time logic, or make event handling pluggable. Keep the suites green throughout.

## Build systems and dependencies

- **Exercise:** add Maven or Gradle (`FUTURE_UPDATES.md` 7.1). Things to learn on the way:
  - dependency coordinates and versions;
  - why `lib/*.jar` checked into git is fragile;
  - how JavaFX modules complicate things;
  - how the JMH annotation processor generates sources (it once leaked them into git here).
- Understand classpaths. Why did the documented `javac` command fail without `lib/jmh/*`?

## Continuous integration

- **Exercise:** a GitHub Actions workflow that builds, runs the fast tests and fails on any regression. Then add a nightly job for the slow suites.
- **Question:** what should *not* run in CI? (Real-hardware benchmarks are noisy on shared runners.)

## Code review

- Review your own pull requests before anyone else does. For each change ask:
  - Is it correct?
  - Is it tested?
  - Is it the simplest version?
  - Does the name say what it does?
- Read the code-review findings from the first review of this repo (the conversation that produced `SIMULATION_ACCURACY.md` and `FUTURE_UPDATES.md`), and practise spotting similar issues in code you haven't reviewed yet.

## Logging, configuration and CLIs

- `System.out` is used about 765 times, and SLF4J is bundled but unused. Introduce structured logging in one package and feel the difference (`FUTURE_UPDATES.md` 7.4).
- The JSON parser extracts fields by searching strings. Write tests that break it (nested objects, keys inside strings), then decide: fix it, or use a real parser (`FUTURE_UPDATES.md` 7.5)?
- Design a command-line interface: `sdsim simulate scenario.yaml --seed 42 --replications 10 --output results.json`. Writing the help text first is a good way to design it.

## Documentation

- Write docs for someone who isn't you. Pick one class and write a Javadoc that explains *why* it exists, not just what it does.
- Keep claims honest and tied to evidence. `SIMULATION_ACCURACY.md` and the corrected `USER_STORY_2.md` are examples of saying exactly what was measured and no more.
