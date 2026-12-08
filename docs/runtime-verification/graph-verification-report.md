# RouteMind — Graph Construction Runtime Verification Report

**In-Memory / Unit Verification Status:** `PASS` (16/16 graph unit tests + 4/4 end-to-end tests passed in `mvn clean test`).  
**Production MySQL Graph Construction Status:** `BLOCKED` (MySQL 8 is not running and no live GTFS tables exist to load).

---

## 1. Unit & End-to-End Graph Verification Results (`mvn clean test`)

| Test Class | Tests | Passed | Failed | Skipped | Time | Verified Behaviors |
|---|---:|---:|---:|---:|---:|---|
| `TransportGraphTest` | 4 | 4 | 0 | 0 | `0.011 s` | Stop-PK identity, adjacency storage, zero-copy `forEachEdge()`, edge queries |
| `GraphBuilderTest` | 6 | 6 | 0 | 0 | `0.525 s` | Consecutive `RIDE` edges, broken-chain reset on missing stop (no artificial edges), GTFS transfer types `0..5`, forbidden `transfer_type=3` exclusion, distinct transfer metadata deduplication, classification preservation |
| `GraphValidatorTest` | 6 | 6 | 0 | 0 | `0.109 s` | `FULL` vs `LIGHTWEIGHT_PRODUCTION` validation, per-node `O(max out-degree)` duplicate detection, `O(V)` Union-Find connected components, invalid record reporting |
| `RouteMindEndToEndIntegrationTest` | 4 | 4 | 0 | 0 | `0.237 s` | Full 3-mode (MTC Bus + Chennai Metro + Suburban Rail) `GraphBuilder` → `GraphValidator` (`FULL` & `LIGHTWEIGHT_PRODUCTION`) pipeline |

---

## 2. Production MySQL Graph Statistics

**Not available — `BLOCKED`.** Fixture test statistics are intentionally NOT reported as production Chennai graph statistics.

| Metric | Production Value | Status |
|---|---|---|
| Actual node count | Not measured (MySQL unavailable) | `BLOCKED` |
| Ride-edge count | Not measured (MySQL unavailable) | `BLOCKED` |
| Official transfer count | Not measured (MySQL unavailable) | `BLOCKED` |
| Estimated walking count | Not measured (MySQL unavailable) | `BLOCKED` |
| Unverified connection count | Not measured (MySQL unavailable) | `BLOCKED` |
| Rejected record count | Not measured (MySQL unavailable) | `BLOCKED` |
| Disconnected components | Not measured (MySQL unavailable) | `BLOCKED` |
| Graph construction duration & heap usage | Not measured (MySQL unavailable) | `BLOCKED` |
