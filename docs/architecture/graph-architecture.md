# RouteMind — Multimodal Transport Network Graph Architecture (Stage 4)

## 1. Purpose & Scope

The `com.routemind.graph` subsystem builds an in-memory, directed, schedule-preserving multimodal transport network graph from verified GTFS records stored in `routemind_db` (MySQL 8). It models:
- **MTC Bus** (`MTC_BUS`)
- **Chennai Metro** (`CHENNAI_METRO`)
- **Chennai Suburban Railway & MRTS** (`SUBURBAN_RAIL`, `MRTS`)
- **Verified and classified inter-system transfer connections**

> **Scope Boundary:** Stage 4 constructs and validates the transport graph structure only. Routing algorithms (Dijkstra, A*, journey planning, fare optimization) and Swing/Java2D UI components are intentionally excluded until later stages.

---

## 2. Data Flow from MySQL to `TransportGraph`

```mermaid
flowchart LR
    MYSQL[("MySQL 8 (routemind_db)<br/>Active COMPLETED Feeds Only")] --> REPO["GraphRepository<br/>Single-Query Loads + Streaming stop_times<br/>(fetchSize = Integer.MIN_VALUE)"]
    REPO --> BUILD["GraphBuilder<br/>Consecutive RIDE Edges +<br/>Official/Classified Transfers"]
    BUILD --> GRAPH["TransportGraph<br/>Map&lt;Long, GraphNode&gt;<br/>Map&lt;Long, List&lt;GraphEdge&gt;&gt;"]
    GRAPH --> VAL["GraphValidator<br/>Integrity Checks &<br/>Weakly Connected Components"]
    VAL --> REP["GraphBuildReport<br/>docs/graph-reports/graph-build-report.md"]
```

---

## 3. Graph Node Structure & Feed Separation

- **Unique Identity:** Every `GraphNode` represents exactly one row in `stops` and is uniquely keyed by `stops.stop_pk` (`equals()` and `hashCode()` use `stopPk` exclusively).
- **Strict Feed Separation:** Stops from different feeds (`MTC`, `CMRL`, `SR`) are **never** merged simply because their `stop_name`, `gtfs_stop_id`, or coordinates match. Each node retains `feedId`, `gtfsStopId`, `locationType`, and `parentStationGtfsId`.
- **Station & Platform Handling:** Parent stations (`location_type = 1`) and child platforms (`location_type = 0`) are preserved as distinct records; `GraphBuilder` does **not** automatically link every child platform to every other platform without an explicit transfer record.

---

## 4. Ride-Edge Construction (`EdgeType.RIDE`)

1. `GraphRepository.streamOrderedStopTimes(...)` streams `stop_times` joined with `trips`, `routes`, and active `COMPLETED` `gtfs_feeds`, ordered by `(st.trip_pk ASC, st.stop_sequence ASC)` using MySQL Connector/J streaming (`setFetchSize(Integer.MIN_VALUE)`), avoiding N+1 queries and avoiding buffering ~1.49M rows in heap.
2. For each trip, `GraphBuilder` connects **only consecutive stops** `(stop_i -> stop_{i+1})`:
   - Preserves `tripPk`, `routePk`, `feedId`, `transportMode`, `departureSeconds`, and `arrivalSeconds` (including extended GTFS times `>= 24:00:00`, e.g., `25:15:00` = `90900`).
   - Computes `travelTimeSeconds = next_stop_arrival_secs - current_stop_departure_secs`. Negative travel times are rejected and logged in `GraphBuildReport`.
   - **Broken-Chain Safety:** If a `stop_time` references a missing `stop_pk` or produces an invalid negative travel time, the trip's `previous` stop reference is immediately reset (`null`) so `GraphBuilder` **never** bridges an edge across a missing or invalid intermediate stop.
   - Computes `distanceMeters` via `GeoUtils.haversineMeters(...)`.
3. **Preserves Schedule Granularity:** Multiple trips operating between the same stop pair produce distinct `RIDE` edges; scheduled services are never collapsed into a single static edge.
4. Trips with fewer than two valid stop-time records are skipped cleanly and counted in `GraphBuildReport`.

---

## 5. Transfer-Edge Construction

Transfer edges are built strictly from database records—**never** invented from raw geographic proximity:

1. **Official GTFS `transfers` Table (`EdgeType.OFFICIAL_TRANSFER`):**
   - Preserves directional `from_stop_pk -> to_stop_pk`, `transfer_type`, `min_transfer_time_secs`, and optional route/trip restrictions (`from_route_pk`, `to_route_pk`, `from_trip_pk`, `to_trip_pk`).
   - Respects GTFS `transfer_type` semantics:
     - `0` (Recommended), `1` (Timed), `2` (Minimum time required), `4` (In-seat transfer), `5` (In-seat transfer not allowed) are preserved verbatim with their restriction metadata for Stage 5 routing.
     - `3` (Transfer not possible / forbidden) **never** produces a navigable edge.
     - Any value outside `0..5` is rejected and logged.
2. **`interchange_connections` Table:**
   - `OFFICIAL_GTFS` → `EdgeType.OFFICIAL_TRANSFER`
   - `ESTIMATED_WALKING` → `EdgeType.ESTIMATED_WALKING`
   - `UNVERIFIED_POTENTIAL` → `EdgeType.UNVERIFIED_POTENTIAL`
   - Verification classifications are never promoted silently, and structural deduplication prevents duplicate identical edges.

---

## 6. Validation, Memory & Known Limitations

- **Validation (`GraphValidator`):** Iterates node-by-node over outgoing adjacency lists without copying the full edge collection, using:
  - **Per-Node Reusable Duplicate Detection (`ValidationMode.FULL`):** Clears a single local `Set<String>` after each origin node (`O(max out-degree)` memory instead of `O(E)`) while preserving 100% exact duplicate detection.
  - **Configurable `ValidationMode.LIGHTWEIGHT_PRODUCTION`:** Explicitly disables duplicate key hashing for peak production throughput and records `duplicateDetectionPerformed = false` transparently in `ValidationReport`.
  - **`O(V)` Disjoint-Set Union (Union-Find):** Computes weakly connected components (~16 KB for 4,000 stops) without allocating a duplicate undirected adjacency list.
  - **Transfer Deduplication Key (`GraphEdge.structuralKey()`):** Preserves `feedId`, `transferType`, `minimumTransferSeconds`, `from/toRoutePk`, and `from/toTripPk` so distinct transfer rules on identical stop pairs are never collapsed.
  - **Invalid Record Accounting (`GraphBuildReport`):** Tracks exact `totalInvalidRecords` separately from the 500-entry stored description cap, reporting total rejected records, stored descriptions, and omitted count.
- **Scalability Note:** With ~1.49M MTC `stop_times` rows, `TransportGraph` stores ~1.44M `RIDE` edges in memory (~150–300 MB heap depending on JVM compressed OOPs). Run with `-Xmx1g` or `-Xmx2g` when building the full Chennai graph from MySQL.
- **Limitation:** Because `interchange_connections` is populated only by explicit verified/curated data (not invented during graph build), distinct agency networks (`MTC`, `CMRL`, `SR`) will appear as separate weakly connected components until cross-feed interchange connections are explicitly loaded.
