# RouteMind — Final MySQL 8 Live Runtime Verification Report

**Verification Date:** 2026-12-08  
**Database Engine:** MySQL Server `8.0.46` (`MySQL80` Windows service, `localhost:3306`)  
**JVM / Build Tooling:** OpenJDK `25.0.4.1` LTS (`javac --release 17`) & Apache Maven `3.9.16` (Eclipse bundled runtimes)  
**Overall Live Runtime Status:** **PASS** (with one documented dataset limitation: `interchange_connections` currently contains `0` rows, so cross-feed Bus↔Metro↔Rail transfers are not yet populated in the database).

---

## 1. MySQL Installation & Version Status — `PASS`

- **Service:** `MySQL80` (`Running`, `Automatic`)
- **Port `127.0.0.1:3306`:** Accessible (`True`)
- **Server Version (`SELECT VERSION()`):** `8.0.46`
- **Credentials Configuration:** `config/database.properties` created from `config/application.properties.example`, verified excluded from Git via `.gitignore`, zero passwords logged or bundled in `target/routemind.jar`.

---

## 2. Database Connection Status — `PASS`

- `DBConnection.testConnection()`: `true` in **`714 ms`** against `jdbc:mysql://localhost:3306/routemind_db`.

---

## 3. Schema Creation Status — `PASS`

- Executed `database/schema/schema.sql` and `database/schema/indexes.sql` cleanly with zero errors.
- Verified via `information_schema` & `scripts/setup-database.sql`:
  - **17** `InnoDB` `utf8mb4_unicode_ci` tables (`gtfs_feeds`, `agencies`, `stops`, `routes`, `service_calendars`, `calendar_dates`, `trips`, `stop_times`, `shapes`, `frequencies`, `transfers`, `interchange_connections`, `fare_attributes`, `fare_rules`, `users`, `favourite_routes`, `journey_history`)
  - **36** composite feed-scoped foreign keys
  - **59** distinct indexes

---

## 4. GTFS Import Status — `PASS`

Imported all three real Chennai GTFS archives from `datasets/incoming/` using `java -Xmx2g -cp target/routemind.jar com.routemind.importer.GTFSImporter --import`:

| Feed | Archive | Final `import_status` | `is_active` | Processed | Inserted | Filtered | Rejected |
|---|---|---|---:|---:|---:|---:|---:|
| `MTC` | `mtc-bus.zip` | `COMPLETED` | `1` | 2,108,201 | 2,108,201 | 0 | 0 |
| `CMRL` | `metro-india-metro.zip` (`agency_id='cmrl'`) | `COMPLETED` | `1` | 29,768 | 26,839 | 2,929 (`sr`) | 0 |
| `SR` | `suburban-rail-mrts.zip` | `COMPLETED` | `1` | 30,950 | 30,950 | 0 | 0 |

- Re-running `--import` automatically skipped `CMRL` and `SR` (already `COMPLETED`), proving duplicate-import protection.

---

## 5. Actual MySQL 8 Database Row Counts (`scripts/setup-database.sql`) — `PASS`

*(Measured directly from live MySQL 8 `routemind_db` — NOT dry-run counts.)*

| Table | Total Rows | `MTC` | `CMRL` | `SR` |
|---|---:|---:|---:|---:|
| `gtfs_feeds` | **3** | 1 | 1 | 1 |
| `agencies` | **3** | 1 | 1 | 1 |
| `stops` | **4,530** | 3,834 | 308 | 388 |
| `routes` | **1,888** | 1,132 | 3 | 753 |
| `service_calendars` | **10** | 1 | 5 | 4 |
| `calendar_dates` | **0** | 0 | 0 | 0 |
| `trips` | **53,668** | 51,743 | 1,169 | 756 |
| `stop_times` | **1,524,157** | 1,488,562 | 20,295 | 15,300 |
| `shapes` | **579,164** | 562,925 | 2,491 | 13,748 |
| `frequencies` | **4** | 0 | 4 | 0 |
| `transfers` | **8** | 0 | 8 | 0 |
| `interchange_connections` | **0** | — | — | — |
| `fare_attributes` | **5** | 0 | 5 | 0 |
| `fare_rules` | **2,550** | 0 | 2,550 | 0 |
| `users` / `favourite_routes` / `journey_history` | **0 / 0 / 0** | — | — | — |

### Data & Foreign-Key Integrity Checks (`0` Violations)
- `orphan_trips_without_route`: `0`
- `orphan_stop_times_without_trip`: `0`
- `orphan_stop_times_without_stop`: `0`
- `orphan_frequencies_without_trip`: `0`
- `negative_stop_time_durations`: `0`
- `non_positive_frequency_headways`: `0`
- `null_stop_coords` (outside Chennai `lat 12..14, lon 79..81.5`): `0`
- `null_stop_names`: `0`
- `null_route_mode`: `0`

---

## 6. Maven Build & Automated Test Results (Live MySQL 8) — `PASS`

Previously verified offline (before MySQL): `84 passed, 8 skipped`.  
**New live-MySQL 8 verification:**
- `mvn clean test`: **BUILD SUCCESS** (`19.574 s`) — **92 discovered, 92 executed, 92 passed, 0 failed, 0 errors, 0 skipped** (including all 7 `DatabaseIntegrationTest` + all 7 `GTFSImporterTest` live-DB tests).
- `mvn clean package`: **BUILD SUCCESS** (`21.656 s`) — produced executable shaded JAR `target/routemind.jar`.

---

## 7. Production Graph Construction Results — `PASS`

Built directly from live MySQL 8 (`GraphBuilder.buildFromDatabase()`, `ValidationMode.LIGHTWEIGHT_PRODUCTION`):
- **Active Feeds Loaded:** `CMRL`, `SR`, `MTC` (all `COMPLETED` & `is_active = 1`)
- **Total Stop Nodes:** `4,530`
- **Total Edges:** `1,470,497` (`1,470,489` ride edges + `8` official CMRL transfers + `0` estimated walking + `0` unverified)
- **Invalid Records:** `0`
- **Disconnected Components:** `788`
- **Graph Build Time:** `16,314 ms` (`16.3 s`)
- **ScheduleContext Bulk Load Time (5 SQL queries):** `30,874 ms` (`30.9 s`)
- **Heap Delta / Total Used:** `249.0 MB` / `254.7 MB`

---

## 8. Real Chennai Journey-Planning Results (Travel Date: `2026-12-08`, Departure: `08:30:00`)

| Scenario | Source → Destination | Modes Used | Transfers | Travel / Wait / Walk | Total Duration | Planning Time | Validation Violations | Status |
|---|---|---|---:|---|---|---:|---:|---|
| **Bus-only (`MTC_BUS`)** | Pudupakkam Law College (`8194`) → Karanai (`5288`) | `MTC_BUS` (Route `M51D`, trip `1844-O-DOWN-199483`, 4 hops) | 0 | `360s` / `1200s` / `0s` | `1560s` (`26m 00s`, `08:49:15→08:56:00`) | `33 ms` | **0** | **PASS** |
| **Metro-only (`CHENNAI_METRO`)** | AG–DMS (`3836`) → High Court (`3936`) | `CHENNAI_METRO` (Blue Line `1`, trip `blue-1131305_WD`, 5 hops) | 0 | `683s` / `467s` / `0s` | `1150s` (`19m 10s`, `08:35:52→08:49:10`) | `70 ms` | **0** | **PASS** |
| **Metro Interchange (`OFFICIAL_TRANSFER`)** | Guindy (`3932`) → Ekkattuthangal (`3918`) | `CHENNAI_METRO` (Blue `1` → Official Transfer at Alandur `180s` → Green `2`, trip `green-0232806_WD`) | 1 | `286s` / `160s` / `180s` | `626s` (`10m 26s`, `08:30:49→08:40:26`) | `28 ms` | **0** | **PASS** |
| **Suburban Rail (`SUBURBAN_RAIL`)** | CHENNAI BEACH JN. (`4143`) → NUNGAMBAKKAM (`4148`) | `SUBURBAN_RAIL` (Route `40523`, trip `40523_T1`, 5 hops) | 0 | `960s` / `240s` / `0s` | `1200s` (`20m 00s`, `08:30:00→08:50:00`) | `5 ms` | **0** | **PASS** |
| **Cross-Feed Multimodal (`MTC_BUS` → `CHENNAI_METRO`)** | Pudupakkam Law College (`8194`) → High Court (`3936`) | None (`Found=false`) | — | — | — | `1064 ms` | — | **BLOCKED (Data)** |

*Cross-Feed Multimodal Note:* Returned `Found=false` honestly because the three upstream GTFS archives do not ship cross-agency `transfers.txt` entries and `interchange_connections` currently has `0` rows. RouteMind did not invent fake cross-feed connections.

---

## 9. Swing Application & Live Visualization Verification — `PASS`

- Launched `MainFrame` (`1280x820`) populated with the live MySQL 8 `TransportGraph` (`4,530` stops / `1,470,497` edges) and `ScheduleContext`:
  - `GraphLayoutEngine` projected all `4,530` stops and `13,053` aggregated edges in **`365 ms`**.
  - `RouteHighlighter` highlighted the real Chennai Metro journey (`AG–DMS → High Court`) with `HIGHLIGHT_ACTIVE=true` and **`0` inconsistencies**.
  - Total GUI + visualization render + clean shutdown completed in `2,949 ms` with `EXIT_CODE=0`.
- **Genuine Runtime Screenshots Saved:**
  - `docs/runtime-verification/screenshots/live-dashboard.png` (`41,762` bytes)
  - `docs/runtime-verification/screenshots/live-visualization-highlighted.png` (`250,599` bytes)

---

## 10. Real Error Encountered & Fix Applied

- **MySQL `utf8mb4_unicode_ci` Case-Folding on MTC `routes.txt`:**
  - *Symptom:* During initial MTC import, MySQL's case-insensitive unique index `uq_routes_feed_gtfs` folded `102x`/`26ct`/`57ct` into `102X`/`26CT`/`57CT`, causing `RouteProcessor`'s case-sensitive `HashMap` to miss those 3 lowercase route IDs and reject 82 trips + 606 stop_times (`PARTIALLY_COMPLETED`).
  - *Fix:* Updated `RouteProcessor.loadFeedScopedLookup(...)` in `src/main/java/com/routemind/importer/processor/RouteProcessor.java` to use `new TreeMap<>(String.CASE_INSENSITIVE_ORDER)` matching MySQL's collation, rebuilt `target/routemind.jar`, and cleanly re-imported `MTC` to `COMPLETED` with **0 rejected records**.

---

## 11. Remaining Limitations

1. **Cross-Feed Interchange Table Empty (`interchange_connections = 0`):** To enable Bus ↔ Metro ↔ Suburban Rail transfers across distinct feeds (e.g., Central Bus Stop ↔ Central Metro ↔ Park Town / Chennai Central), proximity-based `ESTIMATED_WALKING` or verified `OFFICIAL_GTFS` interchange rows must be populated into `interchange_connections`.
2. **System `PATH` for Standalone CLI:** Standalone `java` and `mvn` are still not on Windows `PATH` (Eclipse's bundled OpenJDK 25.0.4.1 and Maven 3.9.16 were used). Add JDK 17+ `bin` to `PATH` to run `scripts\run-routemind.bat` directly.
3. **Fare Coverage:** MTC Bus and Suburban Rail/MRTS GTFS archives contain no fare tables; only CMRL has verified fares (`5` fare attributes, `2,550` fare rules).
