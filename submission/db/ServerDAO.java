package submission.db;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/**
 * Data Access Object (DAO) interface for server fleet inventory.
 * Defines standard CRUD operations satisfying Unit 4 DAO pattern requirements.
 */
public interface ServerDAO {
    /**
     * Inserts a new server into the database (INSERT).
     */
    void insert(ServerEntity server) throws SQLException;

    /**
     * Retrieves a server by primary key (SELECT with PreparedStatement & ResultSet).
     */
    Optional<ServerEntity> findById(String id) throws SQLException;

    /**
     * Retrieves all servers in the cluster inventory (SELECT).
     */
    List<ServerEntity> findAll() throws SQLException;

    /**
     * Retrieves servers by operational status (e.g., ACTIVE, DRAINING, OFFLINE).
     */
    List<ServerEntity> findByStatus(String status) throws SQLException;

    /**
     * Updates an existing server's hardware configuration and status (UPDATE).
     */
    boolean update(ServerEntity server) throws SQLException;

    /**
     * Updates only the operational status of a server (UPDATE).
     */
    boolean updateStatus(String id, String newStatus) throws SQLException;

    /**
     * Deletes a server from inventory by ID (DELETE).
     */
    boolean delete(String id) throws SQLException;

    /**
     * Counts the total number of registered servers.
     */
    int count() throws SQLException;
}
