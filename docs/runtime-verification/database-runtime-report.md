# RouteMind — Database Runtime Verification Report

**Overall Status:** `BLOCKED` (MySQL 8 server is not installed/running on `127.0.0.1:3306` and no `database.properties` or `ROUTEMIND_DB_*` credentials are configured in this environment).

---

## 1. Environment & Connectivity Checks (Executed 2026-12-08)

| Check | Command / Mechanism | Actual Result | Status |
|---|---|---|---|
| MySQL CLI on `PATH` | `mysql --version` | `'mysql' is not recognized` | `BLOCKED` |
| Windows MySQL Service | `Get-Service -Name "*mysql*"` | No MySQL service found | `BLOCKED` |
| TCP Port `127.0.0.1:3306` | `Test-NetConnection -ComputerName 127.0.0.1 -Port 3306` | `WARNING: TCP connect to (127.0.0.1 : 3306) failed` (`False`) | `BLOCKED` |
| DB Config File Presence | `config/database.properties`, `src/main/resources/config/database.properties` | Neither file present (`False`, `False`) | `BLOCKED` |
| Missing-Config Runtime Handling | `RouteMindApplication.loadBootstrapData()` | Returned clean sanitized error in `430 ms`: *"Database configuration is incomplete. Copy src/main/resources/config/database.properties.example..."* | `PASS` |
| Live-DB Integration Tests (`DatabaseIntegrationTest`) | `mvn clean test` | 7/7 tests gracefully skipped via `Assumptions.assumeTrue(dbAvailable, ...)` | `BLOCKED` |

---

## 2. Schema Table Mapping (Verified Against `database/schema/schema.sql`)

The actual MySQL 8 schema (`routemind_db`) defines **17 tables** (note exact pluralized table names vs. generic GTFS names):

- `gtfs_feeds`, `agencies` *(not `agency`)*, `routes`, `stops`, `trips`, `stop_times`, `frequencies`, `service_calendars` *(not `calendar`)*, `calendar_dates`, `transfers`, `shapes`, `interchange_connections`, `fare_attributes`, `fare_rules`, `users`, `favourite_routes`, `journey_history`.

Production graph queries (`GraphRepository` and `ScheduleContext.fromDatabase`) enforce:
```sql
WHERE f.import_status = 'COMPLETED' AND f.is_active = 1
```

---

## 3. Actual Database Record Counts

**Not available — `BLOCKED`.** No live MySQL 8 instance is running in this environment, so zero live SQL row counts were retrieved. No counts have been fabricated.

To run live verification once MySQL 8 is installed and started:
```bash
mysql -u <username> -p < database/schema/schema.sql
mysql -u <username> -p < database/schema/indexes.sql
copy config\application.properties.example config\database.properties
# Edit config\database.properties with local credentials
java -Xmx2g -cp target/routemind.jar com.routemind.importer.GTFSImporter --import
mysql -u <username> -p < scripts/setup-database.sql
```
