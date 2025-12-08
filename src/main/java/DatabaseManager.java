package main.java;

import java.io.FileInputStream;
import java.io.IOException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.logging.Logger;
import java.util.logging.Level;

public class DatabaseManager {

    private static final Logger logger = Logger.getLogger(DatabaseManager.class.getName());

    private String dbUrl;
    private String dbUser;
    private String dbPassword;
    private Connection connection;

    public DatabaseManager() {
        loadConfig();
        try {
            Class.forName("org.h2.Driver");
            this.connection = DriverManager.getConnection(dbUrl, dbUser, dbPassword);
            createTables();
            logger.info("Database connection established and tables created.");
        } catch (ClassNotFoundException | SQLException e) {
            logger.log(Level.SEVERE, "Error initializing database", e);
            throw new RuntimeException("Failed to initialize database", e);
        }
    }

    private void loadConfig() {
        Properties props = new Properties();
        try (FileInputStream fis = new FileInputStream("src/main/java/config.properties")) {
            props.load(fis);
            this.dbUrl = props.getProperty("db.url");
            this.dbUser = props.getProperty("db.user");
            this.dbPassword = props.getProperty("db.password");
        } catch (IOException e) {
            logger.log(Level.SEVERE, "Error loading database configuration", e);
            // Fallback to defaults
            this.dbUrl = "jdbc:h2:./bodega_db;DB_CLOSE_DELAY=-1";
            this.dbUser = "sa";
            this.dbPassword = "";
        }
    }

    private void createTables() throws SQLException {
        String createInventoryTable = "CREATE TABLE IF NOT EXISTS inventory (" +
                "node_id INT, " +
                "product_name VARCHAR(255), " +
                "quantity INT, " +
                "PRIMARY KEY (node_id, product_name)" +
                ")";

        String createNodeStateTable = "CREATE TABLE IF NOT EXISTS node_state (" +
                "node_id INT PRIMARY KEY, " +
                "is_leader BOOLEAN, " +
                "vector_clock VARCHAR(1000)" +
                ")";

        try (Statement stmt = connection.createStatement()) {
            stmt.execute(createInventoryTable);
            stmt.execute(createNodeStateTable);
        }
    }

    public void saveInventory(int nodeId, Map<String, Integer> inventory) {
        String deleteOld = "DELETE FROM inventory WHERE node_id = ?";
        String insertNew = "INSERT INTO inventory (node_id, product_name, quantity) VALUES (?, ?, ?)";

        try (PreparedStatement deleteStmt = connection.prepareStatement(deleteOld);
                PreparedStatement insertStmt = connection.prepareStatement(insertNew)) {

            deleteStmt.setInt(1, nodeId);
            deleteStmt.executeUpdate();

            for (Map.Entry<String, Integer> entry : inventory.entrySet()) {
                insertStmt.setInt(1, nodeId);
                insertStmt.setString(2, entry.getKey());
                insertStmt.setInt(3, entry.getValue());
                insertStmt.addBatch();
            }
            insertStmt.executeBatch();
            logger.info("Inventory saved for node " + nodeId);

        } catch (SQLException e) {
            logger.log(Level.SEVERE, "Error saving inventory for node " + nodeId, e);
        }
    }

    public Map<String, Integer> loadInventory(int nodeId) {
        Map<String, Integer> inventory = new HashMap<>();
        String query = "SELECT product_name, quantity FROM inventory WHERE node_id = ?";

        try (PreparedStatement stmt = connection.prepareStatement(query)) {
            stmt.setInt(1, nodeId);
            ResultSet rs = stmt.executeQuery();
            while (rs.next()) {
                inventory.put(rs.getString("product_name"), rs.getInt("quantity"));
            }
            logger.info("Inventory loaded for node " + nodeId);

        } catch (SQLException e) {
            logger.log(Level.SEVERE, "Error loading inventory for node " + nodeId, e);
        }
        return inventory;
    }

    public void saveNodeState(int nodeId, boolean isLeader, VectorClock vectorClock) {
        String upsert = """
                MERGE INTO node_state (node_id, is_leader, vector_clock)
                VALUES (?, ?, ?);
                """;

        try (PreparedStatement stmt = connection.prepareStatement(upsert)) {
            stmt.setInt(1, nodeId);
            stmt.setBoolean(2, isLeader);
            stmt.setString(3, vectorClock.toString());
            stmt.executeUpdate();
            logger.info("Node state saved for node " + nodeId);

        } catch (SQLException e) {
            logger.log(Level.SEVERE, "Error saving node state for node " + nodeId, e);
        }
    }

    // Método para recuperar el reloj guardado
    public void loadVectorClock(int nodeId, VectorClock clock) {
        String query = "SELECT vector_clock FROM node_state WHERE node_id = ?";
        try (PreparedStatement stmt = connection.prepareStatement(query)) {
            stmt.setInt(1, nodeId);
            ResultSet rs = stmt.executeQuery();
            if (rs.next()) {
                String clockStr = rs.getString("vector_clock");
                if (clockStr != null && clockStr.contains("=")) {
                    // Parsear formato: "{1=5, 2=3, 3=0}"
                    clockStr = clockStr.replace("{", "").replace("}", "");
                    String[] entries = clockStr.split(", ");
                    for (String entry : entries) {
                        String[] kv = entry.split("=");
                        int id = Integer.parseInt(kv[0]);
                        int val = Integer.parseInt(kv[1]);
                        clock.setClockValue(id, val);
                    }
                    logger.info("Reloj recuperado de BD: " + clockStr);
                }
            }
        } catch (SQLException | NumberFormatException e) {
            logger.log(Level.WARNING, "No se pudo cargar el reloj previo, iniciando en 0.", e);
        }
    }

    public void close() {
        try {
            if (connection != null && !connection.isClosed()) {
                connection.close();
                logger.info("Database connection closed.");
            }
        } catch (SQLException e) {
            logger.log(Level.SEVERE, "Error closing database connection", e);
        }
    }
}
