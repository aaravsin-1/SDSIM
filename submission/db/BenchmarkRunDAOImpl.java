package submission.db;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * JDBC Implementation of BenchmarkRunDAO.
 * Implements Unit 4 concepts:
 * - PreparedStatement and ResultSet
 * - Transaction Management: conn.setAutoCommit(false), conn.commit(), and conn.rollback()
 * - Batch statement execution
 */
public class BenchmarkRunDAOImpl implements BenchmarkRunDAO {
    private final DatabaseManager dbManager;

    public BenchmarkRunDAOImpl(DatabaseManager dbManager) {
        this.dbManager = dbManager;
    }

    public BenchmarkRunDAOImpl() {
        this(DatabaseManager.getInstance());
    }

    @Override
    public void insert(BenchmarkRunEntity run) throws SQLException {
        String sql = "INSERT INTO benchmark_runs (id, timestamp, algorithm_name, total_requests, " +
                "completed_requests, dropped_requests, throughput_rps, p50_latency_ms, p90_latency_ms, " +
                "p99_latency_ms, avg_cpu_util) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?);";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            populateRunStatement(pstmt, run);
            pstmt.executeUpdate();
        }
    }

    @Override
    public Optional<BenchmarkRunEntity> findById(String id) throws SQLException {
        String sql = "SELECT id, timestamp, algorithm_name, total_requests, completed_requests, " +
                "dropped_requests, throughput_rps, p50_latency_ms, p90_latency_ms, p99_latency_ms, avg_cpu_util " +
                "FROM benchmark_runs WHERE id = ?;";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, id);
            try (ResultSet rs = pstmt.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRunRow(rs));
                }
            }
        }
        return Optional.empty();
    }

    @Override
    public List<BenchmarkRunEntity> findAll() throws SQLException {
        String sql = "SELECT id, timestamp, algorithm_name, total_requests, completed_requests, " +
                "dropped_requests, throughput_rps, p50_latency_ms, p90_latency_ms, p99_latency_ms, avg_cpu_util " +
                "FROM benchmark_runs ORDER BY timestamp DESC;";
        List<BenchmarkRunEntity> list = new ArrayList<>();
        try (Connection conn = dbManager.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql);
             ResultSet rs = pstmt.executeQuery()) {
            while (rs.next()) {
                list.add(mapRunRow(rs));
            }
        }
        return list;
    }

    @Override
    public List<BenchmarkRunEntity> findByAlgorithm(String algorithmName) throws SQLException {
        String sql = "SELECT id, timestamp, algorithm_name, total_requests, completed_requests, " +
                "dropped_requests, throughput_rps, p50_latency_ms, p90_latency_ms, p99_latency_ms, avg_cpu_util " +
                "FROM benchmark_runs WHERE algorithm_name = ? ORDER BY timestamp DESC;";
        List<BenchmarkRunEntity> list = new ArrayList<>();
        try (Connection conn = dbManager.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, algorithmName);
            try (ResultSet rs = pstmt.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRunRow(rs));
                }
            }
        }
        return list;
    }

    @Override
    public boolean delete(String id) throws SQLException {
        String sql = "DELETE FROM benchmark_runs WHERE id = ?;";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, id);
            return pstmt.executeUpdate() > 0;
        }
    }

    /**
     * Executes atomic transaction saving run metadata and batch request logs.
     * Manages setAutoCommit(false), commit(), and rollback() upon failure.
     */
    @Override
    public void saveRunWithLogsTransaction(BenchmarkRunEntity run, List<RequestLogEntity> logs) throws SQLException {
        String sqlRun = "INSERT INTO benchmark_runs (id, timestamp, algorithm_name, total_requests, " +
                "completed_requests, dropped_requests, throughput_rps, p50_latency_ms, p90_latency_ms, " +
                "p99_latency_ms, avg_cpu_util) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?);";

        String sqlLog = "INSERT INTO request_logs (run_id, request_id, server_id, latency_ms, status, bytes_transferred) " +
                "VALUES (?, ?, ?, ?, ?, ?);";

        Connection conn = null;
        boolean originalAutoCommit = true;

        try {
            conn = dbManager.getConnection();
            originalAutoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false); // Begin Unit 4 Transaction

            // 1. Insert parent benchmark run
            try (PreparedStatement pstmtRun = conn.prepareStatement(sqlRun)) {
                populateRunStatement(pstmtRun, run);
                pstmtRun.executeUpdate();
            }

            // 2. Batch insert individual child request logs
            if (logs != null && !logs.isEmpty()) {
                try (PreparedStatement pstmtLog = conn.prepareStatement(sqlLog)) {
                    for (RequestLogEntity log : logs) {
                        // Integrity validation: trigger failure to test rollback if latency is negative
                        if (log.getLatencyMs() < 0) {
                            throw new SQLException("Transaction validation error: Negative latency detected (" + log.getLatencyMs() + ")");
                        }
                        pstmtLog.setString(1, log.getRunId());
                        pstmtLog.setString(2, log.getRequestId());
                        pstmtLog.setString(3, log.getServerId());
                        pstmtLog.setDouble(4, log.getLatencyMs());
                        pstmtLog.setString(5, log.getStatus());
                        pstmtLog.setLong(6, log.getBytesTransferred());
                        pstmtLog.addBatch();
                    }
                    pstmtLog.executeBatch();
                }
            }

            // 3. Commit transaction on success
            conn.commit();

        } catch (Exception e) {
            // 4. Rollback transaction on error
            if (conn != null) {
                try {
                    conn.rollback();
                } catch (SQLException rollbackEx) {
                    e.addSuppressed(rollbackEx);
                }
            }
            if (e instanceof SQLException) {
                throw (SQLException) e;
            } else {
                throw new SQLException("Transaction failed and was rolled back", e);
            }
        } finally {
            if (conn != null) {
                try {
                    conn.setAutoCommit(originalAutoCommit);
                } catch (SQLException ignored) {
                }
                try {
                    conn.close();
                } catch (SQLException ignored) {
                }
            }
        }
    }

    @Override
    public List<RequestLogEntity> findLogsByRunId(String runId) throws SQLException {
        String sql = "SELECT id, run_id, request_id, server_id, latency_ms, status, bytes_transferred " +
                "FROM request_logs WHERE run_id = ? ORDER BY id ASC;";
        List<RequestLogEntity> list = new ArrayList<>();
        try (Connection conn = dbManager.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, runId);
            try (ResultSet rs = pstmt.executeQuery()) {
                while (rs.next()) {
                    list.add(new RequestLogEntity(
                            rs.getLong("id"),
                            rs.getString("run_id"),
                            rs.getString("request_id"),
                            rs.getString("server_id"),
                            rs.getDouble("latency_ms"),
                            rs.getString("status"),
                            rs.getLong("bytes_transferred")
                    ));
                }
            }
        }
        return list;
    }

    @Override
    public int count() throws SQLException {
        String sql = "SELECT COUNT(*) FROM benchmark_runs;";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql);
             ResultSet rs = pstmt.executeQuery()) {
            if (rs.next()) {
                return rs.getInt(1);
            }
        }
        return 0;
    }

    private void populateRunStatement(PreparedStatement pstmt, BenchmarkRunEntity run) throws SQLException {
        pstmt.setString(1, run.getId());
        pstmt.setLong(2, run.getTimestamp());
        pstmt.setString(3, run.getAlgorithmName());
        pstmt.setInt(4, run.getTotalRequests());
        pstmt.setInt(5, run.getCompletedRequests());
        pstmt.setInt(6, run.getDroppedRequests());
        pstmt.setDouble(7, run.getThroughputRps());
        pstmt.setDouble(8, run.getP50LatencyMs());
        pstmt.setDouble(9, run.getP90LatencyMs());
        pstmt.setDouble(10, run.getP99LatencyMs());
        pstmt.setDouble(11, run.getAvgCpuUtil());
    }

    private BenchmarkRunEntity mapRunRow(ResultSet rs) throws SQLException {
        return new BenchmarkRunEntity(
                rs.getString("id"),
                rs.getLong("timestamp"),
                rs.getString("algorithm_name"),
                rs.getInt("total_requests"),
                rs.getInt("completed_requests"),
                rs.getInt("dropped_requests"),
                rs.getDouble("throughput_rps"),
                rs.getDouble("p50_latency_ms"),
                rs.getDouble("p90_latency_ms"),
                rs.getDouble("p99_latency_ms"),
                rs.getDouble("avg_cpu_util")
        );
    }
}
