# RouteMind — Time-Dependent Dijkstra Algorithm Architecture (Stage 5)

## 1. Overview

`com.routemind.algorithm.TimeDependentDijkstra` computes schedule-aware, earliest-arrival multimodal journeys over the in-memory `TransportGraph` and immutable, thread-safe `ScheduleContext`.

Unlike static shortest-path routing, every `RIDE` edge is evaluated against actual GTFS departure/arrival timetables, service calendars, calendar-date exceptions, frequency rules, transfer rules, and extended post-midnight times (`>= 24:00:00`).

---

## 2. Core Data Structures & State Dominance

- **Priority Queue (`PriorityQueue<JourneyLabel>`):** Pops the next lowest-cost `JourneyState` ordered by `(priorityScoreSeconds, arrivalSeconds, transfersUsed)`.
- **State Dominance Key (`StateKey(stopPk, transfersUsed, onVehicle)`):** Tracks the best known score per `(stopPk, transfersUsed, onVehicle)` tuple so states with fewer transfers are never prematurely pruned by a faster state that already exhausted `maxTransfers`.
- **Predecessor Chain (`JourneyLabel`):** Records `(state, previous, edgeUsed, boardingSeconds, alightingSeconds, waitingSeconds, frequencyBased)` for exact segment reconstruction.
- **Thread Safety:** Both `TransportGraph` (read-only after build) and `ScheduleContext` (`Map.copyOf` + `ConcurrentHashMap` service-date cache) are safe for concurrent read queries from future Swing `SwingWorker` threads.

---

## 3. Schedule, Calendar & Frequency Processing

1. **Service Calendars (`ScheduleContext.isTripOperatingOnDate`):**
   - Checks `calendar_dates` exceptions first (`exception_type = 1` added → active; `2` removed → inactive).
   - Falls back to `service_calendars` weekday flags (`Mon..Sun`) and `[start_date, end_date]` bounds.
   - Results are cached per `(feedId, serviceId, LocalDate)` in a `ConcurrentHashMap` (zero per-edge DB queries).
2. **Scheduled Departures (`stop_times`) & Previous Service-Day Support:**
   - Catchable iff `edge.departureSeconds >= readyTime`. Missed departures are rejected.
   - Supports GTFS extended times (`25:15:00` = `90900`, `26:30:00` = `95400`) anchored to `LocalDate serviceDate`.
   - **Previous Service-Day Lookback (Near-Midnight Queries):** When `readyTime < 06:00:00`, trips extending beyond `24:00:00` are also evaluated against `serviceDate.minusDays(1)` (honoring the previous day's weekday calendar and `calendar_dates` exceptions) and projected cleanly into `serviceDate` wall-clock seconds (`-86400s`), avoiding duplicate evaluations.
3. **Frequency-Based Services (`frequencies`):**
   - Shifts the trip's frequency window by `edgeOffset = edge.departureSeconds - tripFirstDepartureSeconds`.
   - **`exact_times = 1`:** Computes the earliest exact scheduled departure `winStart + ceil((readyTime - winStart) / headway) * headway` in `O(1)` time (`frequencyBased = false`).
   - **`exact_times = 0` (Documented Assumption):** Not treated as an exact timetable. Uses the uniform-arrival expected wait model: `expectedWait = headway / 2` when boarding a new frequency-based vehicle (`0` wait for same-trip continuation), **strictly rejecting any calculated boarding time exceeding `winEnd`**, and flags every affected segment with `frequencyBased = true`.

---

## 4. Transfer Semantics & Restrictions

- **`transfer_type = 3` (Forbidden):** Strictly blocked; never traversed.
- **`min_transfer_time_secs`:** Added to arrival time before the passenger is eligible to board the next vehicle.
- **`fromRoutePk` / `fromTripPk` / `toRoutePk` / `toTripPk`:** Enforced against `curr.activeRoutePk`/`curr.activeTripPk` on entry and against the next boarded `RIDE` edge on exit.
- **`transfer_type = 4` (In-Seat Transfer):** Allowed only when the passenger is already onboard a vehicle and GTFS transfer metadata specifies trip/route continuation. Preserves vehicle continuation so the subsequent trip is **not** counted as a passenger transfer and adds **zero** walking time or distance.
- **Consistent Walking Distance Enforcement:** `maxWalkingDistanceMeters` is enforced consistently across **all** non-in-seat transfers (`OFFICIAL_TRANSFER`, `ESTIMATED_WALKING`, and `UNVERIFIED_POTENTIAL`). Any transfer edge with non-finite (`NaN`/`Infinity`) or negative distance is rejected so limits can never be bypassed.

---

## 5. Known Limitations

- **High-Degree Bus Hubs:** In dense MTC bus hubs with many trips per stop, per-edge scanning is linear in out-degree; sorting outgoing `RIDE` edges by `departureSeconds` with binary search is a planned optimization if local profiling on the full 1.49M-row MTC dataset warrants it.
- **Previous-Day Lookback Window:** Lookback to `serviceDate.minusDays(1)` is scoped to queries before `06:00:00` (`21600s`) and trips extending past `24:00:00`.
