package com.routemind.dao;

import com.routemind.database.DBConnection;
import com.routemind.model.Route;
import com.routemind.model.TransportMode;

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
 * JDBC Data Access Object for the feed-scoped {@code routes} table.
 */
public class RouteDAO {

    private final DBConnection dbConnection;

    public RouteDAO(DBConnection dbConnection) {
        this.dbConnection = Objects.requireNonNull(dbConnection, "DBConnection must not be null");
    }

    public long insert(Route route) throws SQLException {
        try (Connection conn = dbConnection.getConnection()) {
            return insert(conn, route);
        }
    }

    public long insert(Connection conn, Route route) throws SQLException {
        String sql = "INSERT INTO routes (feed_id, agency_pk, gtfs_route_id, route_short_name, route_long_name, "
                + "route_type, transport_mode, route_color, route_text_color) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, route.getFeedId());
            ps.setLong(2, route.getAgencyPk());
            ps.setString(3, route.getGtfsRouteId());
            ps.setString(4, route.getRouteShortName());
            ps.setString(5, route.getRouteLongName());
            ps.setInt(6, route.getRouteType());
            ps.setString(7, route.getTransportMode().name());
            ps.setString(8, route.getRouteColor());
            ps.setString(9, route.getRouteTextColor());
            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    long generatedPk = keys.getLong(1);
                    route.setRoutePk(generatedPk);
                    return generatedPk;
                }
            }
        }
        throw new SQLException("Inserting route failed; no generated key obtained.");
    }

    public boolean update(Route route) throws SQLException {
        String sql = "UPDATE routes SET route_short_name = ?, route_long_name = ?, route_type = ?, "
                + "transport_mode = ?, route_color = ?, route_text_color = ? WHERE route_pk = ?";
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, route.getRouteShortName());
            ps.setString(2, route.getRouteLongName());
            ps.setInt(3, route.getRouteType());
            ps.setString(4, route.getTransportMode().name());
            ps.setString(5, route.getRouteColor());
            ps.setString(6, route.getRouteTextColor());
            ps.setLong(7, route.getRoutePk());
            return ps.executeUpdate() > 0;
        }
    }

    public boolean delete(long routePk) throws SQLException {
        String sql = "DELETE FROM routes WHERE route_pk = ?";
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, routePk);
            return ps.executeUpdate() > 0;
        }
    }

    public Optional<Route> findById(long routePk) throws SQLException {
        String sql = "SELECT route_pk, feed_id, agency_pk, gtfs_route_id, route_short_name, route_long_name, "
                + "route_type, transport_mode, route_color, route_text_color "
                + "FROM routes WHERE route_pk = ?";
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, routePk);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        }
    }

    public Optional<Route> findByFeedAndGtfsId(long feedId, String gtfsRouteId) throws SQLException {
        String sql = "SELECT route_pk, feed_id, agency_pk, gtfs_route_id, route_short_name, route_long_name, "
                + "route_type, transport_mode, route_color, route_text_color "
                + "FROM routes WHERE feed_id = ? AND gtfs_route_id = ?";
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, feedId);
            ps.setString(2, gtfsRouteId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(mapRow(rs)) : Optional.empty();
            }
        }
    }

    public List<Route> findAll() throws SQLException {
        String sql = "SELECT route_pk, feed_id, agency_pk, gtfs_route_id, route_short_name, route_long_name, "
                + "route_type, transport_mode, route_color, route_text_color "
                + "FROM routes ORDER BY route_pk";
        List<Route> results = new ArrayList<>();
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                results.add(mapRow(rs));
            }
        }
        return results;
    }

    public List<Route> search(String keyword) throws SQLException {
        String sql = "SELECT route_pk, feed_id, agency_pk, gtfs_route_id, route_short_name, route_long_name, "
                + "route_type, transport_mode, route_color, route_text_color "
                + "FROM routes WHERE route_short_name LIKE ? OR route_long_name LIKE ? ORDER BY route_short_name LIMIT 100";
        String pattern = "%" + Objects.requireNonNullElse(keyword, "").trim() + "%";
        List<Route> results = new ArrayList<>();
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

    private static Route mapRow(ResultSet rs) throws SQLException {
        Route route = new Route();
        route.setRoutePk(rs.getLong("route_pk"));
        route.setFeedId(rs.getLong("feed_id"));
        route.setAgencyPk(rs.getLong("agency_pk"));
        route.setGtfsRouteId(rs.getString("gtfs_route_id"));
        route.setRouteShortName(rs.getString("route_short_name"));
        route.setRouteLongName(rs.getString("route_long_name"));
        route.setRouteType(rs.getInt("route_type"));
        route.setTransportMode(TransportMode.valueOf(rs.getString("transport_mode")));
        route.setRouteColor(rs.getString("route_color"));
        route.setRouteTextColor(rs.getString("route_text_color"));
        return route;
    }
}
