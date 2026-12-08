# RouteMind — Java2D Transport Network Visualization Architecture (Stage 8)

## 1. Overview

`com.routemind.visualization` renders the live in-memory `TransportGraph` using pure **Java2D (`Graphics2D`)** with zero external or paid mapping APIs.

> **Important Distinction:** When valid WGS84 coordinates exist, `GraphLayoutEngine` projects stops using an aspect-ratio-preserving equirectangular geographic-style layout (with a deterministic circular fallback for missing/zero coordinates). This is a **geographic-style transit network visualization**, not a street map.

---

## 2. Performance Architecture (Large Chennai Networks)

1. **Zero Layout Work in `paintComponent()`:** `GraphLayoutEngine.computeLayout(TransportGraph)` runs asynchronously inside a `SwingWorker` and caches `Map<Long, VisualizationNode>` world coordinates (`[0..1000] x [0..1000]`).
2. **Visual Edge Deduplication:** `GraphLayoutEngine` aggregates repeated scheduled trips between the same directed `(fromStopPk, toStopPk, edgeType, transportMode, verificationLevel)` into a single `VisualizationEdge` with `serviceCount`, preserving distinct verification classifications without merging them.
3. **Uniform 2D Spatial Grid Hit Testing (`GraphInteractionHandler`):** Indexes positioned nodes once after layout completion (outside `paintComponent()`) into `25.0`-unit world cells for `O(1)` average mouse-hover and click hit testing on 5,000+ stop networks.
4. **Viewport Frustum Culling:** `GraphRenderer` skips off-screen edges and nodes before issuing `Graphics2D` draw calls.
5. **Mode & Transfer Filtering:** Users can toggle MTC Bus, Chennai Metro, Suburban Rail, MRTS, Official Transfers, Estimated Walking, and Unverified Potential connections independently.

---

## 3. Interaction & Journey Highlighting

- **Controls (`GraphInteractionHandler`):** Cursor-anchored mouse-wheel zoom (`0.2x`–`25x`), drag panning, hover tooltips, click node selection, Reset View, Fit to Screen, and Clear Highlight.
- **Stop Inspector:** Displays actual `GraphNode` metadata (`stopName`, `gtfsStopId`, `stopPk`, `feedId`, `transportMode`, `latitude`, `longitude`) with **Set as Source** and **Set as Destination** buttons wired directly to `JourneyPlannerPanel`.
- **Strict Real-Edge Route Highlighting (`RouteHighlighter` & `GraphRenderer`):** Traces **only** existing consecutive `RIDE` edges of each `JourneyLeg`'s `tripPk` and verified transfer edges in `TransportGraph`—never fabricating a direct segment when edges are missing or incomplete (recording explicit inconsistencies instead). Preserves exact transfer classification colors (`OFFICIAL_TRANSFER` teal, `ESTIMATED_WALKING` orange, `UNVERIFIED_POTENTIAL` red) matching the legend, dims unrelated network edges to `22%` opacity, and renders numbered sequence badges (`1..N`) on stops along the selected journey.
