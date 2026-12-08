package com.routemind.dao;

import com.routemind.database.DBConnection;
import com.routemind.model.Frequency;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * JDBC Data Access Object for the feed-scoped {@code frequencies} table.
 */
public class FrequencyDAO {

    private final DBConnection dbConnection;

    public FrequencyDAO(DBConnection dbConnection) {
        this.dbConnection = Objects.requireNonNull(dbConnection, "DBConnection must not be null");
    }

    public long insert(Frequency frequency) throws SQLException {
        try (Connection conn = dbConnection.getConnection()) {
            return insert(conn, frequency);
        }
    }

    public long insert(Connection conn, Frequency frequency) throws SQLException {
        String sql = "INSERT INTO frequencies (feed_id, trip_pk, start_secs, end_secs, headway_secs, exact_times) "
                + "VALUES (?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, frequency.getFeedId());
            ps.setLong(2, frequency.getTripPk());
            ps.setLong(3, frequency.getStartSecs());
            ps.setLong(4, frequency.getEndSecs());
            ps.setInt(5, frequency.getHeadwaySecs());
            ps.setInt(6, frequency.getExactTimes());
            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    long pk = keys.getLong(1);
                    frequency.setFrequencyPk(pk);
                    return pk;
                }
            }
        }
        throw new SQLException("Inserting frequency failed; no generated key obtained.");
    }

    public boolean delete(long frequencyPk) throws SQLException {
        String sql = "DELETE FROM frequencies WHERE frequency_pk = ?";
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, frequencyPk);
            return ps.executeUpdate() > 0;
        }
    }

    public Optional<Frequency> findById(long frequencyPk) throws SQLException {
        String sql = "SELECT frequency_pk, feed_id, trip_pk, start_secs, end_secs, headway_secs, exact_times "
                + "FROM frequencies WHERE frequency_pk = ?";
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, frequencyPk);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        }
    }

    public List<Frequency> findByTripPk(long tripPk) throws SQLException {
        String sql = "SELECT frequency_pk, feed_id, trip_pk, start_secs, end_secs, headway_secs, exact_times "
                + "FROM frequencies WHERE trip_pk = ? ORDER BY start_secs ASC";
        List<Frequency> results = new ArrayList<>();
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, tripPk);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    results.add(mapRow(rs));
                }
            }
        }
        return results;
    }

    public List<Frequency> findByFeedId(long feedId) throws SQLException {
        String sql = "SELECT frequency_pk, feed_id, trip_pk, start_secs, end_secs, headway_secs, exact_times "
                + "FROM frequencies WHERE feed_id = ? ORDER BY trip_pk, start_secs ASC";
        List<Frequency> results = new ArrayList<>();
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, feedId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    results.add(mapRow(rs));
                }
            }
        }
        return results;
    }

    private static Frequency mapRow(ResultSet rs) throws SQLException {
        Frequency f = new Frequency();
        f.setFrequencyPk(rs.getLong("frequency_pk"));
        f.setFeedId(rs.getLong("feed_id"));
        f.setTripPk(rs.getLong("trip_pk"));
        f.setStartSecs(rs.getLong("start_secs"));
        f.setEndSecs(rs.getLong("end_secs"));
        f.setHeadwaySecs(rs.getInt("headway_secs"));
        f.setExactTimes(rs.getInt("exact_times"));
        return f;
    }
}
