# RouteMind — Multimodal Journey Planner Architecture (Stage 6)

## 1. Overview

`com.routemind.planner` provides the business-logic layer over Stage 5's `TimeDependentDijkstra`, translating passenger `JourneyRequest`s into validated, consolidated, ranked multimodal `JourneyOption`s across **MTC Bus**, **Chennai Metro**, **Chennai Suburban Railway**, and **MRTS**.

```mermaid
flowchart LR
    CLI["JourneyPlanner (Facade / CLI)"] --> SVC["JourneyPlanningService"]
    SVC --> DIJ["TimeDependentDijkstra (Stage 5)"]
    SVC --> TRF["TransferPlanningService"]
    SVC --> VAL["JourneyValidationService"]
    SVC --> RNK["JourneyRanking<br/>FASTEST | FEWEST_TRANSFERS | LEAST_WALKING"]
```

---

## 2. Planning Pipeline (`JourneyPlanningService`)

1. **Request Validation (`JourneyRequest`):** Validates positive stop IDs, non-null date, non-negative departure seconds, non-empty mode set, non-negative transfer/walking limits, and `1..5` requested alternatives.
2. **Stop Existence Check:** Verifies both source and destination `stop_pk` exist in `TransportGraph`.
3. **Transport Mode Filtering (`TransportModeFilter`):** Supports `BUS_ONLY`, `METRO_ONLY`, `SUBURBAN_ONLY`, `MRTS_ONLY`, `BUS_METRO`, `BUS_RAIL`, `METRO_RAIL`, and `ALL_MODES` across every vehicle leg.
4. **Alternative Generation (Up to 3 Distinct Options):**
   - **Fastest (Earliest Arrival):** Exact earliest arrival (`transferPenalty = 0`, `walkingWeightMultiplier = 1.0`).
   - **Fewer Transfers (Heuristic):** Weighted Dijkstra heuristic penalizing vehicle changes (`transferPenalty = 1200s`) — explicitly labeled as a heuristic alternative rather than mathematically Pareto-optimal.
   - **Less Walking (Heuristic):** Weighted Dijkstra heuristic penalizing walking duration (`walkingWeightMultiplier = 4.0`) — explicitly labeled as a heuristic alternative.
   - **Duplicate Elimination:** Deduplicates candidates by canonical `routeSignature` (`mode + routePk + boardingStop + alightingStop` and transfer legs) so minor variations of the same itinerary are never repeated. If fewer distinct options exist, fewer options are returned—never fabricated.
5. **Leg Consolidation (`JourneyLeg`):** Merges consecutive `RIDE` hops on the same `tripPk` into a single passenger-facing vehicle leg with stop count, route name/number, trip ID, boarding/alighting stops, wait time, and `frequencyBased` indicator, while keeping walking/transfer legs separate with explicit verification labels.
6. **Validation (`JourneyValidationService`):** Verifies valid consecutive trip stop sequences against `TransportGraph`, boarding/arrival chronology, leg continuity, mode filter compliance, consistent walking distance limits across all non-in-seat transfers (rejecting non-finite/negative distances), transfer limits, absence of forbidden transfers, and accurate `frequencyBased` flagging before returning any option.
7. **Ranking (`JourneyRanking`):** Orders validated alternatives by `FASTEST`, `FEWEST_TRANSFERS`, or `LEAST_WALKING`.

---

## 3. Fares & Scope Policy

- Stage 6 does **not** fabricate or estimate fares. `JourneySummary.getFareStatusNote()` explicitly states that verified GTFS fare integration is deferred to a later stage.
- No Swing GUI, Java2D visualization, authentication, or real-time GPS features are included in Stage 6.
