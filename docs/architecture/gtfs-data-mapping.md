# RouteMind — GTFS-to-MySQL Data Mapping Specification

This document maps each GTFS CSV file and column to its target table in `routemind_db` (`database/schema/schema.sql`), including transformation rules, feed-scoped key resolution, and optional-file handling.

---

## 1. Dependency-Ordered Ingestion Sequence

1. `feed_info.txt` (optional) → `gtfs_feeds`
2. `agency.txt` (required) → `agencies`
3. `stops.txt` (required) → `stops`
4. `routes.txt` (required) → `routes`
5. `calendar.txt` (optional) → `service_calendars`
6. `calendar_dates.txt` (optional) → `calendar_dates`
7. `trips.txt` (required) → `trips`
8. `stop_times.txt` (required, streaming batch = 2,000) → `stop_times`
9. `frequencies.txt` (optional, streaming batch, extended times `>= 24:00:00`) → `frequencies`
10. `shapes.txt` (optional, streaming batch = 2,000) → `shapes`
11. `transfers.txt` (optional) → `transfers`
12. `fare_attributes.txt` & `fare_rules.txt` (optional, GTFS Fares v1) → `fare_attributes`, `fare_rules`
13. `fare_products.txt`, `fare_leg_rules.txt`, `fare_transfer_rules.txt` (optional GTFS Fares v2) → inspected and logged as unsupported in v1 schema (no silent drop).

---

## 2. File-by-File Column Mapping

| GTFS File | Target Table | Feed-Scoped Lookup / Mapping Rules | Validation Rules |
|---|---|---|---|
| `agency.txt` | `agencies` | `feed_id` + `agency_id` → `agency_pk` (defaults to `DEFAULT_AGENCY` if omitted) | Non-empty `agency_name`; agency allow-list filter applied (`cmrl` for Metro). |
| `stops.txt` | `stops` | `feed_id` + `stop_id` → `stop_pk`; `location_type` defaults to `0`; `parent_station` preserved | `stop_lat ∈ [-90, 90]`, `stop_lon ∈ [-180, 180]`, non-empty `stop_name` for `location_type <= 2`. |
| `routes.txt` | `routes` | `agency_id` → `agency_pk` (same feed); `route_type` mapped to `transport_mode` (`1→CHENNAI_METRO`, `2→SUBURBAN_RAIL/MRTS`, `3→MTC_BUS`); `route_color` normalized to 6-char uppercase hex | Valid GTFS `route_type` (`0..7, 11, 12`), valid feed-scoped `agency_pk`, at least one of short/long name. |
| `calendar.txt` | `service_calendars` | `feed_id` + `service_id` → `calendar_pk`; `YYYYMMDD` → MySQL `DATE` | Weekday flags must be `0` or `1`; `end_date >= start_date`. |
| `calendar_dates.txt` | `calendar_dates` | `feed_id` + `service_id` + `date` | `exception_type ∈ {1, 2}`; valid `YYYYMMDD` date. |
| `trips.txt` | `trips` | `route_id` → `route_pk`; `service_id` → nullable `calendar_pk` (same feed) | Unique `trip_id` per feed; valid `route_pk` and `service_id`. |
| `stop_times.txt` | `stop_times` | `trip_id` → `trip_pk`; `stop_id` → `stop_pk`; `arrival_time`/`departure_time` → `BIGINT` seconds via `GtfsTimeUtils.toSeconds()` + raw `VARCHAR(10)` | Valid `trip_pk` & `stop_pk`; `stop_sequence >= 0`; supports extended times `>= 24:00:00` (e.g., `25:15:00` → `90900`); `departure_secs >= arrival_secs`. |
| `frequencies.txt` | `frequencies` | `trip_id` → `trip_pk`; `start_time`/`end_time` → `BIGINT` seconds via `GtfsTimeUtils.toSeconds()`; `headway_secs`, `exact_times` (default `0`) | Valid feed-scoped `trip_pk`; `end_secs >= start_secs`; `headway_secs > 0`; `exact_times ∈ {0, 1}`; preserves extended times `>= 24:00:00`. |
| `shapes.txt` | `shapes` | `feed_id` + `shape_id` + `shape_pt_sequence` | `shape_pt_lat ∈ [-90, 90]`, `shape_pt_lon ∈ [-180, 180]`, `shape_pt_sequence >= 0`; filtered to `usedShapeIds` when agency filter is active. |
| `transfers.txt` | `transfers` | `from_stop_id`/`to_stop_id` → `from_stop_pk`/`to_stop_pk`; optional `from_route_id`/`to_route_id` → `from_route_pk`/`to_route_pk`; optional `from_trip_id`/`to_trip_id` → `from_trip_pk`/`to_trip_pk` | Valid feed-scoped stop references; `min_transfer_time >= 0` when present. |
| `fare_attributes.txt` | `fare_attributes` | `feed_id` + `fare_id` → `fare_attr_pk`; optional `agency_id` → `agency_pk` | Valid `DECIMAL` price, 3-char currency, numeric `payment_method`. |
| `fare_rules.txt` | `fare_rules` | `fare_id` → `fare_attr_pk`; optional `route_id` → `route_pk`; `origin_id`/`destination_id`/`contains_id` → zone columns | Must reference an imported `fare_attr_pk` in the same feed. |

---

## 3. Known Dataset Observations

- **MTC Bus (`mtc-bus.zip`):** No `calendar_dates.txt`, `transfers.txt`, `fare_attributes.txt`, or `fare_rules.txt`. Contains `2,221` extended post-midnight `stop_times` rows (`>= 24:00:00`).
- **Chennai Metro (`metro-india-metro.zip`):** Contains both `cmrl` and `sr` (MRTS) agencies. Filtering to `cmrl` excludes all `sr` routes, trips, stops, shapes, cross-agency transfers, and `sr_INR5`/`sr_INR10` fare rules so MRTS is sourced solely from `suburban-rail-mrts.zip`. Contains `4` Sunday `frequencies.txt` rows and `6` extended post-midnight `stop_times` rows.
- **Suburban Rail & MRTS (`suburban-rail-mrts.zip`):** No `calendar_dates.txt`, `transfers.txt`, or fare files. Contains `67` extended post-midnight `stop_times` rows.
- **GTFS Fares v2:** None of the four supplied Chennai archives contain `fare_products.txt`, `fare_leg_rules.txt`, or `fare_transfer_rules.txt`, though `GTFSFileValidator` and `FareProcessor` explicitly detect and report them if future feeds include them.
