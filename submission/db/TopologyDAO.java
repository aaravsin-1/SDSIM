package submission.db;

import submission.gui.TopologyCanvasView;
import submission.gui.TopologyNode;

import java.sql.SQLException;
import java.util.List;

/**
 * Data Access Object interface for full application topology persistence (Unit 4).
 * Stores and loads nodes, links, and global appliance settings atomically.
 */
public interface TopologyDAO {
    void saveTopologyTransaction(List<TopologyNode> nodes, List<TopologyCanvasView.Link> links) throws SQLException;
    List<TopologyNode> loadNodes() throws SQLException;
    List<TopologyLinkEntity> loadLinks() throws SQLException;
    void saveConfig(String key, String value) throws SQLException;
    String getConfig(String key) throws SQLException;
}
