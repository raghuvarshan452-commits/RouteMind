# RouteMind

**RouteMind – Intelligent Multimodal Public Transport Route Optimization and Journey Planning System**

RouteMind is a desktop-based Object-Oriented Java application designed for Chennai's public transportation ecosystem. It integrates real GTFS transit feeds across **MTC Bus**, **Chennai Metro (CMRL)**, and **Chennai Suburban Railway & MRTS** to help passengers discover direct and multimodal connecting journeys.

---

## Project Objectives

1. Search for journeys between any two public transport stops in Chennai.
2. Filter searches by preferred transport modes (MTC Bus, Chennai Metro, Suburban Rail/MRTS).
3. Discover both direct and multimodal connecting journeys with transfers.
4. Identify the **fastest** journey based on verified GTFS schedules.
5. Identify the **shortest-distance** journey based on geographic coordinates and shapes.
6. Identify the **cheapest** journey where verified GTFS fare data is available (without fabricating missing fares).
7. Inspect step-by-step journey details, transfers, and timings.
8. Visualize selected routes graphically using **Java2D**.
9. Save and manage **favourite journeys** per user.
10. Maintain persistent **journey search history**.

---

## Technology Stack

| Component | Technology |
|---|---|
| Language | Java 17 |
| Desktop GUI | Java Swing |
| Graphical Route Rendering | Java2D (`Graphics2D`) |
| Database | MySQL 8 |
| Database Connectivity | JDBC (`mysql-connector-j`) |
| Build & Dependency Management | Apache Maven (Eclipse IDE compatible) |
| GTFS CSV Parsing | Apache Commons CSV |
| Routing Algorithm | Dijkstra's Shortest Path Algorithm |
| Password Hashing | jBCrypt |
| Logging | SLF4J + Logback |
| Testing | JUnit 5 (Jupiter) |

---

## Architecture Overview

RouteMind follows a strict **layered Object-Oriented architecture**. Implementation status is tracked explicitly per layer:

### Implemented (Stages 1–3)
- **Entry Point (`com.routemind.Main`):** Stage 1 bootstrap entry point with SLF4J logging and Swing confirmation dialog.
- **Data Access & Database (`com.routemind.dao`, `com.routemind.database`):** Externalized JDBC configuration (`DatabaseConfig`), connection management (`DBConnection`), repeatable schema initializer (`DatabaseInitializer`), transaction boundaries (`TransactionManager`), and parameterized `PreparedStatement` DAOs (`UserDAO`, `AgencyDAO`, `StopDAO`, `RouteDAO`, `TripDAO`, `StopTimeDAO`, `FrequencyDAO`, `JourneyHistoryDAO`) targeting `routemind_db` (MySQL 8, composite feed-consistency FKs).
- **GTFS Importer (`com.routemind.importer`, `processor/`, `validator/`):** Safe ZIP extraction (`GTFSZipExtractor`), streaming UTF-8 Apache Commons CSV parsing (`GTFSCSVReader`), file/record validation, multi-agency filtering (`cmrl` only from `metro-india-metro.zip`), JDBC batch insertion across all 11 processors (including `FrequencyProcessor`, `CalendarDateProcessor`, `TransferProcessor`, `FareProcessor`), idempotent status/recovery tracking, and separate dry-run vs. database import reports.
- **Transport Network Graph (`com.routemind.graph`, `repository/`, `exception/` — Stage 4, Code Implemented, Pending Local Verification):** In-memory directed multimodal `TransportGraph` keyed by `stop_pk`, streaming MySQL `GraphRepository` (active `COMPLETED` feeds only), consecutive `RIDE` edge and classified transfer builder (`GraphBuilder`), `O(max out-degree)` / Union-Find `GraphValidator`, and `GraphBuildReport`.
- **Time-Dependent Dijkstra (`com.routemind.algorithm`, `exception/` — Stage 5, Code Implemented, Pending Local Verification):** Schedule-aware `TimeDependentDijkstra` with immutable thread-safe `ScheduleContext` (`service_calendars`, `calendar_dates`, `frequencies` `exact_times=1` and `exact_times=0`, extended GTFS times `>= 24:00:00`, and GTFS transfer restrictions).
- **Multimodal Journey Planner (`com.routemind.planner`, `service/`, `exception/` — Stage 6, Code Implemented, Pending Local Verification):** `JourneyPlanningService`, `TransferPlanningService`, `JourneyValidationService`, `TransportModeFilter` (8 mode filters), `JourneyRanking` (`FASTEST`, `FEWEST_TRANSFERS`, `LEAST_WALKING`), duplicate alternative elimination, and CLI entry point `JourneyPlanner`.
- **Model & Utils (`com.routemind.model`, `com.routemind.utils`):** Core domain entities (`TransportMode`, `User`, `Agency`, `Stop`, `Route`, `Trip`, `StopTime`, `Frequency`, `JourneyHistory`), extended GTFS time conversion (`GtfsTimeUtils` supporting `>= 24:00:00`), and Haversine coordinate utilities (`GeoUtils`).

- **Presentation (`com.routemind.gui`, `components/`, `theme/` — Stage 7, Code Implemented, Pending Local Verification):** Enterprise light-theme Java Swing desktop application (`RouteMindApplication`, `MainFrame`, `DashboardPanel`, `JourneyPlannerPanel`, `JourneyResultsPanel`, `JourneyDetailsPanel`, `NetworkStatisticsPanel`, `SettingsPanel`) with `SwingWorker` background execution.
- **Transport Network Visualization (`com.routemind.visualization`, `model/` — Stage 8, Code Implemented, Pending Local Verification):** Pure Java2D interactive graph canvas (`TransportGraphPanel`, `GraphRenderer`, `GraphLayoutEngine`, `GraphInteractionHandler`, `RouteHighlighter`, `GraphLegend`) with geographic-style coordinate projection, deterministic fallback layout, viewport culling, pan/zoom, stop inspector, and actual-route highlighting.

### Planned (Not Yet Implemented — Later Stages)
- **Additional Application Services (`com.routemind.service` — Planned, Stage 9+):** User authentication (BCrypt), verified GTFS fare calculator integration, saved favourites, and search history services. Package directory is scaffolded only; no classes exist yet.

See detailed design documents:
- [GTFS Dataset Analysis](docs/architecture/dataset-analysis.md)
- [System Architecture](docs/architecture/system-architecture.md)
- [Database Design & JDBC Architecture](docs/architecture/database-design.md)
- [Database Entity Relationships](docs/architecture/database-relationships.md)
- [GTFS Importer Design](docs/architecture/gtfs-importer-design.md)
- [GTFS-to-MySQL Data Mapping](docs/architecture/gtfs-data-mapping.md)
- [Multimodal Transport Graph Architecture](docs/architecture/graph-architecture.md)
- [Time-Dependent Dijkstra Algorithm Architecture](docs/architecture/algorithm-architecture.md)
- [Multimodal Journey Planner Architecture](docs/architecture/journey-planner-architecture.md)
- [Stage 5 & 6 Implementation Report](docs/reports/stage-5-6-implementation-report.md)
- [Java Swing GUI Architecture](docs/architecture/gui-architecture.md)
- [Java2D Network Visualization Architecture](docs/architecture/visualization-architecture.md)
- [Stage 7 & 8 Implementation Report](docs/reports/stage-7-8-implementation-report.md)
- [Stage 9 Final System Integration Report](docs/reports/final-system-integration-report.md)
- [Stage 9 Final Testing Report](docs/reports/final-testing-report.md)
- [Stage 9 Database Verification Report](docs/reports/database-verification-report.md)
- [Stage 9 Performance & Optimization Report](docs/reports/performance-report.md)
- [User Guide](docs/user-guide.md)
- [UML Class Diagram](docs/class-diagram/class-diagram.md)
- [Database & JDBC Class Diagram](docs/class-diagram/database-class-diagram.md)
- [Import Reports](docs/import-reports/)

---

## Project Structure

```text
ROUTE MIND/
├── pom.xml
├── README.md
├── .gitignore
├── src/
│   ├── main/
│   │   ├── java/com/routemind/
│   │   │   ├── Main.java
│   │   │   ├── algorithm/
│   │   │   ├── dao/
│   │   │   ├── database/
│   │   │   ├── gui/
│   │   │   ├── importer/
│   │   │   ├── model/
│   │   │   ├── service/
│   │   │   └── utils/
│   │   └── resources/
│   │       ├── logback.xml
│   │       ├── config/
│   │       │   └── application.properties
│   │       └── icons/
│   └── test/
│       └── java/com/routemind/
├── datasets/
│   ├── incoming/          # Read-only original GTFS ZIP files
│   ├── extracted/         # Temporary extracted files (ignored by git)
│   └── processed/         # Processed/derived artifacts (ignored by git)
├── database/
│   └── schema/            # MySQL 8 DDL scripts (Stage 2)
├── docs/
│   ├── architecture/
│   │   ├── dataset-analysis.md
│   │   └── system-architecture.md
│   ├── class-diagram/
│   │   └── class-diagram.md
│   └── screenshots/
└── logs/                  # Runtime log files
```

---

## Development Roadmap

- **Stage 1 (Completed):** Maven Java 17 project initialization, package/directory scaffolding, programmatic GTFS dataset inspection, Metro feed comparison & deduplication policy, preliminary architecture & UML class diagram.
- **Stage 2 (Completed):** Feed-scoped MySQL 8 schema (`database/schema/schema.sql`, `indexes.sql`, `sample_test_data.sql`) with composite feed-consistency FKs, JDBC infrastructure (`DatabaseConfig`, `DBConnection`, `DatabaseInitializer`, `TransactionManager`), domain models, and DAO foundation (`UserDAO`, `AgencyDAO`, `StopDAO`, `RouteDAO`, `TripDAO`, `StopTimeDAO`, `FrequencyDAO`, `JourneyHistoryDAO`).
- **Stage 3 (Implemented — Pending Local JDK/Maven/MySQL Verification):** Streaming Apache Commons CSV GTFS importer with safe ZIP extraction, multi-agency filtering (`cmrl` only from `metro-india-metro.zip`), JDBC batching across all 11 processors, idempotent status/recovery tracking, JUnit 5 tests, and dry-run validation reports (`docs/import-reports/*-dry-run-report.md`).
- **Stage 4 (Code Implemented — Pending Local Maven/MySQL Verification):** In-memory multimodal `TransportGraph`, streaming `GraphRepository`, `GraphBuilder`, `GraphValidator` (`O(max out-degree)` duplicate check + `O(V)` Union-Find), `GraphBuildReport`, and JUnit 5 tests.
- **Stage 5 & 6 (Code Implemented — Pending Local Maven/MySQL Verification):** Schedule-aware `TimeDependentDijkstra` (`com.routemind.algorithm`), multimodal `JourneyPlanner` & `JourneyPlanningService` (`com.routemind.planner`), 37 new JUnit 5 tests, and CLI entry point.
- **Stage 7 & 8 (Code Implemented — Pending Local Maven/MySQL Verification):** Java Swing desktop application (`com.routemind.gui`), Java2D interactive multimodal network visualization (`com.routemind.visualization`), route highlighting, and headless-safe JUnit 5 tests.
- **Stage 9 (Code & Deployment Packaging Implemented — Pending Local Maven/MySQL Verification):** End-to-end integration hardening (service-calendar and summary-vs-legs validation, clean `SwingWorker` shutdown lifecycle, credential-safe error sanitization), runnable uber-JAR packaging (`target/routemind.jar` via `maven-shade-plugin`), deployment scripts (`scripts/run-routemind.bat`, `scripts/setup-database.sql`, `config/application.properties.example`), end-to-end integration test suite (92 total `@Test` methods across 12 test classes), user guide, and final reports.
- **Future Enhancements:** Verified GTFS fare calculator integration across all modes, BCrypt user authentication UI, saved favourites UI, and search history UI.

---

## Setup Prerequisites

1. **Java Development Kit (JDK) 17** installed and configured on `PATH` (`JAVA_HOME`).
2. **Apache Maven 3.8+** installed and configured on `PATH` (or via Eclipse IDE's embedded Maven / m2e).
3. **MySQL Server 8.0+** running locally (required starting in Stage 2).
4. **Eclipse IDE for Java Developers** (import via *File → Import → Maven → Existing Maven Projects*).

### Database Configuration & Initialization (Stage 2)

1. Copy the template configuration file:
   ```bash
   cp src/main/resources/config/database.properties.example src/main/resources/config/database.properties
   ```
   *(Alternatively, place `database.properties` at `config/database.properties` or set environment variables `ROUTEMIND_DB_URL`, `ROUTEMIND_DB_USERNAME`, and `ROUTEMIND_DB_PASSWORD`.)*
2. Edit `database.properties` with your local MySQL 8 connection URL (`routemind_db`), username, and password. Files named `database.properties` are excluded in `.gitignore` so real credentials are never committed.
3. Initialize `routemind_db` either via MySQL CLI:
   ```bash
   mysql -u root -p < database/schema/schema.sql
   mysql -u root -p < database/schema/indexes.sql
   ```
   or programmatically via `DatabaseInitializer.initialize()`.
4. Run compilation and JUnit 5 tests:
   ```bash
   mvn clean test
   ```

### GTFS Dataset Preparation & Import Execution (Stage 3)

1. **Dataset Preparation:** Keep the original read-only GTFS ZIP archives inside `datasets/incoming/`:
   - `mtc-bus.zip` (MTC Bus)
   - `metro-india-metro.zip` (Chennai Metro — imported with `agency_id = 'cmrl'` filter only)
   - `suburban-rail-mrts.zip` (Chennai Suburban Railway & MRTS)
   - `metro-cmrl.zip` (retained for comparison only; **not** imported)
2. **Dry-Run Validation (No Database Writes):**
   ```bash
   mvn exec:java -Dexec.mainClass="com.routemind.importer.GTFSImporter" -Dexec.args="--dry-run"
   ```
3. **Full Database Import (Order: MTC → CMRL → SR):**
   ```bash
   mvn exec:java -Dexec.mainClass="com.routemind.importer.GTFSImporter" -Dexec.args="--import"
   ```
   Reports are written to `docs/import-reports/` and logs to `logs/routemind.log`.
4. **Recovery & Re-Import After Failure:**
   - Feeds are tracked in `gtfs_feeds.import_status` (`PENDING`, `PROCESSING`, `COMPLETED`, `FAILED`, `PARTIALLY_COMPLETED`).
   - Completed feeds are skipped automatically on re-runs. To explicitly reset and re-import a feed (e.g., `MTC`):
     ```bash
     mvn exec:java -Dexec.mainClass="com.routemind.importer.GTFSImporter" -Dexec.args="--import --reset=MTC"
     ```
5. **Known Dataset Limitations:**
   - MTC Bus and Suburban Rail/MRTS feeds do not include GTFS fare tables; fares are never fabricated.
   - `metro-india-metro.zip` includes 4 Sunday `frequencies.txt` headway rows and bundled MRTS (`sr`) rows (the latter are filtered out during `CMRL` import to prevent duplication with `suburban-rail-mrts.zip`).
   - GTFS Fares v2 (`fare_products.txt`, `fare_leg_rules.txt`, `fare_transfer_rules.txt`) is detected and logged, but only GTFS Fares v1 (`fare_attributes`, `fare_rules`) is persisted.

### Building, Packaging & Running

```bash
# 1. Compile and run all JUnit 5 tests (92 tests across 12 test classes)
mvn clean test

# 2. Build runnable JAR (target/routemind.jar)
mvn clean package

# 3. Launch RouteMind desktop application (recommended heap: -Xmx2g)
java -Xmx2g -jar target/routemind.jar
```

On Windows, you can also use the launcher script:
```bat
scripts\run-routemind.bat
```

Or run directly via Maven:
```bash
mvn exec:java
```

> **Verification Note:** All 114 Java source/test files, `pom.xml`, SQL scripts, and GTFS dry-run baselines have been statically audited. Local execution of `mvn clean test`, `mvn clean package`, MySQL 8 GTFS import (`scripts/setup-database.sql`), and interactive Swing launch is required on a machine with JDK 17, Maven 3.8+, and MySQL 8 installed.
