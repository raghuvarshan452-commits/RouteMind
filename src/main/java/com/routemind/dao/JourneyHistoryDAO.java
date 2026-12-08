package com.routemind.dao;

import com.routemind.database.DBConnection;
import com.routemind.model.JourneyHistory;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * JDBC Data Access Object for the {@code journey_history} table.
 */
public class JourneyHistoryDAO {

    private final DBConnection dbConnection;

    public JourneyHistoryDAO(DBConnection dbConnection) {
        this.dbConnection = Objects.requireNonNull(dbConnection, "DBConnection must not be null");
    }

    public long insert(JourneyHistory history) throws SQLException {
        try (Connection conn = dbConnection.getConnection()) {
            return insert(conn, history);
        }
    }

    public long insert(Connection conn, JourneyHistory history) throws SQLException {
        String sql = "INSERT INTO journey_history (user_id, origin_stop_pk, destination_stop_pk, "
                + "optimization_criterion, selected_modes, service_date, departure_secs, result_found) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            if (history.getUserId() == null) {
                ps.setNull(1, Types.BIGINT);
            } else {
                ps.setLong(1, history.getUserId());
            }
            ps.setLong(2, history.getOriginStopPk());
            ps.setLong(3, history.getDestinationStopPk());
            ps.setString(4, history.getOptimizationCriterion());
            ps.setString(5, history.getSelectedModes());
            ps.setDate(6, Date.valueOf(history.getServiceDate()));
            ps.setLong(7, history.getDepartureSecs());
            ps.setBoolean(8, history.isResultFound());
            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    long generatedId = keys.getLong(1);
                    history.setHistoryId(generatedId);
                    return generatedId;
                }
            }
        }
        throw new SQLException("Inserting journey_history failed; no generated key obtained.");
    }

    public boolean delete(long historyId) throws SQLException {
        String sql = "DELETE FROM journey_history WHERE history_id = ?";
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, historyId);
            return ps.executeUpdate() > 0;
        }
    }

    public Optional<JourneyHistory> findById(long historyId) throws SQLException {
        String sql = "SELECT history_id, user_id, origin_stop_pk, destination_stop_pk, optimization_criterion, "
                + "selected_modes, service_date, departure_secs, result_found, searched_at "
                + "FROM journey_history WHERE history_id = ?";
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, historyId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        }
    }

    public List<JourneyHistory> findAll() throws SQLException {
        String sql = "SELECT history_id, user_id, origin_stop_pk, destination_stop_pk, optimization_criterion, "
                + "selected_modes, service_date, departure_secs, result_found, searched_at "
                + "FROM journey_history ORDER BY searched_at DESC LIMIT 200";
        List<JourneyHistory> results = new ArrayList<>();
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                results.add(mapRow(rs));
            }
        }
        return results;
    }

    public List<JourneyHistory> searchByUserId(long userId, int limit) throws SQLException {
        String sql = "SELECT history_id, user_id, origin_stop_pk, destination_stop_pk, optimization_criterion, "
                + "selected_modes, service_date, departure_secs, result_found, searched_at "
                + "FROM journey_history WHERE user_id = ? ORDER BY searched_at DESC LIMIT ?";
        List<JourneyHistory> results = new ArrayList<>();
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, userId);
            ps.setInt(2, Math.max(1, limit));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    results.add(mapRow(rs));
                }
            }
        }
        return results;
    }

    private static JourneyHistory mapRow(ResultSet rs) throws SQLException {
        JourneyHistory entry = new JourneyHistory();
        entry.setHistoryId(rs.getLong("history_id"));
        long uid = rs.getLong("user_id");
        entry.setUserId(rs.wasNull() ? null : uid);
        entry.setOriginStopPk(rs.getLong("origin_stop_pk"));
        entry.setDestinationStopPk(rs.getLong("destination_stop_pk"));
        entry.setOptimizationCriterion(rs.getString("optimization_criterion"));
        entry.setSelectedModes(rs.getString("selected_modes"));
        Date svcDate = rs.getDate("service_date");
        if (svcDate != null) {
            entry.setServiceDate(svcDate.toLocalDate());
        }
        entry.setDepartureSecs(rs.getLong("departure_secs"));
        entry.setResultFound(rs.getBoolean("result_found"));
        Timestamp searched = rs.getTimestamp("searched_at");
        if (searched != null) {
            entry.setSearchedAt(searched.toLocalDateTime());
        }
        return entry;
    }
}
