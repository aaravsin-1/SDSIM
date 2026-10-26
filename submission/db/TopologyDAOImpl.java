package submission.db;

import submission.Location;
import submission.gui.TopologyCanvasView;
import submission.gui.TopologyNode;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * Implementation of TopologyDAO using SQLite JDBC with ACID transactions (Unit 4).
 */
public class TopologyDAOImpl implements TopologyDAO {

    private final DatabaseManager dbManager;

    public TopologyDAOImpl(DatabaseManager dbManager) {
        this.dbManager = dbManager;
    }

    @Override
    public void saveTopologyTransaction(List<TopologyNode> nodes, List<TopologyCanvasView.Link> links) throws SQLException {
        String sqlDelLinks = "DELETE FROM topology_links;";
        String sqlDelNodes = "DELETE FROM topology_nodes;";
        String sqlInsertNode = "INSERT INTO topology_nodes (id, name, type, x, y, region, cpu_cores, clock_speed_mhz, ram_gb, queue_limit, status, ip_address, port, request_complexity) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?);";
        String sqlInsertLink = "INSERT INTO topology_links (source_id, target_id, bandwidth_gbps, latency_ms, is_up, packets_routed) VALUES (?, ?, ?, ?, ?, ?);";

        // Also synchronize servers table for Fleet Manager
        String sqlDelServers = "DELETE FROM servers;";
        String sqlInsertServer = "INSERT INTO servers (id, name, region, latitude, longitude, cpu_cores, ram_gb, status, clock_speed_mhz, queue_limit) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?);";

        try (Connection conn = dbManager.getConnection()) {
            conn.setAutoCommit(false);
            try (PreparedStatement psDelLinks = conn.prepareStatement(sqlDelLinks);
                 PreparedStatement psDelNodes = conn.prepareStatement(sqlDelNodes);
                 PreparedStatement psDelServers = conn.prepareStatement(sqlDelServers);
                 PreparedStatement psNode = conn.prepareStatement(sqlInsertNode);
                 PreparedStatement psLink = conn.prepareStatement(sqlInsertLink);
                 PreparedStatement psServer = conn.prepareStatement(sqlInsertServer)) {

                psDelLinks.executeUpdate();
                psDelNodes.executeUpdate();
                psDelServers.executeUpdate();

                for (TopologyNode n : nodes) {
                    psNode.setString(1, n.getId());
                    psNode.setString(2, n.getName());
                    psNode.setString(3, n.getType().name());
                    psNode.setDouble(4, n.getX());
                    psNode.setDouble(5, n.getY());
                    psNode.setString(6, n.getRegion());
                    // Clients reuse the hardware columns for rate / RAM; complexity has its own REAL column (no truncation)
                    psNode.setInt(7, n.getType() == TopologyNode.NodeType.CLIENT ? 0 : n.getCores());
                    psNode.setDouble(8, n.getType() == TopologyNode.NodeType.CLIENT ? n.getClientRateRps() : n.getClockSpeedMhz());
                    psNode.setDouble(9, n.getType() == TopologyNode.NodeType.CLIENT ? n.getRequestRamMb() : n.getRamGb());
                    psNode.setInt(10, n.getQueueLimit());
                    psNode.setString(11, n.getStatus());
                    psNode.setString(12, n.getIpAddress());
                    psNode.setInt(13, n.getPort());
                    if (n.getType() == TopologyNode.NodeType.CLIENT) {
                        psNode.setDouble(14, n.getRequestComplexity());
                    } else {
                        psNode.setNull(14, java.sql.Types.REAL);
                    }
                    psNode.executeUpdate();

                    // Only insert into servers table if it is a SERVER node
                    if (n.getType() == TopologyNode.NodeType.SERVER) {
                        psServer.setString(1, n.getId());
                        psServer.setString(2, n.getName());
                        psServer.setString(3, n.getRegion());
                        psServer.setDouble(4, n.getLocation().latitude);
                        psServer.setDouble(5, n.getLocation().longitude);
                        psServer.setInt(6, n.getCores());
                        psServer.setDouble(7, n.getRamGb());
                        psServer.setString(8, n.getStatus());
                        psServer.setDouble(9, n.getClockSpeedMhz());
                        psServer.setInt(10, n.getQueueLimit());
                        psServer.executeUpdate();
                    }
                }

                for (TopologyCanvasView.Link l : links) {
                    psLink.setString(1, l.source.getId());
                    psLink.setString(2, l.target.getId());
                    psLink.setDouble(3, l.bandwidthGbps);
                    psLink.setDouble(4, l.latencyMs);
                    psLink.setInt(5, l.isUp ? 1 : 0);
                    psLink.setInt(6, l.packetsRouted);
                    psLink.executeUpdate();
                }

                conn.commit();
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(true);
            }
        }
    }

    @Override
    public List<TopologyNode> loadNodes() throws SQLException {
        String sql = "SELECT id, name, type, x, y, region, cpu_cores, clock_speed_mhz, ram_gb, queue_limit, status, ip_address, port, request_complexity FROM topology_nodes;";
        List<TopologyNode> list = new ArrayList<>();

        try (Connection conn = dbManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                String id = rs.getString("id");
                String name = rs.getString("name");
                String typeStr = rs.getString("type");
                double x = rs.getDouble("x");
                double y = rs.getDouble("y");
                String regionStr = rs.getString("region");
                int cores = rs.getInt("cpu_cores");
                double clock = rs.getDouble("clock_speed_mhz");
                double ram = rs.getDouble("ram_gb");
                int queue = rs.getInt("queue_limit");
                String status = rs.getString("status");
                String ip = rs.getString("ip_address");
                int port = rs.getInt("port");
                double complexity = rs.getDouble("request_complexity");
                if (rs.wasNull()) complexity = cores; // Rows saved before the column existed stored it in cpu_cores

                TopologyNode.NodeType type = TopologyNode.NodeType.valueOf(typeStr);
                Location loc = Location.MUMBAI;
                try {
                    loc = Location.valueOf(regionStr.trim().toUpperCase().replace("-", "_"));
                } catch (Exception ignored) {
                }

                TopologyNode node = new TopologyNode(id, name, type, x, y, loc, cores, clock, ram, queue, ip, port);
                if (type == TopologyNode.NodeType.CLIENT) {
                    if (clock > 0) node.setClientRateRps(clock);
                    if (complexity > 0) node.setRequestComplexity(complexity);
                    if (ram > 0) node.setRequestRamMb(ram);
                    node.determineWorkloadType();
                }
                node.setStatus(status);
                list.add(node);
            }
        }
        return list;
    }

    @Override
    public List<TopologyLinkEntity> loadLinks() throws SQLException {
        String sql = "SELECT source_id, target_id, bandwidth_gbps, latency_ms, is_up, packets_routed FROM topology_links;";
        List<TopologyLinkEntity> list = new ArrayList<>();

        try (Connection conn = dbManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                list.add(new TopologyLinkEntity(
                        rs.getString("source_id"),
                        rs.getString("target_id"),
                        rs.getDouble("bandwidth_gbps"),
                        rs.getDouble("latency_ms"),
                        rs.getInt("is_up") == 1,
                        rs.getInt("packets_routed")
                ));
            }
        }
        return list;
    }

    @Override
    public void saveConfig(String key, String value) throws SQLException {
        String sql = "INSERT INTO app_config (config_key, config_value) VALUES (?, ?) " +
                     "ON CONFLICT(config_key) DO UPDATE SET config_value = excluded.config_value;";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, key);
            ps.setString(2, value);
            ps.executeUpdate();
        }
    }

    @Override
    public String getConfig(String key) throws SQLException {
        String sql = "SELECT config_value FROM app_config WHERE config_key = ?;";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, key);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getString("config_value");
                }
            }
        }
        return null;
    }
}
