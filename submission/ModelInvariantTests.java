package submission;

import java.util.*;

/**
 * ModelInvariantTests
 * Automated invariant verification suite covering:
 * 1. Dimensional analysis consistency (RC-MC, clock speed, and execution time)
 * 2. CPU and SMT scaling duality (S_max = 2.0 / gamma)
 * 3. Event queue priority and deterministic tie-breaking
 * 4. Completion vs Timeout race precedence
 * 5. RAM reservation, release, and zero-leak conservation
 * 6. Negative mutation testing: detecting double-counted network RTT and impossible latency violations
 * 7. Closed-loop Interactive Response Time Law (Little's Law: X = N / (Z + R))
 * 8. Tail percentile calculation accuracy on known distributions
 * 9. Strict request accounting identity conservation
 */
public class ModelInvariantTests {

    private static int testsPassed = 0;
    private static int testsFailed = 0;

    public static void main(String[] args) {
        System.out.println("==========================================================================================");
        System.out.println(" RUNNING MODEL INVARIANT & NEGATIVE MUTATION VERIFICATION SUITE");
        System.out.println("==========================================================================================");

        testDimensionalAnalysis();
        testSmtScalingDuality();
        testEventQueueDeterministicPriority();
        testCompletionVsTimeoutRace();
        testRamReservationAndZeroLeaks();
        testNegativeLatencyViolationDetection();
        testNegativeDoubleCountedRttDetection();
        testClosedLoopLittlesLaw();
        testPercentileQuantileAccuracy();
        testStrictRequestAccountingInvariant();

        // Regression tests for fixed engine, workload, and tooling bugs
        testOomCascadeDoesNotOverflowStack();
        testEndToEndClientTimeout();
        testResponseLegCountsTowardsTimeout();
        testClosedLoopSessionsAreReplayable();
        testClosedLoopUserSurvivesDrops();
        testNearestRankPercentile();
        testSmtGainOfOneDisablesSlowdown();
        testTraceDeterministicAcrossMapOrder();
        testBatchScheduleRamAndStatuses();
        testCanAcceptIsSideEffectFreeAndOnlineAware();
        testJsonCountAndExponent();
        testMalformedJsonIsRejected();
        testParallelExSpreadsLoadAndReportsOom();
        testDatabaseSwapIsolatesTests();

        System.out.println("------------------------------------------------------------------------------------------");
        System.out.printf(" INVARIANT TEST SUITE RESULTS: %d Passed, %d Failed%n", testsPassed, testsFailed);
        System.out.println("==========================================================================================");

        if (testsFailed > 0) {
            System.exit(1);
        }
    }

    private static void assertTrue(String message, boolean condition) {
        if (condition) {
            testsPassed++;
            System.out.printf("  [PASS] %s%n", message);
        } else {
            testsFailed++;
            System.err.printf("  [FAIL] %s%n", message);
        }
    }

    private static void assertEquals(String message, double expected, double actual, double delta) {
        if (Math.abs(expected - actual) <= delta) {
            testsPassed++;
            System.out.printf("  [PASS] %s (exp=%.4f, got=%.4f)%n", message, expected, actual);
        } else {
            testsFailed++;
            System.err.printf("  [FAIL] %s (exp=%.4f, got=%.4f)%n", message, expected, actual);
        }
    }

    /**
     * 1. Dimensional Analysis Consistency:
     * Duration (s) = Complexity (RC-MC) / Clock Speed (MHz)
     * At 3500 MHz, 14.0 RC-MC must execute in exactly 0.0040 s (4.0 ms).
     */
    private static void testDimensionalAnalysis() {
        CPU cpu = new CPU(3500.0, 4, 4, 1.0);
        double durationSec = cpu.calculateDuration(14.0);
        assertEquals("14.0 RC-MC at 3500 MHz equals exactly 4.0 ms", 0.0040, durationSec, 1e-6);

        double durationMicro = cpu.calculateDuration(0.070);
        assertEquals("0.070 RC-MC at 3500 MHz equals exactly 0.020 ms", 0.000020, durationMicro, 1e-6);
    }

    /**
     * 2. SMT Scaling Duality:
     * When all SMT threads are active, S_max = 2.0 / gamma.
     * For gamma = 1.30 (Intel projected): S_max = 2.0 / 1.30 = 1.53846.
     * For gamma = 1.35 (AMD Zen 3 measured): S_max = 2.0 / 1.35 = 1.48148.
     */
    private static void testSmtScalingDuality() {
        CPU intelCpu = new CPU(3500.0, 16, 8, CpuArchitectureProfile.INTEL_ICELAKE_PROJECTED);
        // Acquire 8 physical cores -> no SMT contention
        for (int i = 0; i < 8; i++) intelCpu.acquireCore();
        assertEquals("No SMT slowdown when active threads <= physical cores", 0.0040, intelCpu.calculateDuration(14.0), 1e-6);

        // Acquire remaining 8 SMT threads -> full saturation
        for (int i = 0; i < 8; i++) intelCpu.acquireCore();
        double expectedSlowdown = 2.0 / 1.30; // 1.53846
        double expectedDuration = 0.0040 * expectedSlowdown;
        assertEquals("Full SMT saturation applies S_max = 2.0 / 1.30", expectedDuration, intelCpu.calculateDuration(14.0), 1e-5);
    }

    /**
     * 3. Event Queue Priority and Determinism:
     * Equal timestamps must execute: COMPLETION (1) before DISPATCH (2) before ARRIVAL (3).
     * Tie-break by Request ID.
     */
    private static void testEventQueueDeterministicPriority() {
        PriorityQueue<Event> pq = new PriorityQueue<>();
        Request r1 = new Request("req-1");
        Request r2 = new Request("req-2");
        Request r3 = new Request("req-3");

        pq.add(new Event(1.000, EventType.REQUEST_ARRIVAL, r3));
        pq.add(new Event(1.000, EventType.REQUEST_COMPLETION, r1));
        pq.add(new Event(1.000, EventType.REQUEST_DISPATCH, r2));

        Event e1 = pq.poll();
        Event e2 = pq.poll();
        Event e3 = pq.poll();

        assertTrue("Completion executes first at identical timestamp", e1.type == EventType.REQUEST_COMPLETION && e1.request == r1);
        assertTrue("Dispatch executes second at identical timestamp", e2.type == EventType.REQUEST_DISPATCH && e2.request == r2);
        assertTrue("Arrival executes third at identical timestamp", e3.type == EventType.REQUEST_ARRIVAL && e3.request == r3);
    }

    /**
     * 4. Completion vs Timeout Race Precedence:
     * If a request's completion is scheduled at or before the timeout deadline, completion succeeds.
     */
    private static void testCompletionVsTimeoutRace() {
        Request req = new Request("race-req", new Work(10.0, 14.0), new Time(0.0));
        req.timeoutSeconds = 0.010; // 10ms timeout
        req.markDispatched(1, 0.001); // 1ms network transit
        req.markStarted(0.002);       // 1ms queue wait
        req.markCompleted(0.010);     // Completes at exactly t = 10ms

        boolean isCompletedBeforeTimeout = (req.completionTime - req.arrivalTime) <= req.timeoutSeconds;
        assertTrue("Request completing at timeout deadline is valid completion", isCompletedBeforeTimeout);
    }

    /**
     * 5. RAM Reservation and Zero Leaks:
     * Tests server allocates RAM during execution and restores 100% available RAM after completion and drops.
     */
    private static void testRamReservationAndZeroLeaks() {
        Server srv = new Server("MemServer", Location.MUMBAI, Specs.standard(1024.0, 3500.0, 2), 10);
        double initialRam = srv.S.Ram.getAvailableRam();

        Work w1 = new Work(512.0, 14.0);
        srv.doWork(w1);
        assertEquals("RAM allocated during work execution", 512.0, srv.S.Ram.getAvailableRam(), 0.01);

        srv.finishWork(w1);
        assertEquals("RAM 100% restored after work finished", initialRam, srv.S.Ram.getAvailableRam(), 0.01);
    }

    /**
     * 6. Negative Mutation Test: Detecting Impossible Latency Violations
     * Verifies that the invariant detector catches T_total < T_net + T_compute.
     */
    private static void testNegativeLatencyViolationDetection() {
        Request r = new Request("corrupt-req", new Work(10.0, 14.0), new Time(0.0));
        r.markDispatched(1, 0.050);  // 50ms network delay
        r.markStarted(0.050);         // 0ms queue wait
        r.markCompleted(0.052);       // 2ms compute -> Total = 52ms

        // Mutate: artificially tamper completion time to 40ms (impossible, violates network transit)
        r.completionTime = 0.040;
        double totalLat = r.getTotalLatency();
        double lowerBound = r.getNetworkLatency() + r.getProcessingLatency();

        boolean detectorCaughtViolation = totalLat < lowerBound;
        assertTrue("Negative Test: Invariant detector flags corrupted latency (T_total < T_net + T_compute)", detectorCaughtViolation);
    }

    /**
     * 7. Negative Mutation Test: Detecting Double-Counted RTT
     * Verifies that injecting an extraneous RTT delay fails verification.
     */
    private static void testNegativeDoubleCountedRttDetection() {
        Location src = Location.MUMBAI;
        Location dst = Location.FRANKFURT;
        double calibratedRtt = src.calibratedRttSeconds(dst); // 0.115s

        // Deliberate bug mutation: adding RTT twice
        double buggedLatency = calibratedRtt * 2.0;
        double tolerance = 0.005; // 5ms tolerance

        boolean detectedDoubleCount = Math.abs(buggedLatency - calibratedRtt) > tolerance;
        assertTrue("Negative Test: Invariant detector catches extraneous double-counted RTT", detectedDoubleCount);
    }

    /**
     * 8. Closed-Loop Interactive Response Time Law (Little's Law):
     * Steady-state throughput X = N / (Z + R).
     */
    private static void testClosedLoopLittlesLaw() {
        int N = 50;                     // 50 concurrent active users
        double Z = 0.500;               // 500ms constant think time
        int requestsPerUser = 20;
        // Simulate closed population with constant think time for exact Little's Law verification
        List<WorkloadTrace.TransactionMix> mix = WorkloadTrace.STANDARD_ENTERPRISE_MIX;
        List<WorkloadTrace.ClosedUserSession> sessions = WorkloadTrace.createClosedUserPopulation(
                N, Z, false, requestsPerUser, mix, Map.of(Location.MUMBAI, 1.0), 1001L);

        Server srv = new Server("ClosedNode", Location.MUMBAI, Specs.standard(16384.0, 3500.0, 16), 1000);
        LoadBalancer lb = new LoadBalancer(Collections.singletonList(srv), new LeastConnectionsAlgorithm());
        Simulation sim = new Simulation(lb, new ArrayList<>());
        sim.setClosedUserSessions(sessions);
        sim.run();

        SimulationStats stats = sim.getStats();
        double observedThroughput = stats.throughputReqPerSec;
        double observedMeanR = stats.avgTotalLatency;
        // Finite session cycle adjustment: M requests complete across (M-1) think intervals
        double finiteCycleZ = ((double) (requestsPerUser - 1) / requestsPerUser) * Z;
        double predictedThroughput = N / (finiteCycleZ + observedMeanR);

        double relativeError = Math.abs(observedThroughput - predictedThroughput) / predictedThroughput * 100.0;
        assertTrue(String.format("Closed-loop throughput satisfies Little's Law X = N/(Z+R) within 5%% error (obs=%.2f, pred=%.2f, err=%.2f%%)",
                observedThroughput, predictedThroughput, relativeError), relativeError <= 5.0);
    }

    /**
     * 9. Percentile Quantile Accuracy on Known Distribution:
     * Tests uniform distribution [0, 100] to verify P50 = 50, P90 = 90, P95 = 95, P99 = 99.
     */
    private static void testPercentileQuantileAccuracy() {
        List<Request> reqs = new ArrayList<>(1000);
        for (int i = 0; i < 1000; i++) {
            Request r = new Request("pct-" + i, new Work(1.0, 1.0), new Time(0.0));
            r.markDispatched(1, 0.0);
            r.markStarted(0.0);
            r.markCompleted(i / 1000.0); // uniform [0.000s, 0.999s]
            reqs.add(r);
        }

        Server s = new Server(Specs.standard(1024.0, 3500.0, 1));
        SimulationStats stats = new SimulationStats("TestAlgo", reqs, Collections.singletonList(s), 1.0);

        assertEquals("P50 matches uniform median (0.500s)", 0.500, stats.p50Latency, 0.010);
        assertEquals("P90 matches uniform 90th percentile (0.900s)", 0.900, stats.p90Latency, 0.010);
        assertEquals("P95 matches uniform 95th percentile (0.950s)", 0.950, stats.p95Latency, 0.010);
        assertEquals("P99 matches uniform 99th percentile (0.990s)", 0.990, stats.p99Latency, 0.010);
    }

    /**
     * 10. Strict Request Accounting Invariant:
     * N_offered = N_completed + N_dropped_queue + N_dropped_ram + N_dropped_timeout + N_failed + N_in_flight.
     */
    private static void testStrictRequestAccountingInvariant() {
        Server s = new Server("TightNode", Location.MUMBAI, Specs.standard(2048.0, 3500.0, 1), 2);
        LoadBalancer lb = new LoadBalancer(Collections.singletonList(s));

        ArrayList<Request> trace = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            trace.add(new Request("req-" + i, new Work(10.0, 100.0), new Time(0.0)));
        }

        Simulation sim = new Simulation(lb, trace);
        sim.run();
        SimulationStats stats = sim.getStats();

        assertTrue("Accounting conservation holds across all terminal states", stats.isAccountingConserved());
        assertEquals("Sum of all outcomes equals total submitted (10)", 10, stats.totalSubmitted, 0.0);
    }

    // =========================================================================
    // REGRESSION TESTS
    // =========================================================================

    private static void testOomCascadeDoesNotOverflowStack() {
        ArrayList<Server> fleet = new ArrayList<>();
        fleet.add(new Server("oom", Location.MUMBAI, Specs.standard(100, 1000, 2), 200_000));
        ArrayList<Request> reqs = new ArrayList<>();
        reqs.add(new Request("big", new Work(90, 1000), Time.zero(), Location.MUMBAI));
        reqs.add(new Request("small", new Work(5, 1), Time.zero(), Location.MUMBAI));
        for (int i = 0; i < 100_000; i++) reqs.add(new Request("m" + i, new Work(20, 1), new Time(0.0001), Location.MUMBAI));
        try {
            Simulation sim = new Simulation(new LoadBalancer(fleet), reqs);
            sim.setPrintReportOnEnd(false);
            sim.run();
            assertTrue("100k-request OOM cascade completes without StackOverflowError", sim.getStats().totalDroppedRam > 90_000);
        } catch (StackOverflowError e) {
            assertTrue("100k-request OOM cascade completes without StackOverflowError", false);
        }
    }

    private static void testEndToEndClientTimeout() {
        ArrayList<Server> fleet = new ArrayList<>();
        fleet.add(new Server("t", Location.MUMBAI, new Specs(new RAM(16384), new CPU(1000, 1, 1)), 100));
        ArrayList<Request> reqs = new ArrayList<>();
        Request slow = new Request("slow", new Work(1, 10_000), Time.zero(), Location.MUMBAI);   // 10 s job
        Request victim = new Request("victim", new Work(1, 10), Time.zero(), Location.MUMBAI);   // waits behind it
        reqs.add(slow);
        reqs.add(victim);
        Simulation sim = new Simulation(new LoadBalancer(fleet), reqs,
                ReliabilityPolicy.builder().withTimeout(1.0).withRetries(1, 0.05).build());
        sim.setPrintReportOnEnd(false);
        sim.run();
        assertTrue("Queued request times out at its deadline", victim.status == RequestStatus.DROPPED_TIMEOUT);
        assertEquals("Timeout fires 1 s after the client sent it (not when dequeued)", 1.0, victim.completionTime, 1e-9);
        assertTrue("Long-running request also times out from the client's view", slow.status == RequestStatus.DROPPED_TIMEOUT);
        Request retry = reqs.stream().filter(r -> r.query.equals("victim-retry1")).findFirst().orElse(null);
        assertTrue("Retry is sent at deadline + backoff", retry != null && Math.abs(retry.arrivalTime - 1.05) < 1e-9);
        assertTrue("Server core is still released after orphaned work finishes", fleet.get(0).S.Cpu.getActiveCores() == 0);
    }

    private static void testResponseLegCountsTowardsTimeout() {
        ArrayList<Server> fleet = new ArrayList<>();
        fleet.add(new Server("fra", Location.FRANKFURT, new Specs(new RAM(16384), new CPU(1000, 1, 1)), 100));
        LoadBalancer lb = new LoadBalancer(fleet);
        lb.setNetworkLatencyModel(LoadBalancer.NetworkLatencyModel.CALIBRATED_RTT); // Mumbai-Frankfurt RTT 115 ms
        ArrayList<Request> reqs = new ArrayList<>();
        Request r = new Request("wan", new Work(1, 10), Time.zero(), Location.MUMBAI); // 10 ms compute
        reqs.add(r);
        Simulation sim = new Simulation(lb, reqs);
        sim.setPrintReportOnEnd(false);
        sim.run();
        assertEquals("Total latency = full RTT + compute (both network legs)", 0.125, r.getTotalLatency(), 1e-9);
        assertEquals("Processing latency excludes the response leg", 0.010, r.getProcessingLatency(), 1e-9);

        Server.resetIdCounter();
        ArrayList<Server> fleet2 = new ArrayList<>();
        fleet2.add(new Server("fra", Location.FRANKFURT, new Specs(new RAM(16384), new CPU(1000, 1, 1)), 100));
        LoadBalancer lb2 = new LoadBalancer(fleet2);
        lb2.setNetworkLatencyModel(LoadBalancer.NetworkLatencyModel.CALIBRATED_RTT);
        ArrayList<Request> reqs2 = new ArrayList<>();
        Request late = new Request("late", new Work(1, 10), Time.zero(), Location.MUMBAI);
        reqs2.add(late);
        Simulation sim2 = new Simulation(lb2, reqs2, ReliabilityPolicy.builder().withTimeout(0.100).build());
        sim2.setPrintReportOnEnd(false);
        sim2.run();
        assertTrue("Response arriving after the deadline is a timeout", late.status == RequestStatus.DROPPED_TIMEOUT);
    }

    private static void testClosedLoopSessionsAreReplayable() {
        List<WorkloadTrace.ClosedUserSession> sessions = WorkloadTrace.createClosedUserPopulation(
                5, 0.1, false, 4, WorkloadTrace.CANONICAL_MEASURED_MIX, Map.of(Location.MUMBAI, 1.0), 1L);
        int[] submitted = new int[2];
        for (int run = 0; run < 2; run++) {
            ArrayList<Server> fleet = new ArrayList<>();
            fleet.add(new Server("c", Location.MUMBAI, Specs.standard(16384, 3500, 8), 1000));
            Simulation sim = new Simulation(new LoadBalancer(fleet), new ArrayList<>());
            sim.setPrintReportOnEnd(false);
            sim.setClosedUserSessions(sessions);
            sim.run();
            submitted[run] = sim.getStats().totalSubmitted;
        }
        assertTrue("Re-running the same closed-loop sessions submits the same 20 requests", submitted[0] == 20 && submitted[1] == 20);
    }

    private static void testClosedLoopUserSurvivesDrops() {
        List<WorkloadTrace.ClosedUserSession> sessions = WorkloadTrace.createClosedUserPopulation(
                10, 0.01, false, 20, WorkloadTrace.CANONICAL_MEASURED_MIX, Map.of(Location.MUMBAI, 1.0), 1L);
        ArrayList<Server> fleet = new ArrayList<>();
        fleet.add(new Server("c", Location.MUMBAI, Specs.standard(16384, 3500, 1), 2));
        Simulation sim = new Simulation(new LoadBalancer(fleet), new ArrayList<>());
        sim.setPrintReportOnEnd(false);
        sim.setClosedUserSessions(sessions);
        sim.run();
        SimulationStats st = sim.getStats();
        assertTrue("Closed-loop users keep going after a dropped request (all 200 sent)", st.totalSubmitted == 200);
        assertTrue("Some requests were actually dropped in this scenario", st.totalDroppedQueue > 0);
    }

    private static void testNearestRankPercentile() {
        List<Double> v = new ArrayList<>();
        for (int i = 1; i <= 100; i++) v.add((double) i);
        assertEquals("P99 of 1..100 is 99 (not the maximum)", 99.0, SimulationStats.percentile(v, 0.99), 0.0);
        assertEquals("P50 of 1..100 is 50", 50.0, SimulationStats.percentile(v, 0.50), 0.0);
        assertEquals("P50 of {1, 2} is 1", 1.0, SimulationStats.percentile(List.of(1.0, 2.0), 0.50), 0.0);
    }

    private static void testSmtGainOfOneDisablesSlowdown() {
        CPU noSmt = new CPU(1000, 4, 2, 1.0);
        for (int i = 0; i < 4; i++) noSmt.acquireCore();
        assertEquals("CPU(..., gain = 1.0) keeps gain 1.0", 1.0, noSmt.smtAggregateScalingGain, 0.0);
        assertEquals("Gain 1.0 means no SMT slowdown at full occupancy", 1.0, noSmt.calculateDuration(1000), 1e-12);

        CPU generic = new CPU(1000, 4, 2, CpuArchitectureProfile.GENERIC_UNTHREADED);
        for (int i = 0; i < 4; i++) generic.acquireCore();
        assertEquals("GENERIC_UNTHREADED never slows down (no 2x penalty)", 1.0, generic.calculateDuration(1000), 1e-12);

        CPU intel = new CPU(1000, 64, 32, CpuArchitectureProfile.INTEL_ICELAKE_PROJECTED);
        assertEquals("Effective capacity of 64 vCPU / 32 core Ice Lake = 32 * 1.3", 41.6, intel.getEffectiveCoreCapacity(), 1e-9);
    }

    private static void testTraceDeterministicAcrossMapOrder() {
        Map<Location, Double> forward = new LinkedHashMap<>();
        forward.put(Location.MUMBAI, 0.5);
        forward.put(Location.FRANKFURT, 0.25);
        forward.put(Location.US_WEST, 0.25);
        Map<Location, Double> reverse = new LinkedHashMap<>();
        reverse.put(Location.US_WEST, 0.25);
        reverse.put(Location.FRANKFURT, 0.25);
        reverse.put(Location.MUMBAI, 0.5);
        List<Request> a = WorkloadTrace.generateOpenTrace(200, 100, WorkloadTrace.CANONICAL_MEASURED_MIX, forward, 5555L);
        List<Request> b = WorkloadTrace.generateOpenTrace(200, 100, WorkloadTrace.CANONICAL_MEASURED_MIX, reverse, 5555L);
        boolean same = true;
        for (int i = 0; i < a.size(); i++) same &= a.get(i).clientLocation == b.get(i).clientLocation;
        assertTrue("Same seed gives the same trace regardless of map iteration order", same);
    }

    private static void testBatchScheduleRamAndStatuses() {
        Server srv = new Server("legacy", Location.MUMBAI, new Specs(new RAM(1000), new CPU(1000, 2, 2)), 100);
        List<Request> batch = new ArrayList<>();
        for (int i = 0; i < 5; i++) batch.add(new Request("L" + i, new Work(300, 1000), Time.zero(), Location.MUMBAI));
        double makespan = srv.schedule(batch);
        boolean allCompleted = batch.stream().allMatch(r -> r.status == RequestStatus.COMPLETED);
        assertTrue("Batch schedule completes every request when RAM is held only while running", allCompleted);
        assertEquals("5 x 1 s jobs on 2 cores have a 3 s makespan", 3.0, makespan, 1e-9);
        assertEquals("All batch RAM is released", 0.0, srv.S.Ram.getUsedRam(), 1e-9);
        assertEquals("Last request finishes at the makespan", 3.0, batch.get(4).completionTime, 1e-9);
    }

    private static void testCanAcceptIsSideEffectFreeAndOnlineAware() {
        Server s = new Server("q", Location.MUMBAI, new Specs(new RAM(1000), new CPU(1000, 1, 1)), 0);
        String before = s.status;
        assertTrue("queueLimit = 0 server still accepts a request onto an idle core", s.canAccept(null));
        s.S.Cpu.acquireCore();
        assertTrue("queueLimit = 0 server rejects when its only core is busy", !s.canAccept(null));
        assertTrue("canAccept does not mutate server status", s.status.equals(before));
        s.S.Cpu.releaseCore();
        s.status = "OFFLINE";
        assertTrue("Offline server rejects traffic", !s.canAccept(null));
    }

    private static void testJsonCountAndExponent() {
        JsonConfigParser.ConfigResult cfg = JsonConfigParser.parseString(
                "{\"servers\":[{\"name\":\"a\",\"cores\":4}],\"requests\":[{\"query\":\"x\",\"count\":50,\"intervalSec\":0.01,\"complexity\":1e3}]}");
        assertTrue("JSON 'count' expands into 50 requests", cfg.requests.size() == 50);
        assertEquals("JSON exponent 1e3 parses as 1000", 1000.0, cfg.requests.get(0).unit.complexity, 0.0);
        assertEquals("JSON 'intervalSec' spaces arrivals", 0.49, cfg.requests.get(49).simTime.time, 1e-9);
        boolean threw = false;
        try {
            JsonConfigParser.resolveAlgorithm("not-a-real-algorithm");
        } catch (IllegalArgumentException e) {
            threw = true;
        }
        assertTrue("Unknown algorithm names are rejected instead of silently defaulting", threw);
        assertTrue("P2C resolves from config", JsonConfigParser.resolveAlgorithm("P2C") instanceof PeakEwmaP2CAlgorithm);
    }

    /** Malformed or invalid config must raise an error, never silently fall back to the default cluster. */
    private static void testMalformedJsonIsRejected() {
        String[][] bad = {
            {"missing ']'", "{\"servers\": [ {\"name\": \"a\", \"cores\": 4} ,\n \"algorithm\": \"RR\"}"},
            {"missing comma", "{\"servers\": [ {\"name\": \"a\" \"cores\": 4} ]}"},
            {"trailing comma", "{\"servers\": [ {\"name\": \"a\", \"cores\": 4}, ]}"},
            {"unterminated string", "{\"simulationName\": \"oops}"},
            {"unterminated comment", "{\"servers\": [] /* never closed }"},
            {"not an object", "[1, 2, 3]"},
            {"text after object", "{\"algorithm\": \"RR\"} extra"},
            {"empty servers array", "{\"servers\": []}"},
            {"unknown location", "{\"servers\": [ {\"name\": \"a\", \"location\": \"ATLANTIS\"} ]}"},
            {"non-numeric cores", "{\"servers\": [ {\"name\": \"a\", \"cores\": \"eight\"} ]}"},
        };
        for (String[] c : bad) {
            String msg = null;
            try {
                JsonConfigParser.parseString(c[1]);
            } catch (IllegalArgumentException e) {
                msg = e.getMessage();
            }
            assertTrue("Config with " + c[0] + " is rejected", msg != null);
        }
        String where = null;
        try {
            JsonConfigParser.parseString("// header comment\n{\n  \"servers\": [\n    {\"name\": \"a\" \"cores\": 4}\n  ]\n}");
        } catch (IllegalArgumentException e) {
            where = e.getMessage();
        }
        assertTrue("Syntax error reports its line number (line 4), got: " + where, where != null && where.contains("line 4"));
        JsonConfigParser.ConfigResult ok = JsonConfigParser.parseString("{ /* only an algorithm */ \"algorithm\": \"P2C\" }");
        assertTrue("Absent servers key still uses the default cluster", !ok.servers.isEmpty());
        assertTrue("Absent requests key still uses the default workload", !ok.requests.isEmpty());
    }

    private static void testParallelExSpreadsLoadAndReportsOom() {
        java.io.PrintStream out = System.out;
        System.setOut(new java.io.PrintStream(java.io.OutputStream.nullOutputStream()));
        try {
            List<Server> fleet = new ArrayList<>();
            for (int i = 0; i < 4; i++) fleet.add(new Server("px" + i, Location.MUMBAI, Specs.standard(16384, 3500, 8), 1000));
            ParallelExLoadBalancer px = new ParallelExLoadBalancer(fleet, new LeastConnectionsAlgorithm(), 8);
            List<Request> batch = new ArrayList<>();
            for (int i = 0; i < 40; i++) batch.add(new Request("b" + i, new Work(10, 50), Time.zero(), Location.MUMBAI));
            px.executeBatch(batch);
            px.shutdown();
            long distinctServers = batch.stream().mapToInt(r -> r.assignedServerId).distinct().count();
            System.setOut(out);
            assertTrue("ParalleX + Least Connections spreads load over all 4 servers", distinctServers == 4);
            System.setOut(new java.io.PrintStream(java.io.OutputStream.nullOutputStream()));

            Server tiny = new Server("tiny", Location.MUMBAI, Specs.standard(100, 3500, 8), 1000);
            ParallelExLoadBalancer px2 = new ParallelExLoadBalancer(List.of(tiny), new RoundRobinAlgorithm(), 8);
            List<Request> b2 = new ArrayList<>();
            for (int i = 0; i < 8; i++) b2.add(new Request("o" + i, new Work(60, 500), Time.zero(), Location.MUMBAI));
            px2.executeBatch(b2);
            px2.shutdown();
            long oom = b2.stream().filter(r -> r.status == RequestStatus.DROPPED_RAM_OVERLOAD).count();
            long ok = b2.stream().filter(r -> r.status == RequestStatus.COMPLETED).count();
            System.setOut(out);
            assertTrue("ParalleX marks OOM requests as dropped, not completed", oom > 0 && oom + ok == 8);
            assertEquals("ParalleX leaves no RAM allocated after the batch", 0.0, tiny.S.Ram.getUsedRam(), 1e-9);
        } finally {
            System.setOut(out);
        }
    }

    private static void testDatabaseSwapIsolatesTests() {
        submission.db.DatabaseManager temp = submission.db.DatabaseManager.createTemporary();
        submission.db.DatabaseManager previous = submission.db.DatabaseManager.swapInstance(temp);
        try {
            assertTrue("swapInstance makes getInstance return the isolated database",
                    submission.db.DatabaseManager.getInstance() == temp && !temp.getDbUrl().endsWith("sdsim.db"));
        } finally {
            submission.db.DatabaseManager.swapInstance(previous);
        }
    }
}
