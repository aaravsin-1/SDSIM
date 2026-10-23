package submission.db;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Database connection manager and schema initializer for JPLB.
 * Uses SQLite via JDBC (Unit 4: JDBC Architecture & Database Connectivity).
 */
public class DatabaseManager {
    private static final String DEFAULT_DB_URL = "jdbc:sqlite:jplb.db";
    private static DatabaseManager instance;

    private final String dbUrl;

    public DatabaseManager(String dbUrl) {
        this.dbUrl = dbUrl;
        initDriver();
        initializeSchema();
    }

    public static synchronized DatabaseManager getInstance() {
        if (instance == null) {
            instance = new DatabaseManager(DEFAULT_DB_URL);
        }
        return instance;
    }

    /**
     * Initializes the SQLite JDBC driver.
     */
    private void initDriver() {
        try {
            Class.forName("org.sqlite.JDBC");
        } catch (ClassNotFoundException e) {
            throw new RuntimeException("SQLite JDBC driver not found on classpath. Ensure sqlite-jdbc.jar is present in lib/", e);
        }
    }

    /**
     * Obtains a new database connection.
     * Callers are responsible for closing the connection or using try-with-resources.
     */
    public Connection getConnection() throws SQLException {
        Connection conn = DriverManager.getConnection(dbUrl);
        // Enable foreign key constraints in SQLite
        try (Statement stmt = conn.createStatement()) {
            stmt.execute("PRAGMA foreign_keys = ON;");
        }
        return conn;
    }

    /**
     * Creates all required tables if they do not exist.
     * Satisfies Unit 4 SQL operations: DDL schema definition.
     */
    public void initializeSchema() {
        String sqlServers = "CREATE TABLE IF NOT EXISTS servers (" +
                "id TEXT PRIMARY KEY, " +
                "name TEXT NOT NULL, " +
                "region TEXT NOT NULL, " +
                "latitude REAL NOT NULL, " +
                "longitude REAL NOT NULL, " +
                "cpu_cores INTEGER NOT NULL, " +
                "ram_gb REAL NOT NULL, " +
                "status TEXT NOT NULL" +
                ");";

        String sqlRuns = "CREATE TABLE IF NOT EXISTS benchmark_runs (" +
                "id TEXT PRIMARY KEY, " +
                "timestamp INTEGER NOT NULL, " +
                "algorithm_name TEXT NOT NULL, " +
                "total_requests INTEGER NOT NULL, " +
                "completed_requests INTEGER NOT NULL, " +
                "dropped_requests INTEGER NOT NULL, " +
                "throughput_rps REAL NOT NULL, " +
                "p50_latency_ms REAL NOT NULL, " +
                "p90_latency_ms REAL NOT NULL, " +
                "p99_latency_ms REAL NOT NULL, " +
                "avg_cpu_util REAL NOT NULL" +
                ");";

        String sqlLogs = "CREATE TABLE IF NOT EXISTS request_logs (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "run_id TEXT NOT NULL, " +
                "request_id TEXT NOT NULL, " +
                "server_id TEXT NOT NULL, " +
                "latency_ms REAL NOT NULL, " +
                "status TEXT NOT NULL, " +
                "bytes_transferred INTEGER NOT NULL, " +
                "FOREIGN KEY (run_id) REFERENCES benchmark_runs(id) ON DELETE CASCADE" +
                ");";

        try (Connection conn = getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute(sqlServers);
            stmt.execute(sqlRuns);
            stmt.execute(sqlLogs);
        } catch (SQLException e) {
            throw new RuntimeException("Failed to initialize database schema", e);
        }
    }

    /**
     * Clears all tables in the database.
     */
    public void clearAllData() {
        try (Connection conn = getConnection();
             Statement stmt = conn.createStatement()) {
            stmt.execute("DELETE FROM request_logs;");
            stmt.execute("DELETE FROM benchmark_runs;");
            stmt.execute("DELETE FROM servers;");
        } catch (SQLException e) {
            throw new RuntimeException("Failed to clear database tables", e);
        }
    }

    public String getDbUrl() {
        return dbUrl;
    }
}
