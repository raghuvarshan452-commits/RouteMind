# RouteMind — System Architecture (Refined Pre-Stage 2)

## 1. Architectural Vision

**RouteMind** is a desktop-first, layered Object-Oriented Java 17 application built on **Java Swing**, **MySQL 8 (JDBC)**, **Java2D**, and **GTFS**. It integrates Chennai's public transit ecosystem—**MTC Bus**, **Chennai Metro (CMRL)**, and **Chennai Suburban Railway & MRTS**—using a **schedule-aware multimodal transit network** powered by **time-dependent Dijkstra's algorithm**, verified GTFS fare rules, explicitly classified transfers, and dual Java2D route visualizations.

---

## 2. High-Level Layered Architecture

```mermaid
flowchart TD
    UI["Presentation Layer (com.routemind.gui)<br/>Java Swing Frames, Search/Results Panels,<br/>GeographicRouteMapPanel & SchematicJourneyPanel (Java2D)"]
    SVC["Service Layer (com.routemind.service)<br/>JourneyPlannerService, FareCalculator, AuthService,<br/>FavoritesService, HistoryService"]
    ALG["Routing & Graph Layer (com.routemind.graph & com.routemind.algorithm)<br/>TransportGraph, GraphBuilder, GraphValidator, GraphRepository (Stage 4)<br/>ScheduleAwareDijkstraRouter, CostStrategy (Planned)"]
    IMP["GTFS Ingestion Layer (com.routemind.importer)<br/>GtfsZipReader, GtfsFeedImporter, MetroFilterPolicy"]
    DAO["Data Access Layer (com.routemind.dao)<br/>StopDao, RouteDao, TripDao, StopTimeDao, CalendarDao,<br/>TransferDao, FareDao, ShapeDao, UserDao, FavoriteDao, HistoryDao"]
    DB["Database Infrastructure (com.routemind.database)<br/>DatabaseConfig, ConnectionManager"]
    MYSQL[("MySQL 8 Database<br/>Feed-Scoped GTFS + Transfers + Fares + App Tables")]
    GTFS[("GTFS ZIP Archives<br/>datasets/incoming/ (Read-Only)")]

    UI --> SVC
    SVC --> ALG
    SVC --> DAO
    ALG --> DAO
    IMP --> DAO
    IMP --> GTFS
    DAO --> DB
    DB --> MYSQL
```

---

## 3. Package Responsibilities

| Package | Architectural Layer | Core Responsibilities |
|---|---|---|
| `com.routemind` | Entry Point | `Main.java` application bootstrap, Swing Look & Feel setup, startup initialization. |
| `com.routemind.model` | Domain Model | Clean domain models: `FeedMetadata`, `Agency`, `Stop`, `Route`, `Trip`, `StopTime`, `ServiceCalendar`, `FrequencyRule`, `TransferConnection`, `TransferVerificationLevel`, `FareAttribute`, `FareRule`, `FareResult`, `FareStatus`, `ShapePoint`, `TransportMode`, `JourneyQuery`, `Journey`, `JourneyLeg`, `User`, `FavoriteJourney`, `SearchHistoryEntry`. |
| `com.routemind.database` | Persistence Infrastructure | Loads `config/application.properties`, manages JDBC connections (`ConnectionManager`), and verifies schema readiness. |
| `com.routemind.dao` | Data Access (DAO Pattern) | Pure JDBC (`PreparedStatement`, batch inserts, `try-with-resources`) queries and bulk ingestion across feed-scoped GTFS and application tables. |
| `com.routemind.importer` | ETL / GTFS Ingestion | Streams CSVs directly from read-only ZIP archives via Apache Commons CSV, handles missing optional GTFS files gracefully (`calendar_dates.txt`, `transfers.txt`, `fare_*.txt`, `frequencies.txt`), enforces `agency_id = 'cmrl'` filtering on `metro-india-metro.zip`, and batch-loads MySQL. |
| `com.routemind.algorithm` | Schedule-Aware Routing Engine | Resolves active services for a query date (`ServiceCalendarResolver`), indexes scheduled departures (`ScheduleIndex`), classifies transfers (`TransferClassifier`), and runs **time-dependent Dijkstra's algorithm** (`ScheduleAwareDijkstraRouter`) with pluggable `CostStrategy`. |
| `com.routemind.service` | Business Logic | Orchestrates journey planning (`JourneyPlannerService`), verified fare calculation (`FareCalculator`), BCrypt authentication (`AuthService`), favourites, and search history. |
| `com.routemind.gui` | Desktop UI (Java Swing & Java2D) | Modular Swing UI: `MainFrame`, `SearchPanel`, `ResultsPanel`, `JourneyDetailsPanel`, `GeographicRouteMapPanel`, `SchematicJourneyPanel`, `FavoritesPanel`, `HistoryPanel`, `LoginDialog`. All DB and routing operations execute off the EDT via `SwingWorker`. |
| `com.routemind.utils` | Cross-Cutting Utilities | Haversine distance (`GeoUtils`), GTFS extended-time parsing (`GtfsTimeUtils` supporting `>= 24:00:00`), BCrypt password hashing (`PasswordUtils`), input validation. |

---

## 4. Schedule-Aware Routing Architecture

Static edge travel times alone are **insufficient** for accurate fastest-journey computation because public transit services run on discrete timetables with varying headways, day-of-week calendars, and transfer waiting penalties.

### 4.1 Time-Dependent Dijkstra Design
1. **Query Context (`JourneyQuery`):** Every search specifies `originStopKey`, `destinationStopKey`, `serviceDate` (`LocalDate`), `departureTimeSeconds` (seconds since service midnight), `allowedModes` (`Set<TransportMode>`), `criterion` (`OptimizationCriterion`), and transfer policy flags.
2. **Active Service Resolution (`ServiceCalendarResolver`):**
   - Evaluates `service_calendars` (`monday..sunday` flags + `start_date`/`end_date`).
   - Applies `service_calendar_dates` overrides (`exception_type = 1` added, `2` removed) when present.
   - Expands `frequencies` headway rules (such as the 4 Sunday `SU` Metro headway rows in `metro-india-metro.zip`) into scheduled departures when active.
3. **Time-Indexed Departure Lookup (`ScheduleIndex`):**
   - For each boardable stop (`location_type = 0`), stores active scheduled departures sorted by `departure_secs` (supporting extended GTFS times `>= 86400` for post-midnight trips).
   - When relaxing an outgoing transit connection from stop `u` at arrival time `t_curr`:
     - **Same-trip continuation:** Zero waiting penalty; advance along `stop_sequence + 1` using actual `arrival_secs`.
     - **Boarding / Transferring to a new trip:** Binary-search the earliest active departure with `departure_secs >= t_curr + requiredTransferSecs`.
     - **Waiting Time:** `waitSecs = departure_secs - (t_curr + requiredTransferSecs)`.
     - **In-Vehicle Time:** `rideSecs = next_arrival_secs - departure_secs`.
     - **New Arrival Time:** `t_next = next_arrival_secs` (equivalently `t_curr + requiredTransferSecs + waitSecs + rideSecs`).
4. **Optimization Criteria (`CostStrategy`):**
   - **Fastest Journey (`FASTEST`):** Minimizes total elapsed arrival time (`waiting time + in-vehicle time + transfer duration`) using time-dependent relaxation.
   - **Shortest-Distance Journey (`SHORTEST_DISTANCE`):** Minimizes cumulative geographic distance (from GTFS `shapes.txt` segment distances or stop-to-stop Haversine distance) while still validating feasible scheduled connectivity for the chosen date/time.
   - **Cheapest Journey (`CHEAPEST_VERIFIED`):** Minimizes verified GTFS fare cost (see Section 5), using elapsed time as a tie-breaker.

---

## 5. Verified Fare Calculation Design

RouteMind strictly prohibits inventing, estimating, or assuming fares.

1. **Data Sources:** All fare calculations rely exclusively on verified GTFS `fare_attributes.txt` and `fare_rules.txt` imported into MySQL (currently available for **CMRL Metro** from `metro-india-metro.zip`; absent in `mtc-bus.zip` and `suburban-rail-mrts.zip`).
2. **Zone & Rule Matching (`FareCalculator`):**
   - Groups consecutive in-vehicle segments within the same agency/mode into a fareable leg.
   - Looks up matching `fare_rules` by `(feed_id, origin_zone_id, destination_zone_id)` (and `route_id` / `contains_id` where specified) and resolves `price` and `currency_type` from `fare_attributes`.
3. **Explicit Fare Verification Status (`FareStatus`):**
   - `VERIFIED_COMPLETE`: Every transit leg in the journey has a verified GTFS fare; total fare is exact.
   - `VERIFIED_PARTIAL`: One or more legs have verified GTFS fares (e.g., CMRL Metro), while other legs (e.g., MTC Bus or Suburban Rail) have no GTFS fare data. UI displays the verified subtotal plus an explicit notice of unpriced legs (e.g., `₹30 (Metro verified) + Bus fare unavailable`).
   - `UNAVAILABLE`: No leg has verified GTFS fare data. UI explicitly displays *Fare Not Available in GTFS*.
4. **Cheapest-Journey Behaviour:** Journeys with `VERIFIED_COMPLETE` fares are ranked by verified fare first. Journeys with `VERIFIED_PARTIAL` or `UNAVAILABLE` fares are never assigned synthetic ₹0 or guessed prices; they are clearly separated and labeled as having incomplete/unavailable fare data.

---

## 6. Transfer Validation & Classification

Geographical proximity alone is **never** treated as proof of an official transit interchange. Every transfer edge in the network carries an explicit `TransferVerificationLevel`:

| Level (`TransferVerificationLevel`) | Source / Rule | Duration Source | Routing & UI Policy |
|---|---|---|---|
| **`OFFICIAL_GTFS`** | Explicitly declared in GTFS `transfers.txt` (e.g., Alandur/Central Blue↔Green, Central/St. Thomas Mount Metro↔MRTS) or same `parent_station` (`location_type = 1`) with `pathways.txt`. | Verified `min_transfer_time` from GTFS (or station pathway default). | Always enabled; displayed with an **Official Interchange** badge. |
| **`ESTIMATED_WALKING`** | Computed via Haversine distance between distinct nearby stops within a conservative pedestrian radius (default `≤ 350 m`, e.g., bus stop adjacent to a Metro/Rail station). | Conservative walking estimate (`distance / 1.1 m/s` + boarding buffer). | Enabled for multimodal routing by default (user-toggleable); explicitly labeled **Estimated Walking Transfer (~X m)** — never labeled as an official interchange. |
| **`UNVERIFIED_POTENTIAL`** | Longer-range proximity candidates (`350 m < distance ≤ 600 m`) or stops separated by major roads/tracks where pedestrian connectivity is not confirmed in GTFS. | Conservative walking estimate with higher penalty weight. | **Opt-in only** (disabled by default); prominently flagged as **Unverified Potential Connection** in both details and map views. |

---

## 7. Dual Graphical Route Visualization (Java2D)

RouteMind provides two complementary Java2D views inside the Swing GUI so passengers can inspect both spatial geography and step-by-step transit structure:

### 7.1 Geographic Route Visualization (`GeographicRouteMapPanel`)
- **Data Inputs:** GTFS `stops.txt` (`stop_lat`, `stop_lon`) and `shapes.txt` (`shape_pt_lat`, `shape_pt_lon`, ordered by `shape_pt_sequence`).
- **Rendering Capabilities:**
  - Projects geographic coordinates onto the 2D canvas with aspect-ratio-preserving bounding-box scaling, padding, pan, and zoom controls.
  - Draws route polylines using official GTFS `route_color` hex codes for Metro (`#1565C0` Blue, `#2E9D4F` Green, `#E2B100` Yellow) and distinct high-contrast strokes for MTC Bus and Suburban/MRTS.
  - Renders transfer segments as dashed lines color-coded by `TransferVerificationLevel` (Official vs. Estimated Walking vs. Unverified).
  - Plots origin, destination, intermediate stops, and transfer hubs with anti-aliased markers, legends, and interactive stop tooltips.

### 7.2 Schematic Journey Visualization (`SchematicJourneyPanel`)
- **Data Inputs:** Ordered `Journey` and `JourneyLeg` domain objects (independent of raw map distortion).
- **Rendering Capabilities:**
  - Draws a clean horizontal/vertical transit-diagram timeline showing every leg's boarding stop, intermediate stop count, alighting stop, route identifier, and `TransportMode` icon/badge.
  - Displays exact scheduled departure time, arrival time, in-vehicle duration, and waiting time at each boarding point.
  - Highlights transfer nodes with transfer duration and verification badge (`Official Interchange` / `Estimated Walk` / `Unverified Connection`).
  - Annotates each leg with verified INR fare or an explicit `Fare Unavailable` indicator.

---

## 8. Database Design Preparation (MySQL 8 Schema Blueprint for Stage 2)

To prevent cross-feed key collisions and sustain high-volume GTFS queries (especially `mtc-bus.zip`'s `1.49M` `stop_times` rows and `562K` `shapes` rows), the Stage 2 MySQL 8 schema will follow these principles:

1. **Feed-Scoped Composite Identifiers:** All GTFS tables include `feed_id VARCHAR(32)` (`MTC`, `CMRL`, `SR`) as part of their primary keys and foreign keys, preventing ID collisions across agencies.
2. **Multi-Agency & Multi-Mode Support:**
   - `gtfs_feeds` tracks feed version, publisher, validity dates, and ingestion timestamp.
   - `agencies` (`PK: (feed_id, agency_id)`) stores multiple agencies cleanly.
   - `routes` (`PK: (feed_id, route_id)`) maps GTFS `route_type` (`1`, `2`, `3`) to normalized `transport_mode` (`CHENNAI_METRO`, `SUBURBAN_MRTS`, `MTC_BUS`) and stores optional `route_color`/`route_text_color`.
3. **Service Calendars & Optional Exceptions/Frequencies:**
   - `service_calendars` (`PK: (feed_id, service_id)`) stores weekday flags and `start_date`/`end_date`.
   - `service_calendar_dates` (`PK: (feed_id, service_id, service_date)`) supports optional `calendar_dates.txt` exceptions.
   - `frequencies` (`PK: (feed_id, trip_id, start_secs)`) supports optional `frequencies.txt` headway schedules.
4. **Extended GTFS Times Beyond `24:00:00`:**
   - `stop_times` stores `arrival_secs INT NOT NULL` and `departure_secs INT NOT NULL` (seconds since service midnight, e.g., `24:15:00` → `87300`), alongside `arrival_time_raw VARCHAR(8)` and `departure_time_raw VARCHAR(8)` for exact display/auditability.
5. **High-Volume `stop_times` & `shapes` Optimization:**
   - `stop_times` (`PK: (feed_id, trip_id, stop_sequence)`) includes secondary composite index `idx_stoptimes_stop_dep (feed_id, stop_id, departure_secs)` for fast schedule-aware departure queries.
   - `shapes` (`PK: (feed_id, shape_id, shape_pt_sequence)`) supports rapid polyline retrieval per trip for `GeographicRouteMapPanel`.
   - Bulk ingestion uses streaming `commons-csv`, JDBC batching (`batchSize = 2,000–5,000`), `rewriteBatchedStatements=true`, and single-transaction commits per feed table.
6. **Verified Fares & Classified Transfers:**
   - `fare_attributes` (`PK: (feed_id, fare_id)`) and `fare_rules` (`origin_id`, `destination_id`, `route_id`, indexed on `(feed_id, origin_id, destination_id)`) store verified GTFS fares.
   - `transfers` stores both imported `OFFICIAL_GTFS` connections and precomputed `ESTIMATED_WALKING` / `UNVERIFIED_POTENTIAL` cross-feed connections with `verification_level`, `min_transfer_time_secs`, and `distance_meters`.
7. **User & Application Persistence:**
   - `users` (BCrypt password hash), `favorite_journeys` (feed-scoped origin/destination keys + label), and `search_history` (query parameters, criterion, timestamp).

---

## 9. Non-Functional Requirements & Design Constraints

- **Zero Synthetic Transit Data:** Original ZIP archives in `datasets/incoming/` are read-only; no fake stops, routes, schedules, or fares are ever created.
- **UI Responsiveness:** All JDBC queries, GTFS imports, and time-dependent Dijkstra searches run on background `SwingWorker` threads to keep the Swing EDT responsive.
- **IDE & Build Portability:** Standard Maven Java 17 project structure, fully compatible with Eclipse IDE (*Import → Existing Maven Projects*).
