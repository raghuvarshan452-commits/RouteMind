-- ============================================================================
-- RouteMind - Secondary Index Definitions (MySQL 8)
-- Database: routemind_db
--
-- Indexing Strategy:
--   - Primary keys and feed-scoped UNIQUE constraints are created in schema.sql.
--   - Secondary query indexes are isolated here so bulk GTFS ingestion
--     (~1.49M MTC stop_times, ~563K shapes) can load quickly and build indexes
--     afterward without excessive B-tree write amplification.
-- ============================================================================

USE routemind_db;

-- Stops: name search, coordinate bounding-box queries, and boardable filtering
CREATE INDEX idx_stops_name
    ON stops (stop_name);

CREATE INDEX idx_stops_feed_location_type
    ON stops (feed_id, location_type);

CREATE INDEX idx_stops_lat_lon
    ON stops (stop_lat, stop_lon);

CREATE INDEX idx_stops_zone
    ON stops (feed_id, zone_id);

-- Routes: mode filtering and short-name search
CREATE INDEX idx_routes_mode
    ON routes (transport_mode);

CREATE INDEX idx_routes_short_name
    ON routes (route_short_name);

-- Trips: route/service lookups and shape retrieval
CREATE INDEX idx_trips_route_service
    ON trips (route_pk, gtfs_service_id);

CREATE INDEX idx_trips_feed_shape
    ON trips (feed_id, shape_id);

-- Stop Times (~1.49M rows): minimal, high-value indexes only
-- Note: (trip_pk, stop_sequence) is indexed via uq_stop_times_trip_seq, and
--       (feed_id, stop_pk) / (feed_id, trip_pk) are indexed via composite FKs.
-- Covering departure index for schedule-aware Dijkstra earliest-departure lookup:
CREATE INDEX idx_stop_times_stop_dep
    ON stop_times (stop_pk, departure_secs, trip_pk);

-- Service Calendars & Exceptions: date-range active service resolution
CREATE INDEX idx_calendars_feed_dates
    ON service_calendars (feed_id, start_date, end_date);

CREATE INDEX idx_calendar_dates_feed_date
    ON calendar_dates (feed_id, service_date);

-- Transfers & Interchange Connections: fast outgoing transfer lookups
CREATE INDEX idx_transfers_feed_stops
    ON transfers (feed_id, from_stop_pk, to_stop_pk);

CREATE INDEX idx_interchange_from_level
    ON interchange_connections (from_stop_pk, verification_level);

-- Fare Rules: fast origin/destination zone lookup per feed
CREATE INDEX idx_fare_rules_feed_zones
    ON fare_rules (feed_id, origin_zone_id, destination_zone_id);

-- User History & Favourites: chronological retrieval per user
CREATE INDEX idx_journey_history_user_time
    ON journey_history (user_id, searched_at DESC);

CREATE INDEX idx_favourite_routes_user
    ON favourite_routes (user_id, created_at DESC);
