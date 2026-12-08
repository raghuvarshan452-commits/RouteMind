package com.routemind.dao;

import com.routemind.database.DBConnection;
import com.routemind.model.Trip;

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
 * JDBC Data Access Object for the feed-scoped {@code trips} table.
 */
public class TripDAO {

    private final DBConnection dbConnection;

    public TripDAO(DBConnection dbConnection) {
        this.dbConnection = Objects.requireNonNull(dbConnection, "DBConnection must not be null");
    }

    public long insert(Trip trip) throws SQLException {
        try (Connection conn = dbConnection.getConnection()) {
            return insert(conn, trip);
        }
    }

    public long insert(Connection conn, Trip trip) throws SQLException {
        String sql = "INSERT INTO trips (feed_id, route_pk, calendar_pk, gtfs_trip_id, gtfs_service_id, "
                + "direction_id, shape_id, trip_headsign, trip_short_name, wheelchair_accessible) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, trip.getFeedId());
            ps.setLong(2, trip.getRoutePk());
            setNullableLong(ps, 3, trip.getCalendarPk());
            ps.setString(4, trip.getGtfsTripId());
            ps.setString(5, trip.getGtfsServiceId());
            setNullableInt(ps, 6, trip.getDirectionId());
            ps.setString(7, trip.getShapeId());
            ps.setString(8, trip.getTripHeadsign());
            ps.setString(9, trip.getTripShortName());
            setNullableInt(ps, 10, trip.getWheelchairAccessible());
            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    long generatedPk = keys.getLong(1);
                    trip.setTripPk(generatedPk);
                    return generatedPk;
                }
            }
        }
        throw new SQLException("Inserting trip failed; no generated key obtained.");
    }

    public boolean update(Trip trip) throws SQLException {
        String sql = "UPDATE trips SET route_pk = ?, calendar_pk = ?, gtfs_service_id = ?, direction_id = ?, "
                + "shape_id = ?, trip_headsign = ?, trip_short_name = ?, wheelchair_accessible = ? WHERE trip_pk = ?";
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, trip.getRoutePk());
            setNullableLong(ps, 2, trip.getCalendarPk());
            ps.setString(3, trip.getGtfsServiceId());
            setNullableInt(ps, 4, trip.getDirectionId());
            ps.setString(5, trip.getShapeId());
            ps.setString(6, trip.getTripHeadsign());
            ps.setString(7, trip.getTripShortName());
            setNullableInt(ps, 8, trip.getWheelchairAccessible());
            ps.setLong(9, trip.getTripPk());
            return ps.executeUpdate() > 0;
        }
    }

    public boolean delete(long tripPk) throws SQLException {
        String sql = "DELETE FROM trips WHERE trip_pk = ?";
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, tripPk);
            return ps.executeUpdate() > 0;
        }
    }

    public Optional<Trip> findById(long tripPk) throws SQLException {
        String sql = "SELECT trip_pk, feed_id, route_pk, calendar_pk, gtfs_trip_id, gtfs_service_id, "
                + "direction_id, shape_id, trip_headsign, trip_short_name, wheelchair_accessible "
                + "FROM trips WHERE trip_pk = ?";
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, tripPk);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        }
    }

    public Optional<Trip> findByFeedAndGtfsId(long feedId, String gtfsTripId) throws SQLException {
        String sql = "SELECT trip_pk, feed_id, route_pk, calendar_pk, gtfs_trip_id, gtfs_service_id, "
                + "direction_id, shape_id, trip_headsign, trip_short_name, wheelchair_accessible "
                + "FROM trips WHERE feed_id = ? AND gtfs_trip_id = ?";
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, feedId);
            ps.setString(2, gtfsTripId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        }
    }

    public List<Trip> findAll() throws SQLException {
        String sql = "SELECT trip_pk, feed_id, route_pk, calendar_pk, gtfs_trip_id, gtfs_service_id, "
                + "direction_id, shape_id, trip_headsign, trip_short_name, wheelchair_accessible "
                + "FROM trips ORDER BY trip_pk LIMIT 500";
        List<Trip> results = new ArrayList<>();
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                results.add(mapRow(rs));
            }
        }
        return results;
    }

    public List<Trip> search(String headsignOrTripId) throws SQLException {
        String sql = "SELECT trip_pk, feed_id, route_pk, calendar_pk, gtfs_trip_id, gtfs_service_id, "
                + "direction_id, shape_id, trip_headsign, trip_short_name, wheelchair_accessible "
                + "FROM trips WHERE trip_headsign LIKE ? OR gtfs_trip_id LIKE ? ORDER BY trip_pk LIMIT 100";
        String pattern = "%" + Objects.requireNonNullElse(headsignOrTripId, "").trim() + "%";
        List<Trip> results = new ArrayList<>();
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, pattern);
            ps.setString(2, pattern);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    results.add(mapRow(rs));
                }
            }
        }
        return results;
    }

    private static void setNullableLong(PreparedStatement ps, int index, Long value) throws SQLException {
        if (value == null) {
            ps.setNull(index, Types.BIGINT);
        } else {
            ps.setLong(index, value);
        }
    }

    private static void setNullableInt(PreparedStatement ps, int index, Integer value) throws SQLException {
        if (value == null) {
            ps.setNull(index, Types.TINYINT);
        } else {
            ps.setInt(index, value);
        }
    }

    private static Trip mapRow(ResultSet rs) throws SQLException {
        Trip trip = new Trip();
        trip.setTripPk(rs.getLong("trip_pk"));
        trip.setFeedId(rs.getLong("feed_id"));
        trip.setRoutePk(rs.getLong("route_pk"));
        long calPk = rs.getLong("calendar_pk");
        trip.setCalendarPk(rs.wasNull() ? null : calPk);
        trip.setGtfsTripId(rs.getString("gtfs_trip_id"));
        trip.setGtfsServiceId(rs.getString("gtfs_service_id"));
        int dir = rs.getInt("direction_id");
        trip.setDirectionId(rs.wasNull() ? null : dir);
        trip.setShapeId(rs.getString("shape_id"));
        trip.setTripHeadsign(rs.getString("trip_headsign"));
        trip.setTripShortName(rs.getString("trip_short_name"));
        int wc = rs.getInt("wheelchair_accessible");
        trip.setWheelchairAccessible(rs.wasNull() ? null : wc);
        return trip;
    }
}
