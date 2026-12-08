package com.routemind.visualization;

import com.routemind.algorithm.ScheduleContext;
import com.routemind.graph.EdgeType;
import com.routemind.graph.GraphEdge;
import com.routemind.graph.GraphNode;
import com.routemind.graph.TransportGraph;
import com.routemind.model.TransportMode;
import com.routemind.planner.JourneyLeg;
import com.routemind.planner.JourneyOption;
import com.routemind.planner.JourneyRequest;
import com.routemind.planner.JourneyResponse;
import com.routemind.planner.JourneySummary;
import com.routemind.planner.service.JourneyPlanningService;
import com.routemind.visualization.model.VisualizationConfig;
import com.routemind.visualization.model.VisualizationNode;
import org.junit.jupiter.api.Test;

import java.awt.Graphics2D;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Headless-safe JUnit 5 tests for Stage 8 Java2D Visualization (scenarios 9–20):
 * deterministic layout, missing-coordinate fallback, zoom/pan transforms,
 * hit testing, edge classification, route highlighting, mode filtering,
 * empty graph rendering, large graph rendering performance, and highlight clearing.
 */
class VisualizationTest {

    @Test
    void test09_To_11_DeterministicGeographicLayoutAndMissingCoordinateFallback() {
        TransportGraph g = new TransportGraph();
        g.addNode(new GraphNode(1L, 1L, "S1", "Central", 13.0819, 80.2728, TransportMode.CHENNAI_METRO));
        g.addNode(new GraphNode(2L, 1L, "S2", "Airport", 12.9807, 80.1639, TransportMode.CHENNAI_METRO));
        // Node with missing/zero coordinates triggers deterministic fallback
        g.addNode(new GraphNode(3L, 1L, "S3", "Fallback Stop", 0.0, 0.0, TransportMode.MTC_BUS));

        GraphLayoutEngine engine = new GraphLayoutEngine();
        GraphLayoutEngine.LayoutResult run1 = engine.computeLayout(g);
        GraphLayoutEngine.LayoutResult run2 = engine.computeLayout(g);

        assertEquals(3, run1.getNodesByStopPk().size());
        VisualizationNode n1a = run1.getNodesByStopPk().get(1L);
        VisualizationNode n1b = run2.getNodesByStopPk().get(1L);
        assertTrue(n1a.isGeographicProjection());
        assertEquals(n1a.getX(), n1b.getX(), 1e-9, "Layout must be deterministic across runs.");
        assertEquals(n1a.getY(), n1b.getY(), 1e-9);

        VisualizationNode fallback = run1.getNodesByStopPk().get(3L);
        assertFalse(fallback.isGeographicProjection(), "Zero-coordinate stop must use fallback layout.");
        assertTrue(Double.isFinite(fallback.getX()) && Double.isFinite(fallback.getY()));
    }

    @Test
    void test12_To_14_ZoomPanTransformsAndNodeHitTesting() {
        TransportGraph g = new TransportGraph();
        g.addNode(new GraphNode(1L, 1L, "S1", "Alandur", 13.0042, 80.2015, TransportMode.CHENNAI_METRO));
        GraphLayoutEngine.LayoutResult layout = new GraphLayoutEngine().computeLayout(g);
        VisualizationNode node = layout.getNodesByStopPk().get(1L);

        GraphInteractionHandler handler = new GraphInteractionHandler();
        handler.panBy(100.0, 50.0);
        assertEquals(100.0, handler.getPanX(), 1e-9);
        assertEquals(50.0, handler.getPanY(), 1e-9);

        Point2D screenBeforeZoom = handler.worldToScreen(node.getX(), node.getY());
        handler.zoomAt(2.0, screenBeforeZoom.getX(), screenBeforeZoom.getY());
        assertEquals(2.0, handler.getZoom(), 1e-9);
        // Anchor point must remain stationary in screen coordinates after zoom
        Point2D screenAfterZoom = handler.worldToScreen(node.getX(), node.getY());
        assertEquals(screenBeforeZoom.getX(), screenAfterZoom.getX(), 1e-6);
        assertEquals(screenBeforeZoom.getY(), screenAfterZoom.getY(), 1e-6);

        // Hit testing finds node within radius and misses far away
        VisualizationConfig config = new VisualizationConfig();
        assertNotNull(handler.findNodeAt(layout.getNodesByStopPk().values(), config,
                screenAfterZoom.getX() + 3.0, screenAfterZoom.getY() - 2.0, 10.0));
        assertNull(handler.findNodeAt(layout.getNodesByStopPk().values(), config,
                screenAfterZoom.getX() + 200.0, screenAfterZoom.getY() + 200.0, 10.0));
    }

    @Test
    void test15_To_17_And_20_EdgeClassificationModeFilteringAndRouteHighlighting() {
        TransportGraph g = new TransportGraph();
        g.addNode(new GraphNode(1L, 1L, "S1", "Adyar", 13.001, 80.256, TransportMode.MTC_BUS));
        g.addNode(new GraphNode(2L, 1L, "S2", "Guindy", 13.009, 80.213, TransportMode.CHENNAI_METRO));
        g.addNode(new GraphNode(3L, 1L, "S3", "Central", 13.081, 80.272, TransportMode.CHENNAI_METRO));

        g.addEdge(GraphEdge.builder(1L, 2L, EdgeType.RIDE)
                .tripPk(10L).routePk(1L).feedId(1L).transportMode(TransportMode.MTC_BUS)
                .departureSeconds(28800L).arrivalSeconds(29400L).travelTimeSeconds(600L)
                .distanceMeters(4500.0).verificationLevel("SCHEDULED_GTFS").build());
        g.addEdge(GraphEdge.builder(2L, 3L, EdgeType.RIDE)
                .tripPk(20L).routePk(2L).feedId(1L).transportMode(TransportMode.CHENNAI_METRO)
                .departureSeconds(29600L).arrivalSeconds(30200L).travelTimeSeconds(600L)
                .distanceMeters(8500.0).verificationLevel("SCHEDULED_GTFS").build());

        GraphLayoutEngine.LayoutResult layout = new GraphLayoutEngine().computeLayout(g);
        assertEquals(2, layout.getEdges().size());

        // Mode filtering hides bus edges while keeping metro edges visible
        VisualizationConfig config = new VisualizationConfig();
        config.setModeVisible(TransportMode.MTC_BUS, false);
        long visibleCount = layout.getEdges().stream().filter(config::isEdgeVisible).count();
        assertEquals(1L, visibleCount);

        // Route highlighting from actual JourneyOption + clearing highlight
        JourneyResponse resp = new JourneyPlanningService(g, ScheduleContext.empty())
                .planJourney(JourneyRequest.builder(1L, 3L, LocalDate.of(2026, 6, 1), 28800L).build());
        assertTrue(resp.isFound());

        RouteHighlighter highlighter = new RouteHighlighter();
        highlighter.highlightJourney(resp.getOptions().get(0), g);
        assertTrue(highlighter.hasActiveHighlight());
        assertTrue(highlighter.isStopHighlighted(1L));
        assertTrue(highlighter.isStopHighlighted(2L));
        assertTrue(highlighter.isStopHighlighted(3L));
        assertTrue(highlighter.isEdgeHighlighted(1L, 2L));
        assertTrue(highlighter.isEdgeHighlighted(2L, 3L));

        highlighter.clear();
        assertFalse(highlighter.hasActiveHighlight());
        assertFalse(highlighter.isStopHighlighted(1L));
    }

    @Test
    void test18_And_19_EmptyGraphAndLargeGraphRenderingToBufferedImage() {
        GraphRenderer renderer = new GraphRenderer();
        GraphInteractionHandler interaction = new GraphInteractionHandler();
        VisualizationConfig config = new VisualizationConfig();
        RouteHighlighter highlighter = new RouteHighlighter();

        BufferedImage img = new BufferedImage(800, 600, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        try {
            // Empty graph renders cleanly without NPE
            renderer.render(g2, 800, 600, new GraphLayoutEngine().computeLayout(new TransportGraph()),
                    config, interaction, highlighter);

            // Large graph (3,000 nodes + 2,999 edges) lays out and renders cleanly off-screen
            TransportGraph large = new TransportGraph();
            for (int i = 1; i <= 3000; i++) {
                large.addNode(new GraphNode(i, 1L, "S" + i, "Stop " + i,
                        12.90 + (i % 100) * 0.002, 80.10 + (i / 100) * 0.005, TransportMode.MTC_BUS));
            }
            for (int i = 1; i < 3000; i++) {
                large.addEdge(GraphEdge.builder(i, i + 1, EdgeType.RIDE)
                        .tripPk(1L).routePk(1L).feedId(1L).transportMode(TransportMode.MTC_BUS)
                        .departureSeconds(28800L + i * 30L).arrivalSeconds(28830L + i * 30L)
                        .travelTimeSeconds(30L).distanceMeters(250.0).verificationLevel("SCHEDULED_GTFS").build());
            }
            GraphLayoutEngine.LayoutResult layout = new GraphLayoutEngine().computeLayout(large);
            interaction.fitToViewport(layout.getNodesByStopPk().values(), 800, 600);
            renderer.render(g2, 800, 600, layout, config, interaction, highlighter);
            assertEquals(3000, layout.getNodesByStopPk().size());
            assertEquals(2999, layout.getEdges().size());
        } finally {
            g2.dispose();
        }
    }

    @Test
    void test21_MissingRideEdgeAndIncompleteTripSequenceNeverFabricateDirectHighlight() {
        TransportGraph g = new TransportGraph();
        g.addNode(new GraphNode(1L, 1L, "S1", "Stop 1", 13.00, 80.20, TransportMode.MTC_BUS));
        g.addNode(new GraphNode(2L, 1L, "S2", "Stop 2", 13.01, 80.21, TransportMode.MTC_BUS));
        g.addNode(new GraphNode(3L, 1L, "S3", "Stop 3", 13.02, 80.22, TransportMode.MTC_BUS));
        // Only 1 -> 2 exists for tripPk=10; 2 -> 3 is MISSING!
        g.addEdge(GraphEdge.builder(1L, 2L, EdgeType.RIDE)
                .tripPk(10L).routePk(1L).feedId(1L).transportMode(TransportMode.MTC_BUS)
                .departureSeconds(28800L).arrivalSeconds(29100L).travelTimeSeconds(300L)
                .distanceMeters(1200.0).verificationLevel("SCHEDULED_GTFS").build());

        JourneySummary sum = new JourneySummary(28800L, 29400L, 600L, 600L, 0L, 0L, 0,
                Set.of(TransportMode.MTC_BUS), 2400.0, "N/A");

        // Incomplete trip sequence: leg claims 1 -> 3 in 2 hops on trip 10
        JourneyLeg incompleteLeg = new JourneyLeg(1, EdgeType.RIDE, TransportMode.MTC_BUS,
                1L, "10A", "Route 10A", 10L, "T10", 1L, "Stop 1", 3L, "Stop 3",
                2, 28800L, 29400L, 0L, 600L, 2400.0, null, "SCHEDULED_GTFS", null, false);
        RouteHighlighter hl = new RouteHighlighter();
        hl.highlightJourney(new JourneyOption("Incomplete", List.of(incompleteLeg), sum, "s1"), g);

        assertTrue(hl.hasInconsistencies(), "Incomplete trip sequence must report an inconsistency.");
        assertFalse(hl.isEdgeHighlighted(1L, 3L), "Must NEVER fabricate a direct 1 -> 3 edge.");
        assertFalse(hl.hasActiveHighlight());

        // Completely missing ride edge (tripPk=999 does not exist)
        JourneyLeg missingLeg = new JourneyLeg(1, EdgeType.RIDE, TransportMode.MTC_BUS,
                1L, "99", "Route 99", 999L, "T999", 1L, "Stop 1", 2L, "Stop 2",
                1, 28800L, 29100L, 0L, 300L, 1200.0, null, "SCHEDULED_GTFS", null, false);
        hl.highlightJourney(new JourneyOption("Missing", List.of(missingLeg), sum, "s2"), g);
        assertTrue(hl.hasInconsistencies());
        assertTrue(hl.getHighlightedSegments().isEmpty());
    }

    @Test
    void test22_HighlightedTransfersPreserveAllThreeClassifications() {
        TransportGraph g = new TransportGraph();
        g.addNode(new GraphNode(1L, 1L, "S1", "A", 13.00, 80.20, TransportMode.CHENNAI_METRO));
        g.addNode(new GraphNode(2L, 1L, "S2", "B", 13.01, 80.21, TransportMode.CHENNAI_METRO));
        g.addNode(new GraphNode(3L, 2L, "S3", "C", 13.02, 80.22, TransportMode.MTC_BUS));
        g.addNode(new GraphNode(4L, 3L, "S4", "D", 13.03, 80.23, TransportMode.SUBURBAN_RAIL));

        g.addEdge(GraphEdge.builder(1L, 2L, EdgeType.OFFICIAL_TRANSFER)
                .feedId(1L).transferType(2).minimumTransferSeconds(180).travelTimeSeconds(180L)
                .distanceMeters(100.0).verificationLevel("OFFICIAL_GTFS").build());
        g.addEdge(GraphEdge.builder(2L, 3L, EdgeType.ESTIMATED_WALKING)
                .feedId(1L).minimumTransferSeconds(200).travelTimeSeconds(200L)
                .distanceMeters(220.0).verificationLevel("ESTIMATED_WALKING").build());
        g.addEdge(GraphEdge.builder(3L, 4L, EdgeType.UNVERIFIED_POTENTIAL)
                .feedId(2L).minimumTransferSeconds(400).travelTimeSeconds(400L)
                .distanceMeters(450.0).verificationLevel("UNVERIFIED_POTENTIAL").build());

        JourneyLeg l1 = new JourneyLeg(1, EdgeType.OFFICIAL_TRANSFER, null, null, null, null, null, null,
                1L, "A", 2L, "B", 1, 28800L, 28980L, 0L, 180L, 100.0, "Official", "OFFICIAL_GTFS", 2, false);
        JourneyLeg l2 = new JourneyLeg(2, EdgeType.ESTIMATED_WALKING, null, null, null, null, null, null,
                2L, "B", 3L, "C", 1, 28980L, 29180L, 0L, 200L, 220.0, "Walk", "ESTIMATED_WALKING", null, false);
        JourneyLeg l3 = new JourneyLeg(3, EdgeType.UNVERIFIED_POTENTIAL, null, null, null, null, null, null,
                3L, "C", 4L, "D", 1, 29180L, 29580L, 0L, 400L, 450.0, "Unverified", "UNVERIFIED_POTENTIAL", null, false);

        JourneySummary sum = new JourneySummary(28800L, 29580L, 780L, 0L, 0L, 780L, 0, Set.of(), 770.0, "N/A");
        RouteHighlighter hl = new RouteHighlighter();
        hl.highlightJourney(new JourneyOption("Transfers", List.of(l1, l2, l3), sum, "t"), g);

        assertFalse(hl.hasInconsistencies());
        assertEquals(3, hl.getHighlightedSegments().size());
        assertEquals(EdgeType.OFFICIAL_TRANSFER, hl.getHighlightedSegments().get(0).edgeType());
        assertEquals("OFFICIAL_GTFS", hl.getHighlightedSegments().get(0).verificationLevel());
        assertEquals(EdgeType.ESTIMATED_WALKING, hl.getHighlightedSegments().get(1).edgeType());
        assertEquals("ESTIMATED_WALKING", hl.getHighlightedSegments().get(1).verificationLevel());
        assertEquals(EdgeType.UNVERIFIED_POTENTIAL, hl.getHighlightedSegments().get(2).edgeType());
        assertEquals("UNVERIFIED_POTENTIAL", hl.getHighlightedSegments().get(2).verificationLevel());
    }

    @Test
    void test23_VisualEdgeAggregationPreservesDistinctVerificationLevels() {
        TransportGraph g = new TransportGraph();
        g.addNode(new GraphNode(1L, 1L, "S1", "A", 13.00, 80.20, TransportMode.CHENNAI_METRO));
        g.addNode(new GraphNode(2L, 2L, "S2", "B", 13.005, 80.205, TransportMode.MTC_BUS));

        // Same endpoints (1 -> 2), same EdgeType, different verification levels -> must NOT merge
        g.addEdge(GraphEdge.builder(1L, 2L, EdgeType.OFFICIAL_TRANSFER)
                .feedId(1L).minimumTransferSeconds(180).travelTimeSeconds(180L)
                .distanceMeters(100.0).verificationLevel("OFFICIAL_GTFS").build());
        g.addEdge(GraphEdge.builder(1L, 2L, EdgeType.OFFICIAL_TRANSFER)
                .feedId(1L).minimumTransferSeconds(180).travelTimeSeconds(180L)
                .distanceMeters(100.0).verificationLevel("CUSTOM_VERIFIED").build());

        GraphLayoutEngine.LayoutResult layout = new GraphLayoutEngine().computeLayout(g);
        assertEquals(2, layout.getEdges().size(), "Edges with distinct verification levels must not be merged.");
    }

    @Test
    void test24_StaleGraphLayoutWorkerResultIgnoredAndSpatialGridHitTestOn5000Nodes() {
        TransportGraphPanel panel = new TransportGraphPanel();
        TransportGraph g1 = new TransportGraph();
        g1.addNode(new GraphNode(1L, 1L, "S1", "Old", 13.00, 80.20, TransportMode.MTC_BUS));
        TransportGraph g2 = new TransportGraph();
        g2.addNode(new GraphNode(2L, 1L, "S2", "New", 13.05, 80.25, TransportMode.CHENNAI_METRO));

        GraphLayoutEngine engine = new GraphLayoutEngine();
        long gen1 = panel.nextLayoutGeneration();
        long gen2 = panel.nextLayoutGeneration();

        // Applying newer gen2 succeeds; stale gen1 must be ignored
        assertTrue(panel.applyLayoutIfCurrent(gen2, engine.computeLayout(g2)));
        assertFalse(panel.applyLayoutIfCurrent(gen1, engine.computeLayout(g1)));
        assertTrue(panel.getCurrentLayoutResult().getNodesByStopPk().containsKey(2L));
        assertFalse(panel.getCurrentLayoutResult().getNodesByStopPk().containsKey(1L));

        // Large graph spatial-grid hit testing (5,000 nodes)
        TransportGraph large = new TransportGraph();
        for (int i = 1; i <= 5000; i++) {
            large.addNode(new GraphNode(i, 1L, "S" + i, "Stop " + i,
                    12.80 + (i % 100) * 0.004, 80.05 + (i / 100) * 0.006, TransportMode.MTC_BUS));
        }
        GraphLayoutEngine.LayoutResult largeLayout = engine.computeLayout(large);
        GraphInteractionHandler handler = new GraphInteractionHandler();
        handler.indexNodes(largeLayout.getNodesByStopPk().values());
        handler.fitToViewport(largeLayout.getNodesByStopPk().values(), 1000, 800);

        VisualizationNode target = largeLayout.getNodesByStopPk().get(2500L);
        Point2D targetScreen = handler.worldToScreen(target.getX(), target.getY());
        VisualizationNode hit = handler.findNodeAt(
                largeLayout.getNodesByStopPk().values(), new VisualizationConfig(),
                targetScreen.getX(), targetScreen.getY(), 8.0);
        assertNotNull(hit);
        assertEquals(2500L, hit.getStopPk());
    }
}
