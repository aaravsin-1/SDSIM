package submission.examples;

import submission.db.*;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Demonstrates Unit 4: JDBC and Database Connectivity.
 * Covers:
 * 1. JDBC Architecture & SQLite connection via DatabaseManager.
 * 2. SQL CRUD Operations: INSERT, SELECT, UPDATE, DELETE via ServerDAO.
 * 3. PreparedStatement and ResultSet usage.
 * 4. Transaction Management: setAutoCommit(false), commit(), and rollback().
 * 5. Data Access Object (DAO) design pattern.
 */
public class DatabaseIntegrationExample {

    public static void main(String[] args) {
        System.out.println("==========================================================================================");
        System.out.println(" SDSim UNIT 4: JDBC AND DATABASE CONNECTIVITY VERIFICATION");
        System.out.println("==========================================================================================");

        // Uses its own demo database so clearing it never touches the Studio's sdsim.db (topology, fleet, run history)
        DatabaseManager dbManager = new DatabaseManager("jdbc:sqlite:sdsim_demo.db");
        ServerDAO serverDao = new ServerDAOImpl(dbManager);
        BenchmarkRunDAO runDao = new BenchmarkRunDAOImpl(dbManager);

        // Reset demo database state for clean execution
        dbManager.clearAllData();
        System.out.println("[INFO] SQLite database initialized and schema verified.");

        // ---------------------------------------------------------------------------------------
        // Part 1: CRUD Operations via ServerDAO
        // ---------------------------------------------------------------------------------------
        System.out.println("\n--- Part 1: Server Inventory CRUD via DAO Pattern ---");
        try {
            // 1. INSERT operations
            ServerEntity s1 = new ServerEntity("srv-01", "Edge-Mumbai-01", "MUMBAI", 19.0760, 72.8777, 8, 32.0, "ACTIVE");
            ServerEntity s2 = new ServerEntity("srv-02", "Core-Frankfurt-01", "FRANKFURT", 50.1109, 8.6821, 32, 128.0, "ACTIVE");
            ServerEntity s3 = new ServerEntity("srv-03", "Edge-Singapore-01", "SINGAPORE", 1.3521, 103.8198, 16, 64.0, "ACTIVE");

            serverDao.insert(s1);
            serverDao.insert(s2);
            serverDao.insert(s3);
            System.out.printf("[INSERT] Successfully inserted 3 servers. Total count: %d%n", serverDao.count());

            // 2. SELECT operations (Find by ID and Find All)
            Optional<ServerEntity> fetched = serverDao.findById("srv-02");
            if (fetched.isPresent()) {
                System.out.printf("[SELECT] Found server by ID: %s (Region: %s, Cores: %d, RAM: %.0f GB)%n",
                        fetched.get().getName(), fetched.get().getRegion(), fetched.get().getCpuCores(), fetched.get().getRamGb());
            }

            List<ServerEntity> allServers = serverDao.findAll();
            System.out.printf("[SELECT ALL] Total registered servers retrieved: %d%n", allServers.size());
            for (ServerEntity s : allServers) {
                System.out.printf("   - Node %s [%s]: Region=%s, Cores=%d, Status=%s%n",
                        s.getId(), s.getName(), s.getRegion(), s.getCpuCores(), s.getStatus());
            }

            // 3. UPDATE operation
            s1.setStatus("MAINTENANCE");
            s1.setCpuCores(16);
            boolean updated = serverDao.update(s1);
            System.out.printf("[UPDATE] Updated server %s to status %s with 16 cores. Success: %b%n",
                    s1.getId(), s1.getStatus(), updated);

            // 4. DELETE operation
            boolean deleted = serverDao.delete("srv-03");
            System.out.printf("[DELETE] Deleted server srv-03. Success: %b. Remaining servers: %d%n",
                    deleted, serverDao.count());

        } catch (SQLException e) {
            System.err.println("[ERROR] Server DAO operation failed: " + e.getMessage());
            e.printStackTrace();
        }

        // ---------------------------------------------------------------------------------------
        // Part 2: Transaction Management (Commit & Rollback) via BenchmarkRunDAO
        // ---------------------------------------------------------------------------------------
        System.out.println("\n--- Part 2: Transaction Management (Commit & Rollback) ---");
        String validRunId = "run-" + UUID.randomUUID().toString().substring(0, 8);
        BenchmarkRunEntity validRun = new BenchmarkRunEntity(
                validRunId,
                System.currentTimeMillis(),
                "PeakEwmaP2CAlgorithm",
                5000,
                4992,
                8,
                985.4,
                14.2,
                28.5,
                45.1,
                68.4
        );

        List<RequestLogEntity> validLogs = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            validLogs.add(new RequestLogEntity(
                    validRunId,
                    "req-" + i,
                    "srv-01",
                    12.5 + i,
                    "COMPLETED",
                    2048
            ));
        }

        // Transaction Test 1: Successful Transaction Commit
        try {
            System.out.println("[TRANSACTION 1] Executing atomic transaction: BenchmarkRun + 5 RequestLogs...");
            runDao.saveRunWithLogsTransaction(validRun, validLogs);
            System.out.println("[TRANSACTION 1 SUCCESS] Transaction committed successfully.");

            List<BenchmarkRunEntity> runs = runDao.findAll();
            List<RequestLogEntity> logs = runDao.findLogsByRunId(validRunId);
            System.out.printf("   - Benchmark runs in DB : %d%n", runs.size());
            System.out.printf("   - Request logs committed: %d%n", logs.size());
        } catch (SQLException e) {
            System.err.println("[ERROR] Transaction 1 failed: " + e.getMessage());
        }

        // Transaction Test 2: Deliberate Rollback on Validation Failure
        String invalidRunId = "run-" + UUID.randomUUID().toString().substring(0, 8);
        BenchmarkRunEntity invalidRun = new BenchmarkRunEntity(
                invalidRunId,
                System.currentTimeMillis(),
                "FailingTransactionTest",
                100, 95, 5, 200.0, 10.0, 20.0, 30.0, 40.0
        );

        List<RequestLogEntity> dirtyLogs = new ArrayList<>();
        dirtyLogs.add(new RequestLogEntity(invalidRunId, "req-valid-1", "srv-01", 15.0, "COMPLETED", 1024));
        dirtyLogs.add(new RequestLogEntity(invalidRunId, "req-corrupt", "srv-01", -99.0, "ERROR", 0)); // Invalid negative latency triggers rollback!

        System.out.println("\n[TRANSACTION 2] Testing Rollback: submitting batch with corrupted record (latency = -99.0ms)...");
        try {
            runDao.saveRunWithLogsTransaction(invalidRun, dirtyLogs);
            System.err.println("[FAIL] Transaction should not have succeeded!");
        } catch (SQLException e) {
            System.out.printf("[EXPECTED ROLLBACK] Transaction aborted as expected: %s%n", e.getMessage());
        }

        // Verify that neither the run nor the first valid log was saved to the database!
        try {
            Optional<BenchmarkRunEntity> rolledBackRun = runDao.findById(invalidRunId);
            List<RequestLogEntity> rolledBackLogs = runDao.findLogsByRunId(invalidRunId);
            System.out.println("[VERIFICATION] Checking database state after rollback:");
            System.out.printf("   - Run '%s' exists in DB: %b (Expected: false)%n", invalidRunId, rolledBackRun.isPresent());
            System.out.printf("   - Logs written for '%s': %d (Expected: 0)%n", invalidRunId, rolledBackLogs.size());

            if (!rolledBackRun.isPresent() && rolledBackLogs.isEmpty()) {
                System.out.println("[PASS] Rollback verification successful: Zero dirty rows written.");
            } else {
                System.err.println("[FAIL] Rollback verification failed!");
            }
        } catch (SQLException e) {
            System.err.println("[ERROR] Verification query failed: " + e.getMessage());
        }

        System.out.println("==========================================================================================");
        System.out.println(" ALL UNIT 4 JDBC, DAO, AND TRANSACTION OPERATIONS VERIFIED");
        System.out.println("==========================================================================================");
    }
}
