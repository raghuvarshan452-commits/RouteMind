package com.routemind.database;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Objects;
import java.util.Properties;

/**
 * Loads MySQL JDBC configuration from external properties files or environment
 * variables without hardcoding credentials in source code.
 *
 * <p>Resolution order (highest precedence first):</p>
 * <ol>
 *   <li>Environment variables: {@code ROUTEMIND_DB_URL}, {@code ROUTEMIND_DB_USERNAME}, {@code ROUTEMIND_DB_PASSWORD}</li>
 *   <li>External file: {@code config/database.properties} (relative to working directory)</li>
 *   <li>Classpath resource: {@code /config/database.properties}</li>
 * </ol>
 */
public final class DatabaseConfig {

    public static final String KEY_URL = "db.url";
    public static final String KEY_USERNAME = "db.username";
    public static final String KEY_PASSWORD = "db.password";

    private static final String ENV_URL = "ROUTEMIND_DB_URL";
    private static final String ENV_USERNAME = "ROUTEMIND_DB_USERNAME";
    private static final String ENV_PASSWORD = "ROUTEMIND_DB_PASSWORD";

    private static final Path DEFAULT_EXTERNAL_PATH = Paths.get("config", "database.properties");
    private static final String DEFAULT_CLASSPATH_RESOURCE = "/config/database.properties";

    private final String url;
    private final String username;
    private final String password;

    public DatabaseConfig(String url, String username, String password) {
        if (url == null || url.isBlank()) {
            throw new IllegalArgumentException("Database URL (db.url) must not be null or blank.");
        }
        if (username == null || username.isBlank()) {
            throw new IllegalArgumentException("Database username (db.username) must not be null or blank.");
        }
        this.url = url.trim();
        this.username = username.trim();
        this.password = Objects.requireNonNullElse(password, "");
    }

    /**
     * Loads configuration from the default external file, classpath resource, and
     * environment variable overrides.
     *
     * @return validated {@link DatabaseConfig} instance
     * @throws IllegalStateException if required configuration values are missing
     */
    public static DatabaseConfig load() {
        Properties props = new Properties();

        // 1. Classpath resource (lower precedence)
        try (InputStream cpStream = DatabaseConfig.class.getResourceAsStream(DEFAULT_CLASSPATH_RESOURCE)) {
            if (cpStream != null) {
                props.load(cpStream);
            }
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to read classpath resource " + DEFAULT_CLASSPATH_RESOURCE, ex);
        }

        // 2. External working-directory file (overrides classpath)
        if (Files.isRegularFile(DEFAULT_EXTERNAL_PATH)) {
            try (InputStream fileStream = Files.newInputStream(DEFAULT_EXTERNAL_PATH)) {
                props.load(fileStream);
            } catch (IOException ex) {
                throw new IllegalStateException("Failed to read external config " + DEFAULT_EXTERNAL_PATH, ex);
            }
        }

        // 3. Environment variable overrides (highest precedence)
        String resolvedUrl = firstNonBlank(System.getenv(ENV_URL), props.getProperty(KEY_URL));
        String resolvedUser = firstNonBlank(System.getenv(ENV_USERNAME), props.getProperty(KEY_USERNAME));
        String envPass = System.getenv(ENV_PASSWORD);
        String resolvedPass = (envPass != null) ? envPass : props.getProperty(KEY_PASSWORD, "");

        if (resolvedUrl == null || resolvedUser == null) {
            throw new IllegalStateException(
                    "Database configuration is incomplete. Copy src/main/resources/config/database.properties.example "
                    + "to src/main/resources/config/database.properties (or config/database.properties) "
                    + "or set ROUTEMIND_DB_URL / ROUTEMIND_DB_USERNAME / ROUTEMIND_DB_PASSWORD.");
        }

        return new DatabaseConfig(resolvedUrl, resolvedUser, resolvedPass);
    }

    /**
     * Loads configuration explicitly from a specified properties file path.
     *
     * @param propertiesPath path to a {@code .properties} file
     * @return validated {@link DatabaseConfig}
     */
    public static DatabaseConfig loadFromFile(Path propertiesPath) {
        Objects.requireNonNull(propertiesPath, "propertiesPath must not be null");
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(propertiesPath)) {
            props.load(in);
        } catch (IOException ex) {
            throw new IllegalStateException("Unable to load database configuration from " + propertiesPath, ex);
        }
        return new DatabaseConfig(
                props.getProperty(KEY_URL),
                props.getProperty(KEY_USERNAME),
                props.getProperty(KEY_PASSWORD, "")
        );
    }

    public String getUrl() {
        return url;
    }

    public String getUsername() {
        return username;
    }

    public String getPassword() {
        return password;
    }

    /**
     * Derives the MySQL server-level JDBC URL (without the target database name)
     * so {@link DatabaseInitializer} can execute {@code CREATE DATABASE IF NOT EXISTS}.
     *
     * @return server-level JDBC URL preserving query parameters
     */
    public String getServerUrl() {
        int queryIdx = url.indexOf('?');
        String base = (queryIdx >= 0) ? url.substring(0, queryIdx) : url;
        String query = (queryIdx >= 0) ? url.substring(queryIdx) : "";

        int schemeEnd = base.indexOf("://");
        if (schemeEnd < 0) {
            return url;
        }
        int dbSlash = base.indexOf('/', schemeEnd + 3);
        if (dbSlash < 0) {
            return url;
        }
        return base.substring(0, dbSlash + 1) + query;
    }

    private static String firstNonBlank(String primary, String fallback) {
        if (primary != null && !primary.isBlank()) {
            return primary.trim();
        }
        if (fallback != null && !fallback.isBlank()) {
            return fallback.trim();
        }
        return null;
    }
}
