# RouteMind — Database Verification Report (Stage 9)

**Status:** Schema, indexes, JDBC repositories, and verification SQL scripts are implemented; **live MySQL 8 execution is pending** because `mysql`, `mvn`, and `javac` are not installed on `PATH` in this workspace environment.

---

## 1. Schema & Referential Integrity Overview

The MySQL 8 database `routemind_db` (`database/schema/schema.sql` + `database/schema/indexes.sql`) defines **17 InnoDB `utf8mb4` tables** with **36 composite feed-scoped foreign keys** that prevent cross-feed entity mixing:

| Category | Tables |
|---|---|
| Feed & Agency | `gtfs_feeds`, `agencies` |
| Stops & Routes | `stops`, `routes` |
| Service & Schedules | `service_calendars`, `calendar_dates`, `trips`, `stop_times`, `frequencies`, `shapes` |
| Transfers & Interchanges | `transfers`, `interchange_connections` |
| Fares (GTFS v1) | `fare_attributes`, `fare_rules` |
| Application / User | `users`, `favourite_routes`, `journey_history` |

Key integrity properties enforced in DDL and JDBC code:
- Extended GTFS timestamps (`>= 24:00:00`) are stored as `BIGINT` seconds (`arrival_secs`, `departure_secs`, `start_secs`, `end_secs`).
- `gtfs_feeds.import_status` tracks `PENDING`, `PROCESSING`, `COMPLETED`, `FAILED`, and `PARTIALLY_COMPLETED`.
- `GraphRepository` and `ScheduleContext.fromDatabase(...)` strictly filter on `f.import_status = 'COMPLETED' AND f.is_active = 1`.
- `transfers` preserves optional `from_route_pk`, `to_route_pk`, `from_trip_pk`, and `to_trip_pk` columns.
- `metro-cmrl.zip` is excluded from production import to prevent duplicate Metro records; `metro-india-metro.zip` is imported with `agency_id = 'cmrl'` filtering (excluding 2,929 bundled MRTS `sr` rows).

---

## 2. Verified Dry-Run Baseline Counts (Reference for Live DB Comparison)

These counts were produced by programmatic dry-run inspection of the read-only archives in `datasets/incoming/` (`docs/import-reports/*-dry-run-report.md`). **They are dry-run baselines, NOT live MySQL row counts.**

| Feed | Archive | Stops | Routes | Trips | Stop Times | Frequencies | Shapes | Notes |
|---|---|---:|---:|---:|---:|---:|---:|---|
| `MTC` | `mtc-bus.zip` | 3,834 | 1,135 | 51,743 | 1,488,562 | 0 | 562,925 | 2,227 post-midnight rows; no fares |
| `CMRL` | `metro-india-metro.zip` (`agency_id='cmrl'`) | 57 | 5 | 222 | 3,996 | 4 | 22,555 | 2,929 bundled `sr` rows filtered out; Sunday frequencies |
| `SR` | `suburban-rail-mrts.zip` | 388 | 753 | 756 | 15,300 | 0 | 13,748 | Suburban Rail & MRTS; no fares |

*Exact live MySQL table counts must be recorded after running the GTFS importer on a local MySQL 8 instance.*

---

## 3. Local MySQL 8 Verification Procedure

Run the following commands on a machine with MySQL 8, JDK 17, and Maven 3.8+ installed:

```bash
# 1. Create schema and indexes
mysql -u <username> -p < database/schema/schema.sql
mysql -u <username> -p < database/schema/indexes.sql

# 2. Configure local credentials (never commit database.properties)
copy config\application.properties.example config\database.properties

# 3. Execute GTFS import (MTC -> CMRL -> SR)
mvn exec:java -Dexec.mainClass="com.routemind.importer.GTFSImporter" -Dexec.args="--import"

# 4. Run full table count, per-feed breakdown, and FK integrity verification
mysql -u <username> -p < scripts/setup-database.sql
```

### Expected Verification Outcomes (`scripts/setup-database.sql`)
1. Query 1 returns all **17** tables using `InnoDB` and `utf8mb4_unicode_ci`.
2. Query 2 shows `MTC`, `CMRL`, and `SR` with `import_status = 'COMPLETED'` and `is_active = 1`.
3. Queries 3 & 4 match the dry-run validated counts above within expected deduplication rules.
4. Query 5 returns **0** violations for every orphan-FK, negative-duration, and non-positive-headway check.
