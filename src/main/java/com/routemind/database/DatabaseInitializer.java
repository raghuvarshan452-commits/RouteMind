package com.routemind.database;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * Initializes the {@code routemind_db} MySQL 8 database by executing
 * {@code database/schema/schema.sql} (and optionally {@code indexes.sql})
 * and verifying that all required relational tables exist.
 */
public class DatabaseInitializer {

    private static final Logger LOGGER = LoggerFactory.getLogger(DatabaseInitializer.class);

    public static final Path DEFAULT_SCHEMA_PATH = Paths.get("database", "schema", "schema.sql");
    public static final Path DEFAULT_INDEXES_PATH = Paths.get("database", "schema", "indexes.sql");

    /** MySQL error code 1061: Duplicate key name (index already exists). */
    private static final int MYSQL_ERR_DUPLICATE_KEY_NAME = 1061;

    public static final List<String> REQUIRED_TABLES = List.of(
            "gtfs_feeds",
            "agencies",
            "stops",
            "routes",
            "service_calendars",
            "calendar_dates",
            "trips",
            "stop_times",
            "shapes",
            "frequencies",
            "transfers",
            "interchange_connections",
            "fare_attributes",
            "fare_rules",
            "users",
            "favourite_routes",
            "journey_history"
    );

    private final DBConnection dbConnection;

    public DatabaseInitializer(DBConnection dbConnection) {
        this.dbConnection = Objects.requireNonNull(dbConnection, "DBConnection must not be null");
    }

    /**
     * Executes {@code database/schema/schema.sql} and {@code database/schema/indexes.sql}
     * and verifies that all required tables are present.
     *
     * @return detailed {@link InitializationStatus} report
     * @throws SQLException if SQL execution fails
     * @throws IOException  if a schema script file cannot be read
     */
    public InitializationStatus initialize() throws SQLException, IOException {
        return initialize(DEFAULT_SCHEMA_PATH, DEFAULT_INDEXES_PATH);
    }

    /**
     * Executes the provided schema SQL script (and optional index script) and
     * verifies table existence.
     *
     * @param schemaSqlPath  path to {@code schema.sql}
     * @param indexesSqlPath optional path to {@code indexes.sql} (may be {@code null})
     * @return detailed {@link InitializationStatus} report
     * @throws SQLException if SQL execution fails
     * @throws IOException  if a SQL script cannot be read
     */
    public InitializationStatus initialize(Path schemaSqlPath, Path indexesSqlPath)
            throws SQLException, IOException {
        Objects.requireNonNull(schemaSqlPath, "schemaSqlPath must not be null");

        LOGGER.info("Initializing routemind_db using schema script: {}", schemaSqlPath);
        List<String> schemaStatements = parseSqlStatements(schemaSqlPath);

        try (Connection serverConn = dbConnection.getServerConnection();
             Statement stmt = serverConn.createStatement()) {
            for (String sql : schemaStatements) {
                stmt.execute(sql);
            }
        }

        if (indexesSqlPath != null && Files.isRegularFile(indexesSqlPath)) {
            LOGGER.info("Applying secondary indexes from: {}", indexesSqlPath);
            List<String> indexStatements = parseSqlStatements(indexesSqlPath);
            try (Connection dbConn = dbConnection.getConnection();
                 Statement stmt = dbConn.createStatement()) {
                for (String sql : indexStatements) {
                    try {
                        stmt.execute(sql);
                    } catch (SQLException ex) {
                        if (ex.getErrorCode() == MYSQL_ERR_DUPLICATE_KEY_NAME) {
                            LOGGER.debug("Index already exists; skipping statement: {}", sql);
                        } else {
                            throw ex;
                        }
                    }
                }
            }
        }

        return verifyRequiredTables();
    }

    /**
     * Inspects {@code routemind_db} metadata and verifies that all required tables exist.
     *
     * @return verification status containing present and missing tables
     * @throws SQLException if metadata inspection fails
     */
    public InitializationStatus verifyRequiredTables() throws SQLException {
        Set<String> existingTables = new LinkedHashSet<>();

        try (Connection conn = dbConnection.getConnection()) {
            DatabaseMetaData metaData = conn.getMetaData();
            String catalog = conn.getCatalog();
            try (ResultSet rs = metaData.getTables(catalog, null, "%", new String[]{"TABLE"})) {
                while (rs.next()) {
                    String tableName = rs.getString("TABLE_NAME");
                    if (tableName != null) {
                        existingTables.add(tableName.toLowerCase(Locale.ROOT));
                    }
                }
            }
        }

        List<String> verified = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        for (String required : REQUIRED_TABLES) {
            if (existingTables.contains(required.toLowerCase(Locale.ROOT))) {
                verified.add(required);
            } else {
                missing.add(required);
            }
        }

        boolean success = missing.isEmpty();
        String message = success
                ? "Database routemind_db initialized successfully (" + verified.size() + " required tables verified)."
                : "Database initialization incomplete; missing tables: " + String.join(", ", missing);

        if (success) {
            LOGGER.info(message);
        } else {
            LOGGER.warn(message);
        }

        return new InitializationStatus(success, verified, missing, message);
    }

    /**
     * Parses a SQL script file into executable statements separated by semicolons,
     * stripping single-line {@code --} comments and ignoring semicolons inside
     * single-quoted SQL string literals.
     */
    static List<String> parseSqlStatements(Path sqlFile) throws IOException {
        List<String> lines = Files.readAllLines(sqlFile, StandardCharsets.UTF_8);
        StringBuilder cleaned = new StringBuilder();
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("--")) {
                continue;
            }
            cleaned.append(line).append('\n');
        }

        List<String> statements = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inSingleQuote = false;
        String script = cleaned.toString();

        for (int i = 0; i < script.length(); i++) {
            char ch = script.charAt(i);
            if (ch == '\'') {
                // Handle escaped '' inside SQL string literals
                if (inSingleQuote && i + 1 < script.length() && script.charAt(i + 1) == '\'') {
                    current.append("''");
                    i++;
                    continue;
                }
                inSingleQuote = !inSingleQuote;
                current.append(ch);
            } else if (ch == ';' && !inSingleQuote) {
                String stmt = current.toString().trim();
                if (!stmt.isEmpty()) {
                    statements.add(stmt);
                }
                current.setLength(0);
            } else {
                current.append(ch);
            }
        }

        String trailing = current.toString().trim();
        if (!trailing.isEmpty()) {
            statements.add(trailing);
        }
        return statements;
    }

    /**
     * Immutable result object describing database initialization and table verification status.
     */
    public static final class InitializationStatus {
        private final boolean success;
        private final List<String> verifiedTables;
        private final List<String> missingTables;
        private final String message;

        public InitializationStatus(boolean success, List<String> verifiedTables,
                                    List<String> missingTables, String message) {
            this.success = success;
            this.verifiedTables = Collections.unmodifiableList(new ArrayList<>(verifiedTables));
            this.missingTables = Collections.unmodifiableList(new ArrayList<>(missingTables));
            this.message = message;
        }

        public boolean isSuccess() {
            return success;
        }

        public List<String> getVerifiedTables() {
            return verifiedTables;
        }

        public List<String> getMissingTables() {
            return missingTables;
        }

        public String getMessage() {
            return message;
        }
    }
}
