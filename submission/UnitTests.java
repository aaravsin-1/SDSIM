package submission;

import java.util.*;
import submission.db.*;
import submission.gui.TopologyNode;

/**
 * Built-in Unit Test Suite for SDSim (Server Dynamics Simulator).
 * Fulfills todo.txt and notes.txt by providing standalone automated verification
 * of all simulator subsystems without requiring external JUnit dependencies.
 */
public class UnitTests {
    private static int testsRun = 0;
    private static int testsPassed = 0;

    public static void main(String[] args) {
        if (!runAll()) {
            System.exit(1);
        }
    }

    /**
     * Runs the suite against a throwaway SQLite database so the user's sdsim.db
     * (saved topology, fleet and benchmark history) is never cleared or overwritten.
     */
    public static boolean runAll() {
        DatabaseManager previous = DatabaseManager.swapInstance(DatabaseManager.createTemporary());
        try {
            return runAllTests();
        } finally {
            DatabaseManager.swapInstance(previous);
        }
    }

    private static boolean runAllTests() {
        testsRun = 0;
        testsPassed = 0;

        System.out.println("==========================================================================================");
        System.out.println(" RUNNING SDSim AUTOMATED TEST SUITE");
        System.out.println("==========================================================================================");

        testGeoDistanceAndLatency();
        testCpuDuration();
        testRamAllocationAndOverload();
        testServerMultiCoreBatchSchedule();
        testRoundRobinRouting();
        testLeastConnectionsRouting();
        testGeoProximityRouting();
        testDiscreteEventTimelineMonotonicity();
        testJsonConfigParser();
        testRequestTimeoutFailure();
        testClientRetryPolicy();
        testUnit4JdbcAndTransactions();
        testUnit5TopologyNodes();

        boolean exhaustivePassed = ExhaustiveSuiteTests.runAll();

        System.out.println("------------------------------------------------------------------------------------------");
        System.out.printf(" OVERALL TEST RESULTS: %d/%d Passed (%s)%n",
                testsPassed, testsRun, (testsPassed == testsRun && exhaustivePassed ? "ALL TESTS PASSED" : "FAILURES DETECTED"));
        System.out.println("==========================================================================================\n");

        return testsPassed == testsRun && exhaustivePassed;
    }

    private static void assertEquals(String testName, double expected, double actual, double delta) {
        testsRun++;
        if (Math.abs(expected - actual) <= delta) {
            testsPassed++;
            System.out.printf("  [PASS] %-45s (expected=%.4f, got=%.4f)%n", testName, expected, actual);
        } else {
            System.err.printf("  [FAIL] %-45s (expected=%.4f, got=%.4f)%n", testName, expected, actual);
        }
    }

    private static void assertTrue(String testName, boolean condition) {
        testsRun++;
        if (condition) {
            testsPassed++;
            System.out.printf("  [PASS] %-45s%n", testName);
        } else {
            System.err.printf("  [FAIL] %-45s%n", testName);
        }
    }

    private static void testGeoDistanceAndLatency() {
        double dist = Location.MUMBAI.distanceKm(Location.DELHI);
        // Distance between Mumbai and Delhi is ~1150 km
        assertTrue("Mumbai to Delhi distance (~1150 km)", dist > 1100 && dist < 1200);

        double latency = Location.MUMBAI.propagationDelaySeconds(Location.DELHI);
        // Latency should be approx (1150 / 200000) + 0.002 ~ 0.0077s (7.7ms)
        assertTrue("Mumbai to Delhi latency is between 5ms and 15ms", latency > 0.005 && latency < 0.015);

        double localLatency = Location.MUMBAI.propagationDelaySeconds(Location.MUMBAI);
        assertEquals("Intra-datacenter latency is 0.5ms", 0.0005, localLatency, 0.0001);
    }

    private static void testCpuDuration() {
        CPU cpu = new CPU(3500.0, 4); // 3500 MHz
        double duration = cpu.calculateDuration(175.0); // 175 / 3500 = 0.05s
        assertEquals("CPU duration calculation (175/3500)", 0.05, duration, 0.0001);

        assertTrue("Idle core available initially", cpu.hasIdleCore());
        cpu.acquireCore();
        assertEquals("Active cores count is 1", 1, cpu.getActiveCores(), 0);
        cpu.releaseCore();
        assertEquals("Active cores count is 0 after release", 0, cpu.getActiveCores(), 0);
    }

    private static void testRamAllocationAndOverload() {
        RAM ram = new RAM(100.0); // 100 MB
        assertTrue("Allocate 60MB succeeds", ram.allocate(60.0));
        assertEquals("Remaining RAM is 40MB", 40.0, ram.getAvailableRam(), 0.01);

        // Attempting to allocate 50MB should fail because 60 + 50 > 100
        assertTrue("Allocate additional 50MB fails (OOM)", !ram.allocate(50.0));

        ram.free(60.0);
        assertEquals("RAM restored to 100MB after freeing", 100.0, ram.getAvailableRam(), 0.01);
    }

    private static void testServerMultiCoreBatchSchedule() {
        // 1000 MHz, 4 physical cores (no SMT siblings, so no hyperthreading slowdown)
        Specs specs = new Specs(new RAM(1000.0), new CPU(1000.0, 4, 4));
        Server server = new Server(Location.MUMBAI, specs);

        // 4 requests of 100 complexity each = 0.1s each. Since 4 cores, duration should be ~0.1s total
        List<Request> batch = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            batch.add(new Request("Req" + i, new Work(10.0, 100.0), Time.zero()));
        }

        double batchDuration = server.schedule(batch);
        assertEquals("4 requests on 4 cores complete in parallel (0.1s)", 0.1, batchDuration, 0.01);
    }

    private static void testRoundRobinRouting() {
        Server.resetIdCounter();
        Request.resetIdCounter();

        List<Server> servers = List.of(
            new Server("S1", Location.MUMBAI, Specs.entryTier(), 100),
            new Server("S2", Location.DELHI, Specs.entryTier(), 100)
        );

        LoadBalancer lb = new LoadBalancer(servers, new RoundRobinAlgorithm());
        Server first = lb.route(new Request("r1"), 0.0);
        Server second = lb.route(new Request("r2"), 0.0);
        Server third = lb.route(new Request("r3"), 0.0);

        assertTrue("First request routes to S1", first == servers.get(0));
        assertTrue("Second request routes to S2", second == servers.get(1));
        assertTrue("Third request cycles back to S1", third == servers.get(0));
    }

    private static void testLeastConnectionsRouting() {
        Server s1 = new Server("S1", Location.MUMBAI, Specs.entryTier(), 100);
        Server s2 = new Server("S2", Location.MUMBAI, Specs.entryTier(), 100);
        List<Server> servers = List.of(s1, s2);

        LoadBalancer lb = new LoadBalancer(servers, new LeastConnectionsAlgorithm());

        // Fill s1 backlog
        s1.add(new Request("dummy1"));
        s1.add(new Request("dummy2"));

        // Next request should route to s2 which has 0 backlog
        Server chosen = lb.route(new Request("rNew"), 0.0);
        assertTrue("LeastConnections selects idle S2 over busy S1", chosen == s2);
    }

    private static void testGeoProximityRouting() {
        Server sMumbai = new Server("DC-Mumbai", Location.MUMBAI, Specs.midTier(), 100);
        Server sDelhi = new Server("DC-Delhi", Location.DELHI, Specs.midTier(), 100);
        List<Server> servers = List.of(sMumbai, sDelhi);

        LoadBalancer lb = new LoadBalancer(servers, new GeoProximityAlgorithm());

        Request reqFromDelhi = new Request("delhiUser", new Work(10.0, 50.0), Time.zero(), Location.DELHI);
        Server routedForDelhi = lb.route(reqFromDelhi, 0.0);
        assertTrue("Delhi user routes to Delhi data center", routedForDelhi == sDelhi);

        Request reqFromMumbai = new Request("mumbaiUser", new Work(10.0, 50.0), Time.zero(), Location.MUMBAI);
        Server routedForMumbai = lb.route(reqFromMumbai, 0.0);
        assertTrue("Mumbai user routes to Mumbai data center", routedForMumbai == sMumbai);
    }

    private static void testDiscreteEventTimelineMonotonicity() {
        Server s = new Server("SimSrv", Location.MUMBAI, Specs.entryTier(), 1000);
        ArrayList<Server> servers = new ArrayList<>(List.of(s));

        ArrayList<Request> requests = new ArrayList<>();
        requests.add(new Request("r1", new Work(10.0, 100.0), new Time(1.0)));
        requests.add(new Request("r2", new Work(10.0, 50.0), new Time(0.5)));
        requests.add(new Request("r3", new Work(10.0, 20.0), new Time(2.0)));

        Simulation sim = new Simulation(10, servers, requests);
        sim.run();

        // Verify that completion times are strictly ascending or equal to arrival times
        for (Request r : requests) {
            assertTrue("Request completion >= arrival", r.completionTime >= r.arrivalTime);
            assertTrue("Request marked completed", r.status == RequestStatus.COMPLETED);
        }
    }

    private static void testJsonConfigParser() {
        String sampleJson = """
            // SDSim Config
            {
                "simulationName": "Test Cluster",
                "algorithm": "Round Robin",
                "servers": [
                    { "name": "TestS1", "location": "MUMBAI", "ramMb": 8192, "clockSpeedMhz": 3000, "cores": 4 }
                ],
                "requests": [
                    { "query": "TestReq", "location": "DELHI", "ramMb": 20, "complexity": 100, "arrivalTimeSec": 1.5 }
                ]
            }
            """;

        JsonConfigParser.ConfigResult config = JsonConfigParser.parseString(sampleJson);
        assertTrue("Parsed simulation name", "Test Cluster".equals(config.simulationName));
        assertTrue("Parsed 1 server", config.servers.size() == 1);
        assertEquals("Server cores is 4", 4, config.servers.get(0).n_cores, 0);
        assertTrue("Parsed 1 request", config.requests.size() == 1);
        assertEquals("Request arrival time is 1.5s", 1.5, config.requests.get(0).simTime.time, 0.001);
    }

    private static void testRequestTimeoutFailure() {
        Server.resetIdCounter();
        Request.resetIdCounter();

        // 1 core server @ 1000 MHz
        Server s = new Server("TimeoutSrv", Location.MUMBAI, Specs.standard(4096, 1000, 1), 100);
        ArrayList<Server> servers = new ArrayList<>(List.of(s));

        ArrayList<Request> requests = new ArrayList<>();
        // Req1: takes 5.0 seconds (complexity=5000 on 1000MHz)
        requests.add(new Request("SlowReq", new Work(10, 5000), Time.zero()));
        // Req2: arrives at 0.01s, but has a 1.0s timeout
        requests.add(new Request("ImpatienceReq", new Work(10, 50), new Time(0.01)));

        // Strict reliability policy: 1.0s timeout, no retries
        ReliabilityPolicy policy = ReliabilityPolicy.strict();
        Simulation sim = new Simulation(new LoadBalancer(servers), requests, policy);
        sim.run();

        Request req2 = requests.get(1);
        assertTrue("Request 2 aborted with DROPPED_TIMEOUT", req2.status == RequestStatus.DROPPED_TIMEOUT);
    }

    private static void testClientRetryPolicy() {
        Server.resetIdCounter();
        Request.resetIdCounter();

        // 1 core server with queueLimit = 0 (rejects any queued request)
        Server s = new Server("DropSrv", Location.MUMBAI, Specs.standard(4096, 1000, 1), 0);
        ArrayList<Server> servers = new ArrayList<>(List.of(s));

        ArrayList<Request> requests = new ArrayList<>();
        // Req1: occupies core
        requests.add(new Request("Req1", new Work(10, 500), Time.zero()));
        // Req2: arrives simultaneously, buffer full -> dropped -> retries!
        requests.add(new Request("Req2", new Work(10, 50), Time.zero()));

        // Enable up to 2 retries with 50ms backoff
        ReliabilityPolicy policy = ReliabilityPolicy.builder().withRetries(2, 0.05).build();
        Simulation sim = new Simulation(new LoadBalancer(servers), requests, policy);
        sim.run();

        // Verify retries were created and attempted
        assertTrue("Retries were attempted (> 2 total requests in log)", requests.size() > 2);
    }

    private static void testUnit4JdbcAndTransactions() {
        try {
            DatabaseManager dbManager = DatabaseManager.getInstance();
            dbManager.clearAllData();

            ServerDAO serverDao = new ServerDAOImpl(dbManager);
            BenchmarkRunDAO runDao = new BenchmarkRunDAOImpl(dbManager);

            // 1. Server DAO CRUD
            ServerEntity s = new ServerEntity("t-srv-01", "Test-Server-01", "MUMBAI", 19.07, 72.87, 8, 32.0, "ACTIVE");
            serverDao.insert(s);
            assertTrue("Unit 4: Server inserted into DB", serverDao.findById("t-srv-01").isPresent());

            s.setStatus("DRAINING");
            serverDao.update(s);
            Optional<ServerEntity> updated = serverDao.findById("t-srv-01");
            assertTrue("Unit 4: Server status updated to DRAINING", updated.isPresent() && "DRAINING".equals(updated.get().getStatus()));

            // 2. Transaction Commit
            String runId = "test-run-" + UUID.randomUUID().toString().substring(0, 8);
            BenchmarkRunEntity run = new BenchmarkRunEntity(runId, System.currentTimeMillis(), "TestAlgo", 100, 100, 0, 500.0, 10.0, 20.0, 30.0, 50.0);
            List<RequestLogEntity> logs = new ArrayList<>();
            logs.add(new RequestLogEntity(runId, "req-1", "t-srv-01", 12.0, "COMPLETED", 1024));
            logs.add(new RequestLogEntity(runId, "req-2", "t-srv-01", 14.0, "COMPLETED", 1024));

            runDao.saveRunWithLogsTransaction(run, logs);
            assertTrue("Unit 4: Transaction committed BenchmarkRun", runDao.findById(runId).isPresent());
            assertEquals("Unit 4: Transaction committed 2 logs", 2, runDao.findLogsByRunId(runId).size(), 0);

            // 3. Transaction Rollback on Error
            String badRunId = "bad-run-" + UUID.randomUUID().toString().substring(0, 8);
            BenchmarkRunEntity badRun = new BenchmarkRunEntity(badRunId, System.currentTimeMillis(), "BadAlgo", 10, 5, 5, 50.0, 10.0, 20.0, 30.0, 50.0);
            List<RequestLogEntity> corruptLogs = new ArrayList<>();
            corruptLogs.add(new RequestLogEntity(badRunId, "req-ok", "t-srv-01", 10.0, "COMPLETED", 512));
            corruptLogs.add(new RequestLogEntity(badRunId, "req-bad", "t-srv-01", -50.0, "ERROR", 0)); // Triggers rollback

            boolean rollbackTriggered = false;
            try {
                runDao.saveRunWithLogsTransaction(badRun, corruptLogs);
            } catch (Exception e) {
                rollbackTriggered = true;
            }
            assertTrue("Unit 4: Rollback triggered on corrupt record", rollbackTriggered);
            assertTrue("Unit 4: Bad run not persisted after rollback", !runDao.findById(badRunId).isPresent());
            assertEquals("Unit 4: Zero logs persisted after rollback", 0, runDao.findLogsByRunId(badRunId).size(), 0);

            // Clean up
            serverDao.delete("t-srv-01");
            assertTrue("Unit 4: Server deleted from DB", !serverDao.findById("t-srv-01").isPresent());

        } catch (Exception e) {
            System.err.println("Unit 4 test failed: " + e.getMessage());
            assertTrue("Unit 4 tests passed without exception", false);
        }
    }

    private static void testUnit5TopologyNodes() {
        TopologyNode node = new TopologyNode("n-01", "Edge-Node", TopologyNode.NodeType.SERVER, 100.0, 200.0, "MUMBAI", 8, 32.0);
        assertTrue("Unit 5: TopologyNode contains click at center", node.contains(100.0, 200.0, 40.0));
        assertTrue("Unit 5: TopologyNode does not contain distant click", !node.contains(300.0, 400.0, 40.0));

        node.setCurrentLoadPercent(150.0); // Should clamp to 100.0
        assertEquals("Unit 5: Node load clamped to 100%", 100.0, node.getCurrentLoadPercent(), 0.001);

        node.setCurrentLoadPercent(-20.0); // Should clamp to 0.0
        assertEquals("Unit 5: Node load clamped to 0%", 0.0, node.getCurrentLoadPercent(), 0.001);
    }
}
