# RouteMind — MySQL 8 Database Design & JDBC Architecture

- **Database Name:** `routemind_db`
- **Engine & Encoding:** `InnoDB`, `utf8mb4` / `utf8mb4_unicode_ci`
- **SQL Scripts:**
  - `database/schema/schema.sql` — Database & table DDL in strict foreign-key dependency order
  - `database/schema/indexes.sql` — Secondary performance indexes (separated for fast bulk GTFS imports)
  - `database/schema/sample_test_data.sql` — Isolated test-only verification records (`TEST_ONLY_FEED`)

---

## 1. Core Design Principles

1. **Feed-Scoped Composite Identity & Cross-Feed Consistency:** GTFS identifiers (`stop_id`, `route_id`, `trip_id`, `agency_id`, `service_id`, `fare_id`) are **never** assumed globally unique across feeds. Every GTFS table carries a `feed_id` foreign key, a `UNIQUE (feed_id, gtfs_*_id)` constraint, and parent tables expose `UNIQUE (feed_id, *_pk)` so child tables (`routes`, `trips`, `stop_times`, `frequencies`, `transfers`, `fare_attributes`, `fare_rules`) enforce **composite `(feed_id, parent_pk)` foreign keys**. This makes it impossible at the database level for a record in one feed to accidentally reference an agency, route, trip, stop, or calendar belonging to a different GTFS feed.
2. **Compact Surrogate Keys for Scale:** Surrogate `BIGINT` primary keys (`stop_pk`, `route_pk`, `trip_pk`, etc.) keep the ~1.49M-row `stop_times` table and its indexes compact in MySQL InnoDB.
3. **Extended GTFS Time Representation (`>= 24:00:00`):** GTFS allows post-midnight service-day timestamps such as `25:15:00` (observed across 2,221 MTC Bus rows, 67 Suburban Rail rows, and 6 Metro rows). Instead of MySQL `TIME`, `stop_times` stores:
   - `arrival_secs BIGINT NOT NULL` and `departure_secs BIGINT NOT NULL` (seconds from service-day start; e.g., `25:15:00` = `90900`)
   - `arrival_time_raw VARCHAR(10) NOT NULL` and `departure_time_raw VARCHAR(10) NOT NULL` (exact original GTFS string)
   - Converted safely via `com.routemind.utils.GtfsTimeUtils`.
4. **Extended Official GTFS Transfers & Explicit Transfer Classification:** `transfers` stores verbatim official GTFS `transfers.txt` entries including optional feed-scoped route/trip references (`from_route_pk`, `to_route_pk`, `from_trip_pk`, `to_trip_pk`), while `interchange_connections` classifies multimodal links into `OFFICIAL_GTFS`, `ESTIMATED_WALKING`, and `UNVERIFIED_POTENTIAL`.
5. **Verified GTFS Fares v1 Only:** `fare_attributes` and `fare_rules` hold only verified GTFS Fares v1 data. No fares are fabricated for MTC Bus or Suburban Rail. (See Section 3.1 for GTFS Fares v2 limitations.)
6. **Secure User Credentials:** `users.password_hash` stores BCrypt hashes exclusively—never plaintext passwords.

---

## 2. Table & Column Reference

### A. Dataset Management

| Table | Primary Key | Unique / Foreign Keys | Key Columns |
|---|---|---|---|
| `gtfs_feeds` | `feed_id` (`BIGINT`) | `UQ(feed_code)` | `feed_code` (`MTC`, `CMRL`, `SR`), `feed_name`, `publisher_name`, `publisher_url`, `feed_version`, `start_date`, `end_date`, `source_filename`, `is_active`, `imported_at` |
| `agencies` | `agency_pk` (`BIGINT`) | `UQ(feed_id, gtfs_agency_id)`, `FK(feed_id -> gtfs_feeds)` | `gtfs_agency_id`, `agency_name`, `agency_url`, `agency_timezone`, `agency_lang` |

### B. Transport Network

| Table | Primary Key | Unique / Foreign Keys | Key Columns |
|---|---|---|---|
| `stops` | `stop_pk` (`BIGINT`) | `UQ(feed_id, gtfs_stop_id)`, `FK(feed_id -> gtfs_feeds)` | `gtfs_stop_id`, `stop_code`, `stop_name`, `stop_desc`, `stop_lat DECIMAL(10,7)`, `stop_lon DECIMAL(10,7)`, `zone_id`, `location_type` (`0`=stop, `1`=station, `2`=entrance), `parent_station_gtfs_id` |
| `routes` | `route_pk` (`BIGINT`) | `UQ(feed_id, gtfs_route_id)`, `FK(feed_id)`, `FK(agency_pk -> agencies)` | `gtfs_route_id`, `route_short_name`, `route_long_name`, `route_type`, `transport_mode ENUM('MTC_BUS','CHENNAI_METRO','SUBURBAN_RAIL','MRTS')`, `route_color`, `route_text_color` |
| `trips` | `trip_pk` (`BIGINT`) | `UQ(feed_id, gtfs_trip_id)`, `FK(feed_id)`, `FK(route_pk -> routes)`, `FK(calendar_pk -> service_calendars)` | `gtfs_trip_id`, `gtfs_service_id`, `direction_id`, `shape_id`, `trip_headsign`, `trip_short_name`, `wheelchair_accessible` |
| `stop_times` | `stop_time_pk` (`BIGINT`) | `UQ(trip_pk, stop_sequence)`, `FK(feed_id)`, `FK(trip_pk -> trips)`, `FK(stop_pk -> stops)` | `stop_sequence`, `arrival_secs BIGINT`, `departure_secs BIGINT`, `arrival_time_raw`, `departure_time_raw`, `timepoint` |
| `shapes` | `shape_pk` (`BIGINT`) | `UQ(feed_id, gtfs_shape_id, shape_pt_sequence)`, `FK(feed_id)` | `gtfs_shape_id`, `shape_pt_sequence`, `shape_pt_lat`, `shape_pt_lon` |
| `frequencies` | `frequency_pk` (`BIGINT`) | `UQ(trip_pk, start_secs)`, `FK(feed_id)`, `FK(trip_pk -> trips)` | `start_secs BIGINT`, `end_secs BIGINT`, `headway_secs INT`, `exact_times` |

### C. Service Calendars

| Table | Primary Key | Unique / Foreign Keys | Key Columns |
|---|---|---|---|
| `service_calendars` | `calendar_pk` (`BIGINT`) | `UQ(feed_id, gtfs_service_id)`, `FK(feed_id)` | `monday`..`sunday` (`TINYINT(1)`), `start_date DATE`, `end_date DATE` |
| `calendar_dates` | `calendar_date_pk` (`BIGINT`) | `UQ(feed_id, gtfs_service_id, service_date)`, `FK(feed_id)` | `gtfs_service_id`, `service_date DATE`, `exception_type` (`1`=Added, `2`=Removed) |

### D. Transfer Management

| Table | Primary Key | Unique / Foreign Keys | Key Columns |
|---|---|---|---|
| `transfers` | `transfer_pk` (`BIGINT`) | `UQ(feed_id, from_stop_pk, to_stop_pk, from_route_pk, to_route_pk, from_trip_pk, to_trip_pk)`, feed-scoped composite FKs `(feed_id, from/to_stop_pk)`, `(feed_id, from/to_route_pk)`, `(feed_id, from/to_trip_pk)` | `from_route_pk`, `to_route_pk`, `from_trip_pk`, `to_trip_pk` (optional GTFS route/trip references), `transfer_type`, `min_transfer_time_secs` |
| `interchange_connections` | `connection_pk` (`BIGINT`) | `UQ(from_stop_pk, to_stop_pk, verification_level)`, `FK(from_stop_pk)`, `FK(to_stop_pk)`, `FK(source_transfer_pk -> transfers)` | `verification_level ENUM('OFFICIAL_GTFS','ESTIMATED_WALKING','UNVERIFIED_POTENTIAL')`, `transfer_time_secs`, `distance_meters`, `notes` |

### E. Fare Management (GTFS Fares v1)

| Table | Primary Key | Unique / Foreign Keys | Key Columns |
|---|---|---|---|
| `fare_attributes` | `fare_attr_pk` (`BIGINT`) | `UQ(feed_id, gtfs_fare_id)`, `UQ(feed_id, fare_attr_pk)`, `FK(feed_id)`, `FK(feed_id, agency_pk)` | `gtfs_fare_id`, `price DECIMAL(10,2)`, `currency_type CHAR(3)`, `payment_method`, `transfers_allowed` |
| `fare_rules` | `fare_rule_pk` (`BIGINT`) | `FK(feed_id)`, `FK(feed_id, fare_attr_pk)`, `FK(feed_id, route_pk)` | `origin_zone_id`, `destination_zone_id`, `contains_zone_id` |

#### GTFS Fare Specification v2 — Support Limitations & Extension Path
The current Stage 2 schema implements **GTFS Fares v1** (`fare_attributes.txt` + `fare_rules.txt`), which matches the verified Chennai Metro fare files present in `metro-india-metro.zip`. **GTFS Fares v2 is not currently supported**, with the following known limitations:
- **`fare_products.txt` (Not Supported):** Cannot model distinct fare media or rider categories (e.g., QR ticket vs. Singara Chennai NCMC Smart Card discounts, student/senior concessions, day passes).
- **`fare_leg_rules.txt` (Not Supported):** Cannot express network-group/time-of-day (`timeframes.txt`) or area-based (`areas.txt` / `stop_areas.txt`) multi-leg pricing rules.
- **`fare_transfer_rules.txt` (Not Supported):** Cannot express cross-leg transfer discounts, fare capping, or free multimodal transfer windows between agencies.
- **Forward Compatibility:** Because v1 tables are cleanly isolated and feed-scoped, future v2 adoption can add feed-scoped `fare_products`, `fare_leg_rules`, and `fare_transfer_rules` tables alongside `fare_attributes`/`fare_rules` without breaking existing DAOs or v1 feeds.

### F. User Management

| Table | Primary Key | Unique / Foreign Keys | Key Columns |
|---|---|---|---|
| `users` | `user_id` (`BIGINT`) | `UQ(username)`, `UQ(email)` | `username`, `email`, `password_hash`, `full_name`, `created_at`, `updated_at` |
| `favourite_routes` | `favourite_id` (`BIGINT`) | `UQ(user_id, origin_stop_pk, destination_stop_pk, label)`, `FK(user_id)`, `FK(origin_stop_pk)`, `FK(destination_stop_pk)` | `label`, `preferred_modes`, `created_at` |
| `journey_history` | `history_id` (`BIGINT`) | `FK(user_id)`, `FK(origin_stop_pk)`, `FK(destination_stop_pk)` | `optimization_criterion`, `selected_modes`, `service_date`, `departure_secs BIGINT`, `result_found`, `searched_at` |

---

## 3. Indexing Strategy (Optimized for 1.49M `stop_times` Rows)

- **Separated DDL:** Secondary indexes live in `database/schema/indexes.sql` so bulk GTFS imports can load `stop_times` (~1.49M rows) and `shapes` (~563K rows) rapidly without excessive B-tree write amplification, then apply `indexes.sql`.
- **Minimal High-Value `stop_times` Indexes:**
  1. `uq_stop_times_trip_seq (trip_pk, stop_sequence)` — enforces trip stop ordering and accelerates trip-detail scans.
  2. `idx_stop_times_stop_dep (stop_pk, departure_secs, trip_pk)` — covering index powering schedule-aware Dijkstra earliest-departure lookups.
  3. Composite FK indexes on `(feed_id, trip_pk)` and `(feed_id, stop_pk)` — automatically maintained by InnoDB to enforce feed consistency and accelerate feed-scoped queries without needing duplicate secondary indexes.
- **Avoided Redundant Indexes:** Removed duplicate `(feed_id, stop_pk)` secondary index and avoided single-column indexes on `stop_sequence`, `arrival_time_raw`, or `departure_time_raw`, preventing wasted disk/RAM during bulk load.
- **Transfer Lookup Index:** `idx_transfers_feed_stops (feed_id, from_stop_pk, to_stop_pk)` supports fast stop-pair lookups on `transfers` alongside optional route/trip transfer fields.

---

## 4. JDBC Architecture

- **`DatabaseConfig`:** Loads `db.url`, `db.username`, `db.password` from external `config/database.properties`, classpath `/config/database.properties`, or `ROUTEMIND_DB_*` environment variables (never hardcoded).
- **`DBConnection`:** Wraps `DriverManager.getConnection(...)`, exposes `getConnection()`, `getServerConnection()` (for database creation), and `testConnection()`.
- **`DatabaseInitializer`:** Executes `database/schema/schema.sql` and `database/schema/indexes.sql`, handles already-existing indexes gracefully, and verifies all 17 required tables via `DatabaseMetaData`.
- **`TransactionManager`:** Manages explicit `setAutoCommit(false)` boundaries, committing on success and rolling back automatically on `SQLException` or `RuntimeException`.
- **DAO Layer (`com.routemind.dao`):** `UserDAO`, `AgencyDAO`, `StopDAO`, `RouteDAO`, `TripDAO`, `StopTimeDAO` (including `insertBatch()`), and `JourneyHistoryDAO` use parameterized `PreparedStatement` queries and `try-with-resources` exclusively.

---

## 5. Database Initialization Instructions

1. Ensure **MySQL 8.0+** is running locally.
2. Copy `src/main/resources/config/database.properties.example` to `src/main/resources/config/database.properties` (or `config/database.properties`) and set `db.url`, `db.username`, and `db.password`.
3. Initialize the schema either:
   - **Via MySQL CLI:**
     ```bash
     mysql -u root -p < database/schema/schema.sql
     mysql -u root -p < database/schema/indexes.sql
     ```
   - **Programmatically via Java:** Invoke `new DatabaseInitializer(new DBConnection()).initialize()`.
4. *(Optional QA Verification Only)* Load `database/schema/sample_test_data.sql` to verify constraints without importing MTC data, then delete `TEST_ONLY_FEED` before real GTFS ingestion.
