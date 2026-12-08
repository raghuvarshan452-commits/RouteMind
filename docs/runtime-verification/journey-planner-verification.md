# RouteMind — Routing Algorithm & Journey Planner Verification Report

**Deterministic Unit & End-to-End Suite Status:** `PASS` (39/39 routing, planner, and end-to-end tests executed and passed in `mvn clean test`).  
**Live Chennai MySQL Journey Verification Status:** `BLOCKED` (MySQL 8 server is unavailable; no live Chennai schedules loaded).

---

## 1. Bug Discovered and Fixed During Runtime Verification

During real JUnit 5 execution of `TimeDependentDijkstraTest.test19_InSeatTransferPreservesVehicleContinuationZeroTransferAndZeroWalking`:
- **Root Cause:** `TimeDependentDijkstra.StateKey` previously used `(stopPk, transfersUsed, onVehicle)`. When a `0s` in-seat transfer (`transfer_type=4`) transitioned from `stop 2 -> stop 2`, its `StateKey` collided with the arriving ride state `(2, 0, true)` at identical priority score, causing dominance pruning to discard the in-seat continuation.
- **Fix Applied:** Extended `StateKey` to `(stopPk, transfersUsed, onVehicle, pendingInSeatTransfer)` in `src/main/java/com/routemind/algorithm/TimeDependentDijkstra.java`.
- **Verification:** Re-ran `mvn clean test` — `TimeDependentDijkstraTest` passed **19/19** (0 failures).

Also fixed during runtime verification:
- Restored the `"valid consecutive stop sequence"` diagnostic substring in `JourneyValidationService.java` so `JourneyPlannerTest.test21` passes **16/16**.
- Updated `RouteMindEndToEndIntegrationTest` to use `TransportMode.MTC_BUS` / `TransportMode.CHENNAI_METRO`, `new GraphBuilder(null)`, `RouteHighlighter.hasActiveHighlight()`, and cross-feed `InterchangeRow` (`OFFICIAL_GTFS`), passing **4/4**.

---

## 2. Executed Test Coverage Summary (`mvn clean test`)

| Test Class | Tests | Passed | Failed | Skipped | Elapsed | Scenarios Verified |
|---|---:|---:|---:|---:|---:|---|
| `TimeDependentDijkstraTest` | 19 | 19 | 0 | 0 | `0.229 s` | Direct bus/metro/rail/MRTS, multimodal transfers, earliest arrival, scheduled wait, missed departure, previous service day (`00:30` catching `24:35`), midnight crossing, extended GTFS times, `exact_times=1`, `exact_times=0` window bounds, forbidden transfer (`3`), timed transfer (`1`), in-seat transfer (`4`), min transfer time, max transfers, walking distance limit & `NaN` rejection, unreachable destination, source == destination |
| `JourneyPlannerTest` | 16 | 16 | 0 | 0 | `0.045 s` | Request validation, mode filters, journey reconstruction, chronology, summary totals (travel/wait/walk/transfers), rankings (`FASTEST`, `FEWEST_TRANSFERS`, `LEAST_WALKING`), heuristic alternative labels, duplicate signature elimination, `JourneyValidationService` rejection of invalid paths/flags/walk limits |
| `RouteMindEndToEndIntegrationTest` | 4 | 4 | 0 | 0 | `0.237 s` | Full 3-mode pipeline (Bus → Metro → Rail), calendar-date rejection, tampered summary mismatch detection, Sunday frequency-based Metro leg |

---

## 3. Real Chennai Database Journey Examples

**None generated — `BLOCKED`.** No live MySQL 8 Chennai GTFS database is available in this environment, so no real database journey itineraries were generated or fabricated.
