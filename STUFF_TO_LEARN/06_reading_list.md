# 06 — Reading list

Grouped by guide. Start with the one item marked ★ in each section.

## Testing (guide 02)
- ★ Vladimir Khorikov, *Unit Testing: Principles, Practices, and Patterns* (Manning, 2020)
- Kent Beck, *Test-Driven Development: By Example* (2002)
- Michael Feathers, *Working Effectively with Legacy Code* (2004): getting untested code under test
- jqwik user guide (property-based testing for Java): https://jqwik.net/
- PIT mutation testing: https://pitest.org/

## Core software engineering (guide 03)
- ★ John Ousterhout, *A Philosophy of Software Design* (2nd ed., 2021)
- Joshua Bloch, *Effective Java* (3rd ed., 2018)
- Scott Chacon & Ben Straub, *Pro Git* (free online): https://git-scm.com/book
- Martin Fowler, *Refactoring* (2nd ed., 2018)

## Performance and benchmarking (guide 04)
- ★ Brendan Gregg, *Systems Performance* (2nd ed., 2020)
- Torsten Hoefler & Roberto Belli, "Scientific Benchmarking of Parallel Computing Systems", SC '15
- Todd Mytkowicz et al., "Producing Wrong Data Without Doing Anything Obviously Wrong!", ASPLOS 2009
- Raj Jain, *The Art of Computer Systems Performance Analysis* (1991): the classic on experiment design and common mistakes
- Gil Tene, *How NOT to Measure Latency* (talk; several recordings online)
- Aleksey Shipilëv's JMH samples and blog posts on JVM benchmarking
- Lazowska, Zahorjan, Graham & Sevcik, *Quantitative System Performance* (free online): https://homes.cs.washington.edu/~lazowska/qsp/
- Mor Harchol-Balter, *Performance Modeling and Design of Computer Systems* (2013): queueing theory for systems people, including load balancing

## Systems programming (guide 05)
- ★ Randal Bryant & David O'Hallaron, *Computer Systems: A Programmer's Perspective* (CS:APP, 3rd ed.)
- Ulrich Drepper, "What Every Programmer Should Know About Memory" (2007, free PDF)
- Brian Goetz et al., *Java Concurrency in Practice* (2006)
- Paul McKenney, *Is Parallel Programming Hard, And, If So, What Can You Do About It?* (free online)
- Martin Thompson et al., the LMAX Disruptor technical paper, and the *Mechanical Sympathy* blog
- Agner Fog's optimisation manuals (free): https://www.agner.org/optimize/
- Michael Kerrisk, *The Linux Programming Interface* (2010): sockets, epoll, processes

## Simulation and validation (background for this project)
- `../reports/Simulator validation practices.md`: a literature review written for this repo, with links to Sargent, Law, Balci, Lazowska, SimGrid, CloudSim, gem5, uqSim and others
- Averill Law, *Simulation Modeling and Analysis* (5th ed., 2015)
- Bianca Schroeder et al., "Open Versus Closed: A Cautionary Tale", NSDI 2006
- Jeffrey Dean & Luiz André Barroso, "The Tail at Scale", Communications of the ACM, 2013
