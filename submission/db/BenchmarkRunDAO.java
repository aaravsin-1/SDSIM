package submission.db;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/**
 * Data Access Object (DAO) interface for benchmark telemetry and transactional logs.
 * Demonstrates Unit 4: PreparedStatement, ResultSet, and Transaction Management
 * (setAutoCommit, commit, rollback).
 */
public interface BenchmarkRunDAO {
    /**
     * Inserts a benchmark run summary record (INSERT with PreparedStatement).
     */
    void insert(BenchmarkRunEntity run) throws SQLException;

    /**
     * Retrieves a benchmark run by primary key ID (SELECT).
     */
    Optional<BenchmarkRunEntity> findById(String id) throws SQLException;

    /**
     * Retrieves all benchmark runs ordered by timestamp descending (SELECT).
     */
    List<BenchmarkRunEntity> findAll() throws SQLException;

    /**
     * Retrieves benchmark runs filtered by load balancing algorithm name (SELECT).
     */
    List<BenchmarkRunEntity> findByAlgorithm(String algorithmName) throws SQLException;

    /**
     * Deletes a benchmark run and its associated logs via cascade (DELETE).
     */
    boolean delete(String id) throws SQLException;

    /**
     * Transaction Management (Unit 4):
     * Atomically saves both the benchmark run record and a batch of request logs.
     * If any insert or validation fails, executes rollback() so no partial records persist.
     *
     * @param run  Benchmark run summary
     * @param logs Detailed list of request telemetry logs
     * @throws SQLException if a database error occurs or transaction fails
     */
    void saveRunWithLogsTransaction(BenchmarkRunEntity run, List<RequestLogEntity> logs) throws SQLException;

    /**
     * Retrieves request logs associated with a benchmark run ID.
     */
    List<RequestLogEntity> findLogsByRunId(String runId) throws SQLException;

    /**
     * Counts the total number of benchmark runs recorded.
     */
    int count() throws SQLException;
}
