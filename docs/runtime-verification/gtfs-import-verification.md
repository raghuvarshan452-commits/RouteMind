# RouteMind — GTFS Import Runtime Verification Report

**Dry-Run Java Execution Status:** `PASS` (all 3 real Chennai GTFS archives streamed and validated by compiled `com.routemind.importer.GTFSImporter --dry-run` in `target/routemind.jar` in ~8 seconds).  
**Live MySQL Database Import Status:** `BLOCKED` (MySQL 8 server is not installed/running on `127.0.0.1:3306`).

---

## 1. Real Java `GTFSImporter --dry-run` Execution Results

Executed command:
```bash
java -Xmx2g -cp target/routemind.jar com.routemind.importer.GTFSImporter --dry-run
```
- **Exit Code:** `0`
- **Duration:** `~8 s` (`21:44:53` to `21:45:01`)
- **Total Records Processed:** `2,168,919` (`0` rejected, `0` errors)

### Actual Dry-Run Counts (Compiled Java Importer — NOT Database Inserts)

| Feed | Archive | Stops (Validated) | Routes (Validated) | Trips (Validated) | Stop Times (Validated) | Frequencies | Shapes | Transfers | Filtered Rows | Rejected | DB Inserted |
|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| `MTC` | `mtc-bus.zip` | 3,834 | 1,135 | 51,743 | 1,488,562 | 0 | 562,925 | 0 | 0 | 0 | `0` (dry-run) |
| `CMRL` | `metro-india-metro.zip` (`agency_id='cmrl'`) | 308 | 3 | 1,169 | 20,295 | 4 | 2,491 (`3,069` raw, `578` filtered) | 8 (`12` raw, `4` filtered) | 2,929 (`sr` agency) | 0 | `0` (dry-run) |
| `SR` | `suburban-rail-mrts.zip` | 388 | 753 | 756 | 15,300 | 0 | 13,748 | 0 | 0 | 0 | `0` (dry-run) |
| **Total** | | **4,530** | **1,891** | **53,668** | **1,524,157** | **4** | **579,164** | **8** | **2,929** | **0** | **`0` (dry-run)** |

---

## 2. Unit & Importer Test Results (`mvn clean test`)

| Test Class | Executed | Passed | Failed | Skipped | Notes |
|---|---:|---:|---:|---:|---|
| `GTFSImporterTest` | 6 | 6 | 0 | 1 | Safe ZIP extraction, CSV streaming, validation, multi-agency filtering, dry-run report passed; 1 MySQL-gated DB import test skipped |
| `FrequencyProcessorTest` | 6 | 6 | 0 | 0 | Valid frequencies, `25:15:00` extended times, invalid headway/exact_times, duplicates, unknown trip all passed |

---

## 3. Pending Live-Database Verification Items (`BLOCKED`)

Because MySQL 8 is unavailable in this environment, the following live database operations remain **BLOCKED**:
- Actual JDBC batch inserts into `routemind_db` (`--import`).
- Live verification of `gtfs_feeds.import_status` transitions (`PROCESSING` → `COMPLETED` / `FAILED`) and `--reset=<FEED>` cleanup on a real MySQL instance.
- Comparison of live MySQL table row counts against the verified Java dry-run counts above.
