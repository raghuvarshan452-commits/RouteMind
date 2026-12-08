package com.routemind.database;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Objects;

/**
 * Manages JDBC connections to the RouteMind MySQL 8 database using
 * {@link DriverManager} and externalized {@link DatabaseConfig}.
 */
public class DBConnection {

    private static final Logger LOGGER = LoggerFactory.getLogger(DBConnection.class);
    private static final int VALIDATION_TIMEOUT_SECONDS = 5;

    private final DatabaseConfig config;

    /**
     * Creates a {@code DBConnection} using the default external configuration.
     */
    public DBConnection() {
        this(DatabaseConfig.load());
    }

    /**
     * Creates a {@code DBConnection} using an explicitly supplied configuration.
     *
     * @param config validated database configuration
     */
    public DBConnection(DatabaseConfig config) {
        this.config = Objects.requireNonNull(config, "DatabaseConfig must not be null");
    }

    /**
     * Opens a new JDBC {@link Connection} to the configured {@code routemind_db} database.
     * Callers should always close connections using {@code try-with-resources}.
     *
     * @return open JDBC connection
     * @throws SQLException if MySQL cannot be reached or authentication fails
     */
    public Connection getConnection() throws SQLException {
        try {
            return DriverManager.getConnection(config.getUrl(), config.getUsername(), config.getPassword());
        } catch (SQLException ex) {
            LOGGER.error("Failed to establish JDBC connection to {}", sanitizeUrl(config.getUrl()), ex);
            throw ex;
        }
    }

    /**
     * Opens a server-level JDBC {@link Connection} (without selecting a default database),
     * used during initial schema creation.
     *
     * @return open server-level JDBC connection
     * @throws SQLException if the MySQL server cannot be reached
     */
    public Connection getServerConnection() throws SQLException {
        String serverUrl = config.getServerUrl();
        try {
            return DriverManager.getConnection(serverUrl, config.getUsername(), config.getPassword());
        } catch (SQLException ex) {
            LOGGER.error("Failed to establish server-level JDBC connection to {}", sanitizeUrl(serverUrl), ex);
            throw ex;
        }
    }

    /**
     * Verifies whether a live connection to the configured database can be established.
     *
     * @return {@code true} if MySQL responds within the validation timeout
     */
    public boolean testConnection() {
        try (Connection conn = getConnection()) {
            return conn != null && conn.isValid(VALIDATION_TIMEOUT_SECONDS);
        } catch (SQLException ex) {
            LOGGER.warn("Database connectivity check failed: {}", ex.getMessage());
            return false;
        }
    }

    public DatabaseConfig getConfig() {
        return config;
    }

    private static String sanitizeUrl(String url) {
        int queryIdx = url.indexOf('?');
        return (queryIdx >= 0) ? url.substring(0, queryIdx) : url;
    }
}
