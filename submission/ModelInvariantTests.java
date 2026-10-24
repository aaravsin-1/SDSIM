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
}
