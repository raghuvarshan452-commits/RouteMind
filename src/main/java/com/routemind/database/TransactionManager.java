package com.routemind.database;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Objects;

/**
 * Provides declarative JDBC transaction boundary management with automatic
 * commit on success and guaranteed rollback on failure.
 */
public class TransactionManager {

    private static final Logger LOGGER = LoggerFactory.getLogger(TransactionManager.class);

    private final DBConnection dbConnection;

    public TransactionManager(DBConnection dbConnection) {
        this.dbConnection = Objects.requireNonNull(dbConnection, "DBConnection must not be null");
    }

    /**
     * Functional interface for transactional operations that return a result.
     *
     * @param <T> return type of the transaction
     */
    @FunctionalInterface
    public interface TransactionCallback<T> {
        T execute(Connection connection) throws SQLException;
    }

    /**
     * Functional interface for transactional operations that return no value.
     */
    @FunctionalInterface
    public interface TransactionAction {
        void execute(Connection connection) throws SQLException;
    }

    /**
     * Executes {@code callback} inside a single database transaction.
     * Commits if {@code callback} succeeds; rolls back on any {@link SQLException}
     * or {@link RuntimeException} to prevent partial writes.
     *
     * @param callback unit of work to execute transactionally
     * @param <T>      result type
     * @return value returned by {@code callback}
     * @throws SQLException if a database error occurs
     */
    public <T> T executeInTransaction(TransactionCallback<T> callback) throws SQLException {
        Objects.requireNonNull(callback, "TransactionCallback must not be null");

        try (Connection connection = dbConnection.getConnection()) {
            boolean originalAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                T result = callback.execute(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException ex) {
                rollbackQuietly(connection, ex);
                throw ex;
            } finally {
                restoreAutoCommit(connection, originalAutoCommit);
            }
        }
    }

    /**
     * Executes a void action inside a single database transaction.
     *
     * @param action unit of work to execute transactionally
     * @throws SQLException if a database error occurs
     */
    public void executeInTransaction(TransactionAction action) throws SQLException {
        Objects.requireNonNull(action, "TransactionAction must not be null");
        executeInTransaction(connection -> {
            action.execute(connection);
            return null;
        });
    }

    private static void rollbackQuietly(Connection connection, Exception cause) {
        try {
            connection.rollback();
            LOGGER.debug("Transaction rolled back due to: {}", cause.getMessage());
        } catch (SQLException rollbackEx) {
            LOGGER.error("Failed to roll back transaction cleanly.", rollbackEx);
            cause.addSuppressed(rollbackEx);
        }
    }

    private static void restoreAutoCommit(Connection connection, boolean originalAutoCommit) {
        try {
            connection.setAutoCommit(originalAutoCommit);
        } catch (SQLException ex) {
            LOGGER.warn("Could not restore autoCommit state to {}", originalAutoCommit, ex);
        }
    }
}
