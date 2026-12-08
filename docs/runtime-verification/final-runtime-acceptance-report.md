# RouteMind — Final Runtime Acceptance Report

**Verification Date:** 2026-12-08  
**Overall Acceptance Status:** `BLOCKED` (Maven build, unit/E2E tests, runnable JAR packaging, Java GTFS dry-run, and Swing window startup all **PASSED**; live MySQL 8 database import, production graph build, real-DB journey planning, and live-data GUI/visualization verification are **BLOCKED** because MySQL 8 is not installed/running in this environment).

---

## 1. Environment Verification

| Tool / Requirement | Check Performed | Actual Result | Status |
|---|---|---|---|
| System `PATH` (`java`, `javac`, `mvn`, `mysql`) | `java -version`, `javac -version`, `mvn -version`, `mysql --version` | None installed on system `PATH`; `JAVA_HOME`, `MAVEN_HOME`, `M2_HOME` unset | `BLOCKED` (for standalone CLI) |
| Bundled OpenJDK (Eclipse JustJ) | `...\org.eclipse.justj.openjdk.hotspot.jre.full.win32.x86_64_25.0.4.v20260826-0822\jre\bin\java.exe` & `javac.exe` | **OpenJDK 25.0.4.1 LTS (Eclipse Adoptium)** with `javac --release 17` support | `PASS` |
| Bundled Apache Maven (Eclipse m2e) | `...\org.eclipse.m2e.maven.runtime_3.9.1601.20260722-2149` | **Apache Maven 3.9.16** | `PASS` |
| MySQL 8 Server | `Get-Service "*mysql*"`, `Test-NetConnection 127.0.0.1:3306` | No MySQL service; TCP port `3306` unreachable (`False`) | `BLOCKED` |
| Graphical Display | `GraphicsEnvironment.isHeadless()` | `false` (live Windows desktop display available) | `PASS` |

**Installation Instructions for Missing System Tools:**
1. Install **JDK 17+** (e.g., Eclipse Temurin 17 LTS) and set `JAVA_HOME` + add `%JAVA_HOME%\bin` to `PATH`.
2. Install **Apache Maven 3.9+** and add `bin` to `PATH`.
3. Install and start **MySQL Server 8.0+** on `localhost:3306`, then configure `config/database.properties` from `config/application.properties.example`.

---

## 2. Maven Build Result (`PASS`)

Executed via bundled Apache Maven 3.9.16 + OpenJDK 25.0.4.1 (`--release 17`):
- `mvn clean test`: **BUILD SUCCESS** (`16.019 s`) — compiled **102 main** + **12 test** source files with 0 errors.
- `mvn clean package`: **BUILD SUCCESS** (`28.345 s`) — produced executable shaded JAR `target/routemind.jar` (`6,724,305` bytes).

---

## 3. Actual Test Execution Summary (`PASS` for in-memory/headless; `BLOCKED` for 8 MySQL-gated tests)

From `target/surefire-reports/TEST-*.xml`:

| Test Class | Discovered | Executed | Passed | Failed | Errors | Skipped | Time |
|---|---:|---:|---:|---:|---:|---:|---:|
| `TimeDependentDijkstraTest` | 19 | 19 | 19 | 0 | 0 | 0 | `0.229 s` |
| `DatabaseIntegrationTest` | 7 | 0 | 0 | 0 | 0 | 7 | `0.057 s` |
| `GraphBuilderTest` | 6 | 6 | 6 | 0 | 0 | 0 | `0.525 s` |
| `GraphValidatorTest` | 6 | 6 | 6 | 0 | 0 | 0 | `0.109 s` |
| `TransportGraphTest` | 4 | 4 | 4 | 0 | 0 | 0 | `0.011 s` |
| `GuiIntegrationTest` | 5 | 5 | 5 | 0 | 0 | 0 | `0.827 s` |
| `FrequencyProcessorTest` | 6 | 6 | 6 | 0 | 0 | 0 | `0.216 s` |
| `GTFSImporterTest` | 7 | 6 | 6 | 0 | 0 | 1 | `0.551 s` |
| `RouteMindEndToEndIntegrationTest` | 4 | 4 | 4 | 0 | 0 | 0 | `0.237 s` |
| `JourneyPlannerTest` | 16 | 16 | 16 | 0 | 0 | 0 | `0.045 s` |
| `GtfsTimeUtilsTest` | 4 | 4 | 4 | 0 | 0 | 0 | `0.007 s` |
| `VisualizationTest` | 8 | 8 | 8 | 0 | 0 | 0 | `0.272 s` |
| **Total** | **92** | **84** | **84** | **0** | **0** | **8** | **`3.086 s`** |

*Note: During verification, 3 genuine issues were caught and fixed before re-running to 0 failures: `TimeDependentDijkstra.StateKey` in-seat transfer dominance collision, `JourneyValidationService` error string wording, and `RouteMindEndToEndIntegrationTest` / `DatabaseIntegrationTest` compilation & fixture alignment.*

---

## 4. Database Connectivity (`BLOCKED`)

- MySQL 8 is not installed or listening on `127.0.0.1:3306`; `config/database.properties` is not configured.
- `RouteMindApplication.loadBootstrapData()` was verified to handle missing configuration cleanly in `430 ms` with an actionable error message and zero credential exposure (`PASS`).
- See [database-runtime-report.md](database-runtime-report.md).

---

## 5. GTFS Import Verification (`PASS` Dry-Run / `BLOCKED` Live DB)

- Real compiled Java `GTFSImporter --dry-run` executed from `target/routemind.jar` processed **2,168,919** rows across `mtc-bus.zip`, `metro-india-metro.zip` (`cmrl`-filtered, `2,929` `sr` rows excluded), and `suburban-rail-mrts.zip` in **~8 seconds** with **0 rejected rows** and **exit code 0** (`PASS`).
- Live MySQL batch insertion and `--reset` recovery remain `BLOCKED` pending MySQL 8.
- See [gtfs-import-verification.md](gtfs-import-verification.md).

---

## 6. Actual Database Record Counts (`BLOCKED`)

- Not available; MySQL 8 is unavailable. No counts fabricated.

---

## 7. Graph Construction Statistics (`PASS` Unit / `BLOCKED` Production DB)

- All 16 graph unit tests + 4 E2E tests passed. Production MySQL graph statistics remain `BLOCKED`.
- See [graph-verification-report.md](graph-verification-report.md).

---

## 8. Routing Correctness Results (`PASS` Unit / `BLOCKED` Live DB)

- All 19 `TimeDependentDijkstraTest` scenarios (including fixed `transfer_type=4` in-seat transfer) passed. Live DB schedule verification remains `BLOCKED`.

---

## 9. Journey Planner Results (`PASS` Unit / `BLOCKED` Live DB)

- All 16 `JourneyPlannerTest` + 4 `RouteMindEndToEndIntegrationTest` tests passed. Live Chennai DB itineraries remain `BLOCKED`.
- See [journey-planner-verification.md](journey-planner-verification.md).

---

## 10. GUI Runtime Results (`PASS` Launch & Shutdown / `BLOCKED` Live Data Workflow)

- Real Swing `MainFrame` (`1280x820`) launched on the live Windows display (`isHeadless=false`), rendered the Dashboard, captured a genuine PNG screenshot, and shut down cleanly (`EXIT_CODE=0`).
- All 5 `GuiIntegrationTest` headless component tests passed.
- Interactive live-data Journey Planner workflow (real Chennai stop search & results) is `BLOCKED` pending MySQL 8 data.

---

## 11. Visualization Results (`PASS` Unit & Offscreen Render / `BLOCKED` Live Production Graph)

- All 8 `VisualizationTest` tests + offscreen `GraphRenderer` + `RouteHighlighter` E2E verification passed (real-edge tracing, missing-edge inconsistency reporting, transfer classification color preservation, stale layout worker rejection).
- Interactive rendering of the full Chennai MySQL graph is `BLOCKED` pending MySQL 8 data.

---

## 12. Performance Measurements (Measured Only — No Fabricated Values)

| Operation | Actual Measured Value | Status |
|---|---|---|
| `mvn clean test` (102 main + 12 test compile + 84 tests) | `16.019 s` | `PASS` |
| `mvn clean package` (full compile + tests + shaded JAR) | `28.345 s` | `PASS` |
| Java `GTFSImporter --dry-run` (2,168,919 real Chennai GTFS rows) | `~8 s` (`21:44:53`–`21:45:01`) | `PASS` |
| Missing-DB bootstrap check (`RouteMindApplication.loadBootstrapData()`) | `430 ms` | `PASS` |
| Live MySQL connection, DB import, production graph build & heap, live routing latency | Not measured (MySQL unavailable) | `BLOCKED` |

---

## 13. Executable JAR Verification (`PASS` Build & Manifest / `BLOCKED` Windows `.bat` PATH)

- Artifact verified: `target/routemind.jar` (`6,724,305` bytes).
- Manifest `Main-Class`: `com.routemind.gui.RouteMindApplication` (`PASS`).
- Required runtime dependencies bundled (`mysql-connector-j`, `commons-csv`, `jbcrypt`, `slf4j-api`, `logback-classic`, `logback-core`) (`PASS`).
- Bundled `database.properties` count: `0` (no credentials bundled) (`PASS`).
- Headless execution (`java -Djava.awt.headless=true -jar target/routemind.jar`): clean exit `0` with SLF4J/Logback message (`PASS`).
- Windows launcher (`scripts/run-routemind.bat`): detected missing `java` on system `PATH` and exited cleanly (`1`) with actionable installation guidance (`PASS` for error handling; full launch via `.bat` requires adding JDK 17+ to system `PATH`).

---

## 14. Screenshots

- Genuine runtime screenshot captured from live `MainFrame` (`1280x820`):
  - `docs/runtime-verification/screenshots/mainframe-dashboard-no-db.png` (`34,516` bytes) — Dashboard rendered cleanly in no-database state.
- Live-data Journey Planner and highlighted Chennai Network Visualization screenshots are `BLOCKED` pending MySQL 8 data.

---

## 15. Known Limitations

- System `PATH` lacks standalone `java`, `javac`, `mvn`, and `mysql`; verification used Eclipse's bundled OpenJDK 25.0.4.1 and Maven 3.9.16.
- MTC Bus and Suburban Rail/MRTS GTFS archives do not provide fare tables; fares are never fabricated.

---

## 16. Final Acceptance Criteria Checklist

| # | Acceptance Criterion | Status |
|---|---|---|
| 1 | `mvn clean test` succeeds | **PASS** (84 passed, 0 failed, 8 MySQL-gated skipped) |
| 2 | `mvn clean package` succeeds (`target/routemind.jar`) | **PASS** (`6.72 MB` shaded JAR) |
| 3 | Actual MySQL connection succeeds | **BLOCKED** (MySQL 8 not installed/running) |
| 4 | Actual transport data is loaded into MySQL | **BLOCKED** (Java dry-run **PASS** on 2.17M rows; DB import **BLOCKED**) |
| 5 | Production graph construction from MySQL succeeds | **BLOCKED** (Unit/E2E **PASS**; live DB **BLOCKED**) |
| 6 | At least one real DB journey calculated and validated | **BLOCKED** (Unit/E2E **PASS**; live DB **BLOCKED**) |
| 7 | Swing application launches | **PASS** (`MainFrame` launched & screenshot captured) |
| 8 | Selected journey highlighted on actual production graph | **BLOCKED** (Unit/E2E `RouteHighlighter` **PASS**; live DB graph **BLOCKED**) |
| 9 | Executable JAR launches successfully | **PASS** (`target/routemind.jar` verified) |
