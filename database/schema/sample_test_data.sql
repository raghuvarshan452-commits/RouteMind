-- ============================================================================
-- RouteMind - TEST-ONLY SAMPLE DATA (DO NOT USE AS PRODUCTION TRANSIT DATA)
-- ============================================================================
-- WARNING:
--   This script inserts a minimal, isolated synthetic dataset under
--   feed_code = 'TEST_ONLY_FEED' solely for verifying MySQL 8 foreign keys,
--   unique constraints, extended GTFS times (> 24:00:00), and DAO queries
--   without importing the full 1.49M-row MTC dataset.
--
--   To remove all test-only records before production GTFS import:
--     DELETE FROM gtfs_feeds WHERE feed_code = 'TEST_ONLY_FEED';
--     DELETE FROM users WHERE username = 'test_commuter';
-- ============================================================================

USE routemind_db;

-- Clean any prior test-only records safely
DELETE FROM gtfs_feeds WHERE feed_code = 'TEST_ONLY_FEED';
DELETE FROM users WHERE username = 'test_commuter';

-- 1. Test-only feed
INSERT INTO gtfs_feeds (feed_code, feed_name, publisher_name, feed_version, start_date, end_date, source_filename, is_active)
VALUES ('TEST_ONLY_FEED', 'Test-Only Verification Feed', 'RouteMind QA', 'test-v1', '2026-01-01', '2026-12-31', 'synthetic-test-only.zip', 0);

SET @test_feed_id = LAST_INSERT_ID();

-- 2. Test-only agency
INSERT INTO agencies (feed_id, gtfs_agency_id, agency_name, agency_url, agency_timezone, agency_lang)
VALUES (@test_feed_id, 'TEST_AG', 'Test Transit Agency', 'https://example.invalid', 'Asia/Kolkata', 'en');

SET @test_agency_pk = LAST_INSERT_ID();

-- 3. Test-only stops (2 boardable stops)
INSERT INTO stops (feed_id, gtfs_stop_id, stop_code, stop_name, stop_lat, stop_lon, zone_id, location_type)
VALUES
    (@test_feed_id, 'TEST_STOP_A', 'TSA', 'Test Station Alpha', 13.0827000, 80.2707000, 'ZONE_A', 0),
    (@test_feed_id, 'TEST_STOP_B', 'TSB', 'Test Station Beta',  13.0604000, 80.2496000, 'ZONE_B', 0);

SELECT stop_pk INTO @stop_a_pk FROM stops WHERE feed_id = @test_feed_id AND gtfs_stop_id = 'TEST_STOP_A';
SELECT stop_pk INTO @stop_b_pk FROM stops WHERE feed_id = @test_feed_id AND gtfs_stop_id = 'TEST_STOP_B';

-- 4. Test-only route
INSERT INTO routes (feed_id, agency_pk, gtfs_route_id, route_short_name, route_long_name, route_type, transport_mode, route_color, route_text_color)
VALUES (@test_feed_id, @test_agency_pk, 'TEST_R1', 'T1', 'Test Corridor Alpha - Beta', 1, 'CHENNAI_METRO', '1565C0', 'FFFFFF');

SET @test_route_pk = LAST_INSERT_ID();

-- 5. Test-only service calendar & calendar date exception
INSERT INTO service_calendars (feed_id, gtfs_service_id, monday, tuesday, wednesday, thursday, friday, saturday, sunday, start_date, end_date)
VALUES (@test_feed_id, 'TEST_DAILY', 1, 1, 1, 1, 1, 1, 1, '2026-01-01', '2026-12-31');

SET @test_cal_pk = LAST_INSERT_ID();

INSERT INTO calendar_dates (feed_id, gtfs_service_id, service_date, exception_type)
VALUES (@test_feed_id, 'TEST_DAILY', '2026-08-15', 2);

-- 6. Test-only trip & stop_times (demonstrating extended GTFS time 25:15:00 = 90900 secs)
INSERT INTO trips (feed_id, route_pk, calendar_pk, gtfs_trip_id, gtfs_service_id, direction_id, trip_headsign)
VALUES (@test_feed_id, @test_route_pk, @test_cal_pk, 'TEST_TRIP_NIGHT_1', 'TEST_DAILY', 0, 'Test Station Beta');

SET @test_trip_pk = LAST_INSERT_ID();

INSERT INTO stop_times (feed_id, trip_pk, stop_pk, stop_sequence, arrival_secs, departure_secs, arrival_time_raw, departure_time_raw, timepoint)
VALUES
    (@test_feed_id, @test_trip_pk, @stop_a_pk, 1, 89700, 89700, '24:55:00', '24:55:00', 1),
    (@test_feed_id, @test_trip_pk, @stop_b_pk, 2, 90900, 90900, '25:15:00', '25:15:00', 1);

-- 7. Test-only official transfer & interchange connection
INSERT INTO transfers (feed_id, from_stop_pk, to_stop_pk, transfer_type, min_transfer_time_secs)
VALUES (@test_feed_id, @stop_a_pk, @stop_b_pk, 2, 180);

SET @test_transfer_pk = LAST_INSERT_ID();

INSERT INTO interchange_connections (from_stop_pk, to_stop_pk, verification_level, transfer_time_secs, distance_meters, source_transfer_pk, notes)
VALUES (@stop_a_pk, @stop_b_pk, 'OFFICIAL_GTFS', 180, 120.00, @test_transfer_pk, 'Test-only official transfer verification');

-- 8. Test-only verified fare
INSERT INTO fare_attributes (feed_id, agency_pk, gtfs_fare_id, price, currency_type, payment_method, transfers_allowed)
VALUES (@test_feed_id, @test_agency_pk, 'TEST_FARE_20', 20.00, 'INR', 1, 0);

SET @test_fare_pk = LAST_INSERT_ID();

INSERT INTO fare_rules (feed_id, fare_attr_pk, route_pk, origin_zone_id, destination_zone_id)
VALUES (@test_feed_id, @test_fare_pk, @test_route_pk, 'ZONE_A', 'ZONE_B');

-- 9. Test-only user (BCrypt hash of 'TestPassword123!' — never plaintext)
INSERT INTO users (username, email, password_hash, full_name)
VALUES ('test_commuter', 'test_commuter@example.invalid', '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'Test Commuter');

SET @test_user_id = LAST_INSERT_ID();

-- 10. Test-only favourite route & journey history
INSERT INTO favourite_routes (user_id, origin_stop_pk, destination_stop_pk, label, preferred_modes)
VALUES (@test_user_id, @stop_a_pk, @stop_b_pk, 'Test Commute', 'CHENNAI_METRO');

INSERT INTO journey_history (user_id, origin_stop_pk, destination_stop_pk, optimization_criterion, selected_modes, service_date, departure_secs, result_found)
VALUES (@test_user_id, @stop_a_pk, @stop_b_pk, 'FASTEST', 'CHENNAI_METRO', '2026-06-01', 89400, 1);
