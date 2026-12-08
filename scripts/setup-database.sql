-- ============================================================================
-- RouteMind MySQL 8 Setup & Post-Import Verification Script
-- ============================================================================
-- Usage (from the project root directory):
--   mysql -u <username> -p < database/schema/schema.sql
--   mysql -u <username> -p < database/schema/indexes.sql
--   (Then run the GTFS importer for mtc-bus.zip, metro-india-metro.zip,
--    and suburban-rail-mrts.zip)
--   mysql -u <username> -p < scripts/setup-database.sql
-- ============================================================================

CREATE DATABASE IF NOT EXISTS routemind_db
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE routemind_db;

-- 1. Verify all 17 core tables exist
SELECT table_name, engine, table_collation
FROM information_schema.tables
WHERE table_schema = 'routemind_db'
ORDER BY table_name;

-- 2. Verify imported GTFS feed statuses (production graph only loads COMPLETED + is_active=1)
SELECT feed_id, feed_code, feed_name, feed_version, import_status, is_active, imported_at
FROM gtfs_feeds
ORDER BY feed_id;

-- 3. Verify total record counts across all 17 GTFS and application tables
SELECT 'gtfs_feeds'              AS table_name, COUNT(*) AS row_count FROM gtfs_feeds
UNION ALL SELECT 'agencies',                COUNT(*) FROM agencies
UNION ALL SELECT 'stops',                   COUNT(*) FROM stops
UNION ALL SELECT 'routes',                  COUNT(*) FROM routes
UNION ALL SELECT 'service_calendars',       COUNT(*) FROM service_calendars
UNION ALL SELECT 'calendar_dates',          COUNT(*) FROM calendar_dates
UNION ALL SELECT 'trips',                   COUNT(*) FROM trips
UNION ALL SELECT 'stop_times',              COUNT(*) FROM stop_times
UNION ALL SELECT 'shapes',                  COUNT(*) FROM shapes
UNION ALL SELECT 'frequencies',             COUNT(*) FROM frequencies
UNION ALL SELECT 'transfers',               COUNT(*) FROM transfers
UNION ALL SELECT 'interchange_connections', COUNT(*) FROM interchange_connections
UNION ALL SELECT 'fare_attributes',         COUNT(*) FROM fare_attributes
UNION ALL SELECT 'fare_rules',              COUNT(*) FROM fare_rules
UNION ALL SELECT 'users',                   COUNT(*) FROM users
UNION ALL SELECT 'favourite_routes',        COUNT(*) FROM favourite_routes
UNION ALL SELECT 'journey_history',         COUNT(*) FROM journey_history;

-- 4. Per-feed breakdown for active COMPLETED feeds
SELECT f.feed_id,
       f.feed_code,
       f.feed_name,
       f.import_status,
       (SELECT COUNT(*) FROM agencies a          WHERE a.feed_id = f.feed_id) AS agencies,
       (SELECT COUNT(*) FROM stops s             WHERE s.feed_id = f.feed_id) AS stops,
       (SELECT COUNT(*) FROM routes r            WHERE r.feed_id = f.feed_id) AS routes,
       (SELECT COUNT(*) FROM trips t             WHERE t.feed_id = f.feed_id) AS trips,
       (SELECT COUNT(*) FROM stop_times st       WHERE st.feed_id = f.feed_id) AS stop_times,
       (SELECT COUNT(*) FROM frequencies fq      WHERE fq.feed_id = f.feed_id) AS frequencies,
       (SELECT COUNT(*) FROM service_calendars c WHERE c.feed_id = f.feed_id) AS calendars,
       (SELECT COUNT(*) FROM calendar_dates cd   WHERE cd.feed_id = f.feed_id) AS calendar_dates,
       (SELECT COUNT(*) FROM transfers tr        WHERE tr.feed_id = f.feed_id) AS transfers,
       (SELECT COUNT(*) FROM shapes sh           WHERE sh.feed_id = f.feed_id) AS shapes
FROM gtfs_feeds f
ORDER BY f.feed_id;

-- 5. Foreign-key and integrity sanity checks (every count below MUST be 0)
SELECT 'orphan_trips_without_route' AS check_name, COUNT(*) AS violations
FROM trips t LEFT JOIN routes r ON r.feed_id = t.feed_id AND r.route_pk = t.route_pk
WHERE r.route_pk IS NULL
UNION ALL
SELECT 'orphan_stop_times_without_trip', COUNT(*)
FROM stop_times st LEFT JOIN trips t ON t.feed_id = st.feed_id AND t.trip_pk = st.trip_pk
WHERE t.trip_pk IS NULL
UNION ALL
SELECT 'orphan_stop_times_without_stop', COUNT(*)
FROM stop_times st LEFT JOIN stops s ON s.feed_id = st.feed_id AND s.stop_pk = st.stop_pk
WHERE s.stop_pk IS NULL
UNION ALL
SELECT 'orphan_frequencies_without_trip', COUNT(*)
FROM frequencies fq LEFT JOIN trips t ON t.feed_id = fq.feed_id AND t.trip_pk = fq.trip_pk
WHERE t.trip_pk IS NULL
UNION ALL
SELECT 'negative_stop_time_durations', COUNT(*)
FROM stop_times
WHERE departure_secs < arrival_secs
UNION ALL
SELECT 'non_positive_frequency_headways', COUNT(*)
FROM frequencies
WHERE headway_secs <= 0 OR end_secs < start_secs;
