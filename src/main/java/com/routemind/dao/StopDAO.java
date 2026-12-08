package com.routemind.dao;

import com.routemind.database.DBConnection;
import com.routemind.model.Stop;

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
 * JDBC Data Access Object for the feed-scoped {@code stops} table.
 */
public class StopDAO {

    private final DBConnection dbConnection;

    public StopDAO(DBConnection dbConnection) {
        this.dbConnection = Objects.requireNonNull(dbConnection, "DBConnection must not be null");
    }

    public long insert(Stop stop) throws SQLException {
        try (Connection conn = dbConnection.getConnection()) {
            return insert(conn, stop);
        }
    }

    public long insert(Connection conn, Stop stop) throws SQLException {
        String sql = "INSERT INTO stops (feed_id, gtfs_stop_id, stop_code, stop_name, stop_desc, "
                + "stop_lat, stop_lon, zone_id, location_type, parent_station_gtfs_id) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, stop.getFeedId());
            ps.setString(2, stop.getGtfsStopId());
            ps.setString(3, stop.getStopCode());
            ps.setString(4, stop.getStopName());
            ps.setString(5, stop.getStopDesc());
            ps.setDouble(6, stop.getStopLat());
            ps.setDouble(7, stop.getStopLon());
            ps.setString(8, stop.getZoneId());
            ps.setInt(9, stop.getLocationType());
            ps.setString(10, stop.getParentStationGtfsId());
            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    long generatedPk = keys.getLong(1);
                    stop.setStopPk(generatedPk);
                    return generatedPk;
                }
            }
        }
        throw new SQLException("Inserting stop failed; no generated key obtained.");
    }

    public boolean update(Stop stop) throws SQLException {
        String sql = "UPDATE stops SET stop_code = ?, stop_name = ?, stop_desc = ?, stop_lat = ?, stop_lon = ?, "
                + "zone_id = ?, location_type = ?, parent_station_gtfs_id = ? WHERE stop_pk = ?";
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, stop.getStopCode());
            ps.setString(2, stop.getStopName());
            ps.setString(3, stop.getStopDesc());
            ps.setDouble(4, stop.getStopLat());
            ps.setDouble(5, stop.getStopLon());
            ps.setString(6, stop.getZoneId());
            ps.setInt(7, stop.getLocationType());
            ps.setString(8, stop.getParentStationGtfsId());
            ps.setLong(9, stop.getStopPk());
            return ps.executeUpdate() > 0;
        }
    }

    public boolean delete(long stopPk) throws SQLException {
        String sql = "DELETE FROM stops WHERE stop_pk = ?";
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, stopPk);
            return ps.executeUpdate() > 0;
        }
    }

    public Optional<Stop> findById(long stopPk) throws SQLException {
        String sql = "SELECT stop_pk, feed_id, gtfs_stop_id, stop_code, stop_name, stop_desc, "
                + "stop_lat, stop_lon, zone_id, location_type, parent_station_gtfs_id "
                + "FROM stops WHERE stop_pk = ?";
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, stopPk);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        }
    }

    public Optional<Stop> findByFeedAndGtfsId(long feedId, String gtfsStopId) throws SQLException {
        String sql = "SELECT stop_pk, feed_id, gtfs_stop_id, stop_code, stop_name, stop_desc, "
                + "stop_lat, stop_lon, zone_id, location_type, parent_station_gtfs_id "
                + "FROM stops WHERE feed_id = ? AND gtfs_stop_id = ?";
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, feedId);
            ps.setString(2, gtfsStopId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        }
    }

    public List<Stop> findAll() throws SQLException {
        String sql = "SELECT stop_pk, feed_id, gtfs_stop_id, stop_code, stop_name, stop_desc, "
                + "stop_lat, stop_lon, zone_id, location_type, parent_station_gtfs_id "
                + "FROM stops ORDER BY stop_pk";
        List<Stop> results = new ArrayList<>();
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                results.add(mapRow(rs));
            }
        }
        return results;
    }

    public List<Stop> search(String nameQuery) throws SQLException {
        String sql = "SELECT stop_pk, feed_id, gtfs_stop_id, stop_code, stop_name, stop_desc, "
                + "stop_lat, stop_lon, zone_id, location_type, parent_station_gtfs_id "
                + "FROM stops WHERE stop_name LIKE ? OR stop_code LIKE ? ORDER BY stop_name LIMIT 100";
        String pattern = "%" + Objects.requireNonNullElse(nameQuery, "").trim() + "%";
        List<Stop> results = new ArrayList<>();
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

    private static Stop mapRow(ResultSet rs) throws SQLException {
        Stop stop = new Stop();
        stop.setStopPk(rs.getLong("stop_pk"));
        stop.setFeedId(rs.getLong("feed_id"));
        stop.setGtfsStopId(rs.getString("gtfs_stop_id"));
        stop.setStopCode(rs.getString("stop_code"));
        stop.setStopName(rs.getString("stop_name"));
        stop.setStopDesc(rs.getString("stop_desc"));
        stop.setStopLat(rs.getDouble("stop_lat"));
        stop.setStopLon(rs.getDouble("stop_lon"));
        stop.setZoneId(rs.getString("zone_id"));
        stop.setLocationType(rs.getInt("location_type"));
        stop.setParentStationGtfsId(rs.getString("parent_station_gtfs_id"));
        return stop;
    }
}
