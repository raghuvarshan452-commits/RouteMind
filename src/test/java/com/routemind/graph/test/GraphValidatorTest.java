package com.routemind.graph.test;

import com.routemind.graph.EdgeType;
import com.routemind.graph.GraphEdge;
import com.routemind.graph.GraphNode;
import com.routemind.graph.GraphValidator;
import com.routemind.graph.TransportGraph;
import com.routemind.model.TransportMode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link GraphValidator}: invalid coordinates, missing ride metadata,
 * missing transfer classification, negative travel times, disconnected components,
 * and empty graph validation.
 */
class GraphValidatorTest {

    private final GraphValidator validator = new GraphValidator();

    @Test
    void shouldValidateEmptyGraphWithZeroComponents() {
        GraphValidator.ValidationReport report = validator.validate(new TransportGraph());
        assertTrue(report.isValid());
        assertEquals(0, report.getTotalNodes());
        assertEquals(0L, report.getTotalRideEdges());
        assertEquals(0L, report.getTotalTransferEdges());
        assertEquals(0, report.getDisconnectedComponents());
    }

    @Test
    void shouldReportDisconnectedComponentsWithoutFailingValidation() {
        TransportGraph graph = new TransportGraph();
        // Component 1: Metro pair (1 -> 2)
        graph.addNode(new GraphNode(1L, 1L, "M1", "Central", 13.0819, 80.2728, TransportMode.CHENNAI_METRO));
        graph.addNode(new GraphNode(2L, 1L, "M2", "Egmore", 13.0785, 80.2611, TransportMode.CHENNAI_METRO));
        graph.addEdge(GraphEdge.builder(1L, 2L, EdgeType.RIDE)
                .tripPk(10L).routePk(1L).feedId(1L)
                .transportMode(TransportMode.CHENNAI_METRO)
                .departureSeconds(30000L).arrivalSeconds(30180L).travelTimeSeconds(180L)
                .verificationLevel("SCHEDULED_GTFS").build());

        // Component 2: Isolated Bus stop (3)
        graph.addNode(new GraphNode(3L, 2L, "B1", "Adyar Depot", 13.0012, 80.2565, TransportMode.MTC_BUS));

        GraphValidator.ValidationReport report = validator.validate(graph);
        assertTrue(report.isValid(), "Disconnected components must be reported, not treated as errors.");
        assertEquals(2, report.getDisconnectedComponents());
        assertEquals(1L, report.getTotalRideEdges());
    }

    @Test
    void shouldDetectInvalidCoordinatesMissingRideMetadataAndBadTransfers() {
        TransportGraph graph = new TransportGraph();
        graph.addNode(new GraphNode(1L, 1L, "S1", "Bad Coord Stop", 95.0, 80.27, TransportMode.MTC_BUS));
        graph.addNode(new GraphNode(2L, 1L, "S2", "Valid Stop", 13.08, 80.27, TransportMode.MTC_BUS));

        // RIDE edge missing tripPk, routePk, and with negative travelTime
        graph.addEdge(GraphEdge.builder(1L, 2L, EdgeType.RIDE)
                .feedId(1L)
                .transportMode(TransportMode.MTC_BUS)
                .departureSeconds(30000L)
                .arrivalSeconds(29000L)
                .travelTimeSeconds(-1000L)
                .build());

        // Transfer edge missing verificationLevel
        graph.addEdge(GraphEdge.builder(2L, 1L, EdgeType.ESTIMATED_WALKING)
                .feedId(1L)
                .travelTimeSeconds(120L)
                .minimumTransferSeconds(120)
                .build());

        GraphValidator.ValidationReport report = validator.validate(graph);
        assertFalse(report.isValid());
        assertFalse(report.getMissingOrInvalidMetadata().isEmpty());
        assertTrue(report.getInvalidEdges().size() >= 4);
    }

    @Test
    void shouldDetectNonFiniteDistancesFeedMismatchUnsupportedTransferTypesAndDuplicates() {
        TransportGraph graph = new TransportGraph();
        graph.addNode(new GraphNode(1L, 1L, "M1", "Central", 13.0819, 80.2728, TransportMode.CHENNAI_METRO));
        graph.addNode(new GraphNode(2L, 2L, "B1", "Central Bus", 13.0821, 80.2730, TransportMode.MTC_BUS));

        // RIDE edge with NaN distance AND cross-feed endpoint mismatch (edgeFeed=1, toNodeFeed=2)
        GraphEdge badRide = GraphEdge.builder(1L, 2L, EdgeType.RIDE)
                .tripPk(100L).routePk(10L).feedId(1L)
                .transportMode(TransportMode.CHENNAI_METRO)
                .departureSeconds(30000L).arrivalSeconds(30180L).travelTimeSeconds(180L)
                .distanceMeters(Double.NaN)
                .verificationLevel("SCHEDULED_GTFS").build();
        graph.addEdge(badRide);
        // Exact duplicate edge
        graph.addEdge(badRide);

        // Forbidden transfer_type = 3 with mismatched classification and negative distance
        graph.addEdge(GraphEdge.builder(1L, 2L, EdgeType.OFFICIAL_TRANSFER)
                .feedId(1L).transferType(3)
                .travelTimeSeconds(180L).minimumTransferSeconds(180)
                .distanceMeters(-5.0)
                .verificationLevel("ESTIMATED_WALKING").build());

        GraphValidator.ValidationReport report = validator.validate(graph);
        assertFalse(report.isValid());
        assertEquals(1L, report.getDuplicateEdges());
        assertTrue(report.getInvalidEdges().stream().anyMatch(m -> m.contains("non-finite distanceMeters")));
        assertTrue(report.getInvalidEdges().stream().anyMatch(m -> m.contains("Feed ID mismatch")));
        assertTrue(report.getInvalidEdges().stream().anyMatch(m -> m.contains("Forbidden GTFS transfer_type=3")));
        assertTrue(report.getInvalidEdges().stream().anyMatch(m -> m.contains("mismatches verificationLevel")));
    }

    @Test
    void shouldValidateLargeGraphEfficientlyUsingZeroCopyTraversalAndUnionFind() {
        TransportGraph graph = new TransportGraph();
        int components = 5;
        int nodesPerComponent = 1000;

        for (int c = 0; c < components; c++) {
            long base = c * 10000L + 1L;
            for (int i = 0; i < nodesPerComponent; i++) {
                graph.addNode(new GraphNode(base + i, 1L, "S_" + (base + i), "Stop " + i,
                        13.0 + (i * 0.0001), 80.2 + (c * 0.01), TransportMode.MTC_BUS));
            }
            for (int i = 0; i < nodesPerComponent - 1; i++) {
                graph.addEdge(GraphEdge.builder(base + i, base + i + 1, EdgeType.RIDE)
                        .tripPk(base).routePk(1L).feedId(1L)
                        .transportMode(TransportMode.MTC_BUS)
                        .departureSeconds(28800L + i * 60L)
                        .arrivalSeconds(28860L + i * 60L)
                        .travelTimeSeconds(60L)
                        .distanceMeters(110.0)
                        .verificationLevel("SCHEDULED_GTFS").build());
            }
        }

        GraphValidator.ValidationReport report = validator.validate(graph);
        assertTrue(report.isValid());
        assertTrue(report.isDuplicateDetectionPerformed());
        assertEquals(GraphValidator.ValidationMode.FULL, report.getValidationMode());
        assertEquals(components * nodesPerComponent, report.getTotalNodes());
        assertEquals((long) components * (nodesPerComponent - 1), report.getTotalRideEdges());
        assertEquals(components, report.getDisconnectedComponents());
        assertEquals(0L, report.getDuplicateEdges());

        // Verify LIGHTWEIGHT_PRODUCTION mode runs structural/component validation cleanly
        // while explicitly reporting that exhaustive duplicate detection was skipped
        GraphValidator.ValidationReport lightReport =
                validator.validate(graph, GraphValidator.ValidationMode.LIGHTWEIGHT_PRODUCTION);
        assertTrue(lightReport.isValid());
        assertFalse(lightReport.isDuplicateDetectionPerformed());
        assertEquals(GraphValidator.ValidationMode.LIGHTWEIGHT_PRODUCTION, lightReport.getValidationMode());
        assertEquals(components, lightReport.getDisconnectedComponents());
    }

    @Test
    void shouldDetectDuplicateRideEdgesInFullModeOnly() {
        TransportGraph graph = new TransportGraph();
        graph.addNode(new GraphNode(1L, 1L, "S1", "Alandur", 13.0042, 80.2015, TransportMode.CHENNAI_METRO));
        graph.addNode(new GraphNode(2L, 1L, "S2", "Guindy", 13.0093, 80.2131, TransportMode.CHENNAI_METRO));

        GraphEdge ride = GraphEdge.builder(1L, 2L, EdgeType.RIDE)
                .tripPk(50L).routePk(5L).feedId(1L)
                .transportMode(TransportMode.CHENNAI_METRO)
                .departureSeconds(30000L).arrivalSeconds(30180L).travelTimeSeconds(180L)
                .distanceMeters(1380.0)
                .verificationLevel("SCHEDULED_GTFS").build();

        graph.addEdge(ride);
        graph.addEdge(ride);

        GraphValidator.ValidationReport full = validator.validate(graph, GraphValidator.ValidationMode.FULL);
        assertTrue(full.isDuplicateDetectionPerformed());
        assertEquals(1L, full.getDuplicateEdges());

        GraphValidator.ValidationReport light =
                validator.validate(graph, GraphValidator.ValidationMode.LIGHTWEIGHT_PRODUCTION);
        assertFalse(light.isDuplicateDetectionPerformed());
        assertEquals(0L, light.getDuplicateEdges());
    }
}
