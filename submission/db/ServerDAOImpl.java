package submission.db;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * JDBC Implementation of ServerDAO using PreparedStatements and ResultSets.
 * Implements Unit 4 CRUD operations: INSERT, SELECT, UPDATE, DELETE.
 */
public class ServerDAOImpl implements ServerDAO {
    private final DatabaseManager dbManager;

    public ServerDAOImpl(DatabaseManager dbManager) {
        this.dbManager = dbManager;
    }

    public ServerDAOImpl() {
        this(DatabaseManager.getInstance());
    }

    @Override
    public void insert(ServerEntity server) throws SQLException {
        String sql = "INSERT INTO servers (id, name, region, latitude, longitude, cpu_cores, ram_gb, status, clock_speed_mhz, queue_limit) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?);";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, server.getId());
            pstmt.setString(2, server.getName());
            pstmt.setString(3, server.getRegion());
            pstmt.setDouble(4, server.getLatitude());
            pstmt.setDouble(5, server.getLongitude());
            pstmt.setInt(6, server.getCpuCores());
            pstmt.setDouble(7, server.getRamGb());
            pstmt.setString(8, server.getStatus());
            pstmt.setDouble(9, server.getClockSpeedMhz());
            pstmt.setInt(10, server.getQueueLimit());
            pstmt.executeUpdate();
        }
    }

    @Override
    public Optional<ServerEntity> findById(String id) throws SQLException {
        String sql = "SELECT id, name, region, latitude, longitude, cpu_cores, ram_gb, status, clock_speed_mhz, queue_limit FROM servers WHERE id = ?;";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, id);
            try (ResultSet rs = pstmt.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
            }
        }
        return Optional.empty();
    }

    @Override
    public List<ServerEntity> findAll() throws SQLException {
        String sql = "SELECT id, name, region, latitude, longitude, cpu_cores, ram_gb, status, clock_speed_mhz, queue_limit FROM servers ORDER BY id ASC;";
        List<ServerEntity> list = new ArrayList<>();
        try (Connection conn = dbManager.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql);
             ResultSet rs = pstmt.executeQuery()) {
            while (rs.next()) {
                list.add(mapRow(rs));
            }
        }
        return list;
    }

    @Override
    public List<ServerEntity> findByStatus(String status) throws SQLException {
        String sql = "SELECT id, name, region, latitude, longitude, cpu_cores, ram_gb, status, clock_speed_mhz, queue_limit FROM servers WHERE status = ? ORDER BY id ASC;";
        List<ServerEntity> list = new ArrayList<>();
        try (Connection conn = dbManager.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, status);
            try (ResultSet rs = pstmt.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        }
        return list;
    }

    @Override
    public boolean update(ServerEntity server) throws SQLException {
        String sql = "UPDATE servers SET name = ?, region = ?, latitude = ?, longitude = ?, cpu_cores = ?, ram_gb = ?, status = ?, clock_speed_mhz = ?, queue_limit = ? WHERE id = ?;";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, server.getName());
            pstmt.setString(2, server.getRegion());
            pstmt.setDouble(3, server.getLatitude());
            pstmt.setDouble(4, server.getLongitude());
            pstmt.setInt(5, server.getCpuCores());
            pstmt.setDouble(6, server.getRamGb());
            pstmt.setString(7, server.getStatus());
            pstmt.setDouble(8, server.getClockSpeedMhz());
            pstmt.setInt(9, server.getQueueLimit());
            pstmt.setString(10, server.getId());
            return pstmt.executeUpdate() > 0;
        }
    }

    @Override
    public boolean updateStatus(String id, String newStatus) throws SQLException {
        String sql = "UPDATE servers SET status = ? WHERE id = ?;";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, newStatus);
            pstmt.setString(2, id);
            return pstmt.executeUpdate() > 0;
        }
    }

    @Override
    public boolean delete(String id) throws SQLException {
        String sql = "DELETE FROM servers WHERE id = ?;";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, id);
            return pstmt.executeUpdate() > 0;
        }
    }

    @Override
    public int count() throws SQLException {
        String sql = "SELECT COUNT(*) FROM servers;";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql);
             ResultSet rs = pstmt.executeQuery()) {
            if (rs.next()) {
                return rs.getInt(1);
            }
        }
        return 0;
    }

    private ServerEntity mapRow(ResultSet rs) throws SQLException {
        return new ServerEntity(
                rs.getString("id"),
                rs.getString("name"),
                rs.getString("region"),
                rs.getDouble("latitude"),
                rs.getDouble("longitude"),
                rs.getInt("cpu_cores"),
                rs.getDouble("ram_gb"),
                rs.getString("status"),
                rs.getDouble("clock_speed_mhz"),
                rs.getInt("queue_limit")
        );
    }
}
