package com.routemind.dao;

import com.routemind.database.DBConnection;
import com.routemind.model.StopTime;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * JDBC Data Access Object for the high-volume {@code stop_times} table.
 *
 * <p>Stores GTFS arrival and departure times as {@code BIGINT} seconds from
 * service-day start (supporting times {@code >= 24:00:00}) alongside raw strings,
 * and supports JDBC batch inserts for large GTFS feeds.</p>
 */
public class StopTimeDAO {

    private static final int DEFAULT_BATCH_SIZE = 2000;

    private final DBConnection dbConnection;

    public StopTimeDAO(DBConnection dbConnection) {
        this.dbConnection = Objects.requireNonNull(dbConnection, "DBConnection must not be null");
    }

    public long insert(StopTime stopTime) throws SQLException {
        try (Connection conn = dbConnection.getConnection()) {
            return insert(conn, stopTime);
        }
    }

    public long insert(Connection conn, StopTime stopTime) throws SQLException {
        String sql = "INSERT INTO stop_times (feed_id, trip_pk, stop_pk, stop_sequence, "
                + "arrival_secs, departure_secs, arrival_time_raw, departure_time_raw, timepoint) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            bindInsertParams(ps, stopTime);
            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    long generatedPk = keys.getLong(1);
                    stopTime.setStopTimePk(generatedPk);
                    return generatedPk;
                }
            }
        }
        throw new SQLException("Inserting stop_time failed; no generated key obtained.");
    }

    /**
     * Batch-inserts a list of {@link StopTime} records using an existing transactional
     * {@link Connection} for high-throughput GTFS ingestion.
     *
     * @param conn      open transactional JDBC connection
     * @param stopTimes records to insert
     * @return number of rows submitted
     * @throws SQLException if batch execution fails
     */
    public int insertBatch(Connection conn, List<StopTime> stopTimes) throws SQLException {
        Objects.requireNonNull(stopTimes, "stopTimes must not be null");
        if (stopTimes.isEmpty()) {
            return 0;
        }

        String sql = "INSERT INTO stop_times (feed_id, trip_pk, stop_pk, stop_sequence, "
                + "arrival_secs, departure_secs, arrival_time_raw, departure_time_raw, timepoint) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
        int count = 0;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (StopTime st : stopTimes) {
                bindInsertParams(ps, st);
                ps.addBatch();
                count++;
                if (count % DEFAULT_BATCH_SIZE == 0) {
                    ps.executeBatch();
                }
            }
            if (count % DEFAULT_BATCH_SIZE != 0) {
                ps.executeBatch();
            }
        }
        return count;
    }

    public boolean update(StopTime stopTime) throws SQLException {
        String sql = "UPDATE stop_times SET stop_pk = ?, stop_sequence = ?, arrival_secs = ?, departure_secs = ?, "
                + "arrival_time_raw = ?, departure_time_raw = ?, timepoint = ? WHERE stop_time_pk = ?";
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, stopTime.getStopPk());
            ps.setInt(2, stopTime.getStopSequence());
            ps.setLong(3, stopTime.getArrivalSecs());
            ps.setLong(4, stopTime.getDepartureSecs());
            ps.setString(5, stopTime.getArrivalTimeRaw());
            ps.setString(6, stopTime.getDepartureTimeRaw());
            if (stopTime.getTimepoint() == null) {
                ps.setNull(7, Types.TINYINT);
            } else {
                ps.setInt(7, stopTime.getTimepoint());
            }
            ps.setLong(8, stopTime.getStopTimePk());
            return ps.executeUpdate() > 0;
        }
    }

    public boolean delete(long stopTimePk) throws SQLException {
        String sql = "DELETE FROM stop_times WHERE stop_time_pk = ?";
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, stopTimePk);
            return ps.executeUpdate() > 0;
        }
    }

    public Optional<StopTime> findById(long stopTimePk) throws SQLException {
        String sql = "SELECT stop_time_pk, feed_id, trip_pk, stop_pk, stop_sequence, "
                + "arrival_secs, departure_secs, arrival_time_raw, departure_time_raw, timepoint "
                + "FROM stop_times WHERE stop_time_pk = ?";
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, stopTimePk);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        }
    }

    public List<StopTime> findByTripPk(long tripPk) throws SQLException {
        String sql = "SELECT stop_time_pk, feed_id, trip_pk, stop_pk, stop_sequence, "
                + "arrival_secs, departure_secs, arrival_time_raw, departure_time_raw, timepoint "
                + "FROM stop_times WHERE trip_pk = ? ORDER BY stop_sequence ASC";
        List<StopTime> results = new ArrayList<>();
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

    public List<StopTime> findAll() throws SQLException {
        String sql = "SELECT stop_time_pk, feed_id, trip_pk, stop_pk, stop_sequence, "
                + "arrival_secs, departure_secs, arrival_time_raw, departure_time_raw, timepoint "
                + "FROM stop_times ORDER BY stop_time_pk LIMIT 500";
        List<StopTime> results = new ArrayList<>();
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                results.add(mapRow(rs));
            }
        }
        return results;
    }

    /**
     * Searches scheduled departures from a stop starting at or after {@code minDepartureSecs}.
     * Uses the covering index {@code idx_stop_times_stop_dep}.
     *
     * @param stopPk           target boardable stop primary key
     * @param minDepartureSecs earliest departure time in seconds from service-day start
     * @param limit            maximum rows to return
     * @return ordered list of scheduled {@link StopTime} departures
     * @throws SQLException if query execution fails
     */
    public List<StopTime> search(long stopPk, long minDepartureSecs, int limit) throws SQLException {
        String sql = "SELECT stop_time_pk, feed_id, trip_pk, stop_pk, stop_sequence, "
                + "arrival_secs, departure_secs, arrival_time_raw, departure_time_raw, timepoint "
                + "FROM stop_times WHERE stop_pk = ? AND departure_secs >= ? "
                + "ORDER BY departure_secs ASC LIMIT ?";
        List<StopTime> results = new ArrayList<>();
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, stopPk);
            ps.setLong(2, minDepartureSecs);
            ps.setInt(3, Math.max(1, limit));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    results.add(mapRow(rs));
                }
            }
        }
        return results;
    }

    private static void bindInsertParams(PreparedStatement ps, StopTime st) throws SQLException {
        ps.setLong(1, st.getFeedId());
        ps.setLong(2, st.getTripPk());
        ps.setLong(3, st.getStopPk());
        ps.setInt(4, st.getStopSequence());
        ps.setLong(5, st.getArrivalSecs());
        ps.setLong(6, st.getDepartureSecs());
        ps.setString(7, st.getArrivalTimeRaw());
        ps.setString(8, st.getDepartureTimeRaw());
        if (st.getTimepoint() == null) {
            ps.setNull(9, Types.TINYINT);
        } else {
            ps.setInt(9, st.getTimepoint());
        }
    }

    private static StopTime mapRow(ResultSet rs) throws SQLException {
        StopTime st = new StopTime();
        st.setStopTimePk(rs.getLong("stop_time_pk"));
        st.setFeedId(rs.getLong("feed_id"));
        st.setTripPk(rs.getLong("trip_pk"));
        st.setStopPk(rs.getLong("stop_pk"));
        st.setStopSequence(rs.getInt("stop_sequence"));
        st.setArrivalSecs(rs.getLong("arrival_secs"));
        st.setDepartureSecs(rs.getLong("departure_secs"));
        st.setArrivalTimeRaw(rs.getString("arrival_time_raw"));
        st.setDepartureTimeRaw(rs.getString("departure_time_raw"));
        int tp = rs.getInt("timepoint");
        st.setTimepoint(rs.wasNull() ? null : tp);
        return st;
    }
}
