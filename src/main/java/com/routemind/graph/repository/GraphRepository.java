package com.routemind.graph.repository;

import com.routemind.database.DBConnection;
import com.routemind.graph.GraphNode;
import com.routemind.graph.exception.GraphBuildException;
import com.routemind.model.TransportMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * JDBC repository that loads multimodal transport graph inputs efficiently from
 * MySQL 8 ({@code routemind_db}) using only active, {@code COMPLETED} GTFS feeds.
 *
 * <p>Avoids N+1 queries and uses MySQL Connector/J streaming ({@code Integer.MIN_VALUE}
 * fetch size) for the ~1.49M-row {@code stop_times} join to prevent heap duplication.</p>
 */
public class GraphRepository {

    private static final Logger LOGGER = LoggerFactory.getLogger(GraphRepository.class);

    private static final String SQL_ACTIVE_FEEDS =
            "SELECT feed_id, feed_code, feed_name, feed_version "
                    + "FROM gtfs_feeds "
                    + "WHERE import_status = 'COMPLETED' AND is_active = 1 "
                    + "ORDER BY feed_id ASC";

    private static final String SQL_LOAD_STOPS =
            "SELECT s.stop_pk, s.feed_id, s.gtfs_stop_id, s.stop_name, s.stop_lat, s.stop_lon, "
                    + "s.location_type, s.parent_station_gtfs_id, f.feed_code "
                    + "FROM stops s "
                    + "INNER JOIN gtfs_feeds f ON s.feed_id = f.feed_id "
                    + "WHERE f.import_status = 'COMPLETED' AND f.is_active = 1 "
                    + "ORDER BY s.stop_pk ASC";

    private static final String SQL_STREAM_STOP_TIMES =
            "SELECT st.feed_id, st.trip_pk, t.route_pk, r.transport_mode, "
                    + "st.stop_pk, st.stop_sequence, st.arrival_secs, st.departure_secs "
                    + "FROM stop_times st "
                    + "INNER JOIN trips t ON st.feed_id = t.feed_id AND st.trip_pk = t.trip_pk "
                    + "INNER JOIN routes r ON t.feed_id = r.feed_id AND t.route_pk = r.route_pk "
                    + "INNER JOIN gtfs_feeds f ON st.feed_id = f.feed_id "
                    + "WHERE f.import_status = 'COMPLETED' AND f.is_active = 1 "
                    + "ORDER BY st.trip_pk ASC, st.stop_sequence ASC";

    private static final String SQL_LOAD_OFFICIAL_TRANSFERS =
            "SELECT tr.feed_id, tr.from_stop_pk, tr.to_stop_pk, tr.from_route_pk, tr.to_route_pk, "
                    + "tr.from_trip_pk, tr.to_trip_pk, tr.transfer_type, tr.min_transfer_time_secs "
                    + "FROM transfers tr "
                    + "INNER JOIN gtfs_feeds f ON tr.feed_id = f.feed_id "
                    + "WHERE f.import_status = 'COMPLETED' AND f.is_active = 1 "
                    + "ORDER BY tr.transfer_pk ASC";

    private static final String SQL_LOAD_INTERCHANGES =
            "SELECT ic.from_stop_pk, ic.to_stop_pk, ic.verification_level, "
                    + "ic.transfer_time_secs, ic.distance_meters, s1.feed_id "
                    + "FROM interchange_connections ic "
                    + "INNER JOIN stops s1 ON ic.from_stop_pk = s1.stop_pk "
                    + "INNER JOIN gtfs_feeds f1 ON s1.feed_id = f1.feed_id "
                    + "INNER JOIN stops s2 ON ic.to_stop_pk = s2.stop_pk "
                    + "INNER JOIN gtfs_feeds f2 ON s2.feed_id = f2.feed_id "
                    + "WHERE f1.import_status = 'COMPLETED' AND f1.is_active = 1 "
                    + "  AND f2.import_status = 'COMPLETED' AND f2.is_active = 1 "
                    + "ORDER BY ic.connection_pk ASC";

    private final DBConnection dbConnection;

    public GraphRepository(DBConnection dbConnection) {
        this.dbConnection = Objects.requireNonNull(dbConnection, "DBConnection must not be null");
    }

    public List<ActiveFeed> loadActiveCompletedFeeds() {
        List<ActiveFeed> feeds = new ArrayList<>();
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_ACTIVE_FEEDS);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                feeds.add(new ActiveFeed(
                        rs.getLong("feed_id"),
                        rs.getString("feed_code"),
                        rs.getString("feed_name"),
                        rs.getString("feed_version")
                ));
            }
        } catch (SQLException ex) {
            throw new GraphBuildException("Failed to load active completed GTFS feeds.", ex);
        }
        return feeds;
    }

    public List<GraphNode> loadNodes() {
        List<GraphNode> nodes = new ArrayList<>();
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_LOAD_STOPS)) {
            ps.setFetchSize(1000);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String feedCode = rs.getString("feed_code");
                    TransportMode inferredMode = inferModeFromFeedCode(feedCode);
                    nodes.add(new GraphNode(
                            rs.getLong("stop_pk"),
                            rs.getLong("feed_id"),
                            rs.getString("gtfs_stop_id"),
                            rs.getString("stop_name"),
                            rs.getDouble("stop_lat"),
                            rs.getDouble("stop_lon"),
                            inferredMode,
                            rs.getInt("location_type"),
                            rs.getString("parent_station_gtfs_id")
                    ));
                }
            }
        } catch (SQLException ex) {
            throw new GraphBuildException("Failed to load stops for transport graph.", ex);
        }
        LOGGER.info("Loaded {} stop nodes from active completed feeds.", nodes.size());
        return nodes;
    }

    /**
     * Streams ordered {@code stop_times} rows joined with {@code trips} and {@code routes}
     * directly from MySQL without loading all ~1.49M rows into memory at once.
     */
    public void streamOrderedStopTimes(Consumer<StopTimeRow> consumer) {
        Objects.requireNonNull(consumer, "consumer must not be null");
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     SQL_STREAM_STOP_TIMES, ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)) {
            // MySQL Connector/J streaming mode: reads one row at a time from socket buffer
            ps.setFetchSize(Integer.MIN_VALUE);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    consumer.accept(new StopTimeRow(
                            rs.getLong("feed_id"),
                            rs.getLong("trip_pk"),
                            rs.getLong("route_pk"),
                            TransportMode.valueOf(rs.getString("transport_mode")),
                            rs.getLong("stop_pk"),
                            rs.getInt("stop_sequence"),
                            rs.getLong("arrival_secs"),
                            rs.getLong("departure_secs")
                    ));
                }
            }
        } catch (SQLException ex) {
            throw new GraphBuildException("Failed while streaming ordered stop_times from MySQL.", ex);
        }
    }

    public List<OfficialTransferRow> loadOfficialTransfers() {
        List<OfficialTransferRow> rows = new ArrayList<>();
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_LOAD_OFFICIAL_TRANSFERS);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                rows.add(new OfficialTransferRow(
                        rs.getLong("feed_id"),
                        rs.getLong("from_stop_pk"),
                        rs.getLong("to_stop_pk"),
                        getNullableLong(rs, "from_route_pk"),
                        getNullableLong(rs, "to_route_pk"),
                        getNullableLong(rs, "from_trip_pk"),
                        getNullableLong(rs, "to_trip_pk"),
                        rs.getInt("transfer_type"),
                        getNullableInt(rs, "min_transfer_time_secs")
                ));
            }
        } catch (SQLException ex) {
            throw new GraphBuildException("Failed to load official GTFS transfers.", ex);
        }
        return rows;
    }

    public List<InterchangeRow> loadInterchangeConnections() {
        List<InterchangeRow> rows = new ArrayList<>();
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(SQL_LOAD_INTERCHANGES);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                rows.add(new InterchangeRow(
                        rs.getLong("feed_id"),
                        rs.getLong("from_stop_pk"),
                        rs.getLong("to_stop_pk"),
                        rs.getString("verification_level"),
                        rs.getInt("transfer_time_secs"),
                        rs.getDouble("distance_meters")
                ));
            }
        } catch (SQLException ex) {
            throw new GraphBuildException("Failed to load interchange_connections.", ex);
        }
        return rows;
    }

    private static TransportMode inferModeFromFeedCode(String feedCode) {
        if (feedCode == null) {
            return null;
        }
        return switch (feedCode.toUpperCase()) {
            case "MTC" -> TransportMode.MTC_BUS;
            case "CMRL" -> TransportMode.CHENNAI_METRO;
            case "SR" -> TransportMode.SUBURBAN_RAIL;
            case "MRTS" -> TransportMode.MRTS;
            default -> null;
        };
    }

    private static Long getNullableLong(ResultSet rs, String col) throws SQLException {
        long val = rs.getLong(col);
        return rs.wasNull() ? null : val;
    }

    private static Integer getNullableInt(ResultSet rs, String col) throws SQLException {
        int val = rs.getInt(col);
        return rs.wasNull() ? null : val;
    }

    public record ActiveFeed(long feedId, String feedCode, String feedName, String feedVersion) {
    }

    public record StopTimeRow(long feedId, long tripPk, long routePk, TransportMode transportMode,
                              long stopPk, int stopSequence, long arrivalSecs, long departureSecs) {
    }

    public record OfficialTransferRow(long feedId, long fromStopPk, long toStopPk,
                                      Long fromRoutePk, Long toRoutePk,
                                      Long fromTripPk, Long toTripPk,
                                      int transferType, Integer minTransferTimeSecs) {
    }

    public record InterchangeRow(long feedId, long fromStopPk, long toStopPk,
                                 String verificationLevel, int transferTimeSecs, double distanceMeters) {
    }
}
