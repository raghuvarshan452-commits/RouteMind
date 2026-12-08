# RouteMind — Performance & Optimization Report (Stage 9)

**Measurement Status:** Architectural and algorithmic optimizations below are implemented in code. **Live runtime benchmarks (graph build seconds, heap MB, Dijkstra latency ms, Java2D FPS) have NOT been measured in this environment** because JDK 17, Maven, and MySQL 8 are not installed on `PATH`. No synthetic timings are reported.

---

## 1. Implemented Optimizations by Layer

### A. GTFS Import Layer (Stage 3)
- **Streaming CSV Parsing:** `GTFSCSVReader` streams `stop_times.txt` (1,488,562 rows in `mtc-bus.zip`) row-by-row via Apache Commons CSV without loading full files into memory.
- **Uniform JDBC Batch Insertion:** All 11 GTFS processors (`AgencyProcessor`, `StopProcessor`, `RouteProcessor`, `CalendarProcessor`, `CalendarDateProcessor`, `TripProcessor`, `StopTimeProcessor`, `FrequencyProcessor`, `ShapeProcessor`, `TransferProcessor`, `FareProcessor`) use `PreparedStatement.addBatch()` + `executeBatch()` with `rewriteBatchedStatements=true` in the JDBC URL.

### B. Graph Construction & Validation Layer (Stage 4)
- **MySQL ResultSet Streaming:** `GraphRepository.streamOrderedStopTimes(...)` uses `ResultSet.TYPE_FORWARD_ONLY`, `CONCUR_READ_ONLY`, and `setFetchSize(Integer.MIN_VALUE)` so Connector/J streams ~1.5M rows incrementally instead of buffering the entire result set on the heap.
- **Zero-Copy Edge Traversal:** `TransportGraph.forEachEdge(Consumer<GraphEdge>)` iterates adjacency lists in place without allocating an intermediate `List<GraphEdge>`.
- **Memory-Bounded Validation:** `GraphValidator` uses a reusable per-node `HashSet<String>` (`O(max out-degree)` memory instead of `O(E)` global memory) in `ValidationMode.FULL`, provides `ValidationMode.LIGHTWEIGHT_PRODUCTION` (used by `RouteMindApplication` at startup), and computes connected components via `O(V)` Union-Find without constructing a second undirected adjacency graph.

### C. Routing & Schedule Layer (Stages 5 & 6)
- **Zero N+1 Database Queries:** `ScheduleContext.fromDatabase(...)` loads all calendars, exceptions, trip first-departures, frequencies, and route display metadata in **5 bulk SQL queries** once per graph load.
- **Thread-Safe Calendar Cache:** `ScheduleContext` caches `(feedId|serviceId|date) -> boolean` evaluations in a `ConcurrentHashMap` to avoid repeated calendar/exception lookups during Dijkstra relaxations.
- **Bounded Label Pruning:** `TimeDependentDijkstra` prunes dominated labels by arrival time, transfer count, walking distance, and `AlgorithmConfig` limits.

### D. Swing GUI & Java2D Visualization Layer (Stages 7 & 8)
- **Non-Blocking EDT:** Database bootstrap (`RouteMindApplication`), journey search (`JourneyPlannerPanel`), and layout computation (`TransportGraphPanel`) execute on background `SwingWorker` threads with monotonic generation tokens to cancel and discard stale work.
- **Viewport Culling & Edge Aggregation:** `GraphLayoutEngine` aggregates parallel edges per directed stop pair and `GraphRenderer` culls off-screen nodes/edges outside the visible viewport bounds.
- **Spatial Grid Hit Testing:** `GraphInteractionHandler` indexes nodes into a uniform 2D grid for fast hover/click lookup without linear scans over thousands of stops.

---

## 2. Recommended Runtime Tuning

- Launch the desktop application with `-Xmx2g` (configured in `scripts/run-routemind.bat`) to comfortably hold the full Chennai multimodal graph (~4,279 stops, ~1.5M `stop_times`-derived edges) plus Java2D buffers.
- Ensure `database/schema/indexes.sql` has been applied before running `GraphRepository` or `ScheduleContext.fromDatabase(...)`.
