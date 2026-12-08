package com.routemind.graph.test;

import com.routemind.graph.EdgeType;
import com.routemind.graph.GraphBuildReport;
import com.routemind.graph.GraphBuilder;
import com.routemind.graph.GraphEdge;
import com.routemind.graph.GraphNode;
import com.routemind.graph.TransportGraph;
import com.routemind.graph.repository.GraphRepository;
import com.routemind.model.TransportMode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link GraphBuilder} using small in-memory datasets:
 * consecutive ride edges, multiple trips between the same stops, extended GTFS
 * times (> 24:00:00), negative travel time rejection, single-stop trips,
 * official/estimated/unverified transfers, and report generation.
 */
class GraphBuilderTest {

    @Test
    void shouldBuildConsecutiveRideEdgesAndPreserveMultipleTripsAndExtendedTimes() {
        List<GraphNode> nodes = List.of(
                new GraphNode(1L, 1L, "S1", "Airport", 12.9807, 80.1639, TransportMode.CHENNAI_METRO),
                new GraphNode(2L, 1L, "S2", "Meenambakkam", 12.9877, 80.1765, TransportMode.CHENNAI_METRO),
                new GraphNode(3L, 1L, "S3", "Alandur", 13.0042, 80.2015, TransportMode.CHENNAI_METRO)
        );

        // Two distinct trips (101 & 102) on the same stops (1 -> 2 -> 3), plus a post-midnight trip (103: 24:55 -> 25:15)
        // plus a single-stop trip (104) and a trip with negative travel time (105)
        List<GraphRepository.StopTimeRow> stopTimes = List.of(
                new GraphRepository.StopTimeRow(1L, 101L, 10L, TransportMode.CHENNAI_METRO, 1L, 1, 28800L, 28800L),
                new GraphRepository.StopTimeRow(1L, 101L, 10L, TransportMode.CHENNAI_METRO, 2L, 2, 29040L, 29070L),
                new GraphRepository.StopTimeRow(1L, 101L, 10L, TransportMode.CHENNAI_METRO, 3L, 3, 29370L, 29400L),

                new GraphRepository.StopTimeRow(1L, 102L, 10L, TransportMode.CHENNAI_METRO, 1L, 1, 29400L, 29400L),
                new GraphRepository.StopTimeRow(1L, 102L, 10L, TransportMode.CHENNAI_METRO, 2L, 2, 29640L, 29670L),

                // Extended GTFS post-midnight times: 24:55:00 (89700) -> 25:15:00 (90900)
                new GraphRepository.StopTimeRow(1L, 103L, 10L, TransportMode.CHENNAI_METRO, 1L, 1, 89700L, 89700L),
                new GraphRepository.StopTimeRow(1L, 103L, 10L, TransportMode.CHENNAI_METRO, 2L, 2, 90900L, 90900L),

                // Single-stop trip (skipped cleanly)
                new GraphRepository.StopTimeRow(1L, 104L, 10L, TransportMode.CHENNAI_METRO, 3L, 1, 30000L, 30000L),

                // Invalid negative travel time (arrival 29000 < previous departure 29500)
                new GraphRepository.StopTimeRow(1L, 105L, 10L, TransportMode.CHENNAI_METRO, 1L, 1, 29500L, 29500L),
                new GraphRepository.StopTimeRow(1L, 105L, 10L, TransportMode.CHENNAI_METRO, 2L, 2, 29000L, 29000L)
        );

        GraphBuilder builder = new GraphBuilder(null);
        GraphBuilder.BuildResult result = builder.build(
                List.of(new GraphRepository.ActiveFeed(1L, "CMRL", "Chennai Metro", "2026-12-07")),
                nodes,
                consumer -> stopTimes.forEach(consumer),
                List.of(),
                List.of()
        );

        TransportGraph graph = result.graph();
        GraphBuildReport report = result.report();

        assertEquals(3, graph.getNodeCount());
        // 101: (1->2, 2->3) = 2; 102: (1->2) = 1; 103: (1->2) = 1 -> total 4 consecutive RIDE edges (never 1->3!)
        assertEquals(4L, report.getTotalRideEdges());
        assertEquals(3, graph.getOutgoingEdges(1L).size(), "All 3 distinct trips from stop 1->2 must be preserved.");
        assertEquals(1, graph.getOutgoingEdges(2L).size());
        assertTrue(graph.getOutgoingEdges(1L).stream().noneMatch(e -> e.getToStopPk() == 3L),
                "Non-consecutive stops (1->3) must not be connected directly.");

        // Verify extended GTFS time edge
        GraphEdge nightEdge = graph.getOutgoingEdges(1L).stream()
                .filter(e -> Long.valueOf(103L).equals(e.getTripPk()))
                .findFirst().orElseThrow();
        assertEquals(89700L, nightEdge.getDepartureSeconds());
        assertEquals(90900L, nightEdge.getArrivalSeconds());
        assertEquals(1200L, nightEdge.getTravelTimeSeconds());

        // Verify skipped single-stop trip and rejected negative travel time
        assertEquals(1L, report.getSkippedSingleStopTrips());
        assertEquals(1, report.getInvalidRecords().size());
        assertTrue(report.getInvalidRecords().get(0).contains("negative travelTimeSeconds"));
    }

    @Test
    void shouldClassifyOfficialEstimatedAndUnverifiedTransfersWithoutPromotion() {
        List<GraphNode> nodes = List.of(
                new GraphNode(10L, 1L, "alandur:blue", "Alandur Blue", 13.0042, 80.2015, TransportMode.CHENNAI_METRO),
                new GraphNode(11L, 1L, "alandur:green", "Alandur Green", 13.0042, 80.2015, TransportMode.CHENNAI_METRO),
                new GraphNode(20L, 2L, "bus_alandur", "Alandur Bus Stop", 13.0049, 80.2022, TransportMode.MTC_BUS),
                new GraphNode(30L, 3L, "sr_guindy", "Guindy Railway", 13.0091, 80.2130, TransportMode.SUBURBAN_RAIL)
        );

        List<GraphRepository.OfficialTransferRow> officialTransfers = List.of(
                // Valid official GTFS transfer (transfer_type = 2, min_transfer_time = 180s)
                new GraphRepository.OfficialTransferRow(1L, 10L, 11L, 1L, 2L, null, null, 2, 180),
                // GTFS transfer_type = 3 (transfer NOT possible) must NOT produce a navigable edge
                new GraphRepository.OfficialTransferRow(1L, 11L, 10L, null, null, null, null, 3, null)
        );

        List<GraphRepository.InterchangeRow> interchanges = List.of(
                new GraphRepository.InterchangeRow(1L, 10L, 20L, "ESTIMATED_WALKING", 150, 140.0),
                new GraphRepository.InterchangeRow(1L, 11L, 30L, "UNVERIFIED_POTENTIAL", 420, 480.0)
        );

        GraphBuilder builder = new GraphBuilder(null);
        GraphBuilder.BuildResult result = builder.build(List.of(), nodes, null, officialTransfers, interchanges);
        TransportGraph graph = result.graph();
        GraphBuildReport report = result.report();

        assertEquals(1L, report.getTotalOfficialTransferEdges());
        assertEquals(1L, report.getTotalEstimatedWalkingEdges());
        assertEquals(1L, report.getTotalUnverifiedPotentialEdges());

        GraphEdge official = graph.getOutgoingEdges(10L).stream()
                .filter(e -> e.getToStopPk() == 11L).findFirst().orElseThrow();
        assertEquals(EdgeType.OFFICIAL_TRANSFER, official.getEdgeType());
        assertEquals("OFFICIAL_GTFS", official.getVerificationLevel());
        assertEquals(180, official.getMinimumTransferSeconds());
        assertEquals(Long.valueOf(1L), official.getFromRoutePk());
        assertEquals(Long.valueOf(2L), official.getToRoutePk());

        GraphEdge walking = graph.getOutgoingEdges(10L).stream()
                .filter(e -> e.getToStopPk() == 20L).findFirst().orElseThrow();
        assertEquals(EdgeType.ESTIMATED_WALKING, walking.getEdgeType());
        assertEquals("ESTIMATED_WALKING", walking.getVerificationLevel());

        GraphEdge unverified = graph.getOutgoingEdges(11L).stream()
                .filter(e -> e.getToStopPk() == 30L).findFirst().orElseThrow();
        assertEquals(EdgeType.UNVERIFIED_POTENTIAL, unverified.getEdgeType());
        assertEquals("UNVERIFIED_POTENTIAL", unverified.getVerificationLevel());

        // Verify Markdown report rendering
        String md = report.toMarkdown();
        assertTrue(md.contains("Total Official Transfer Edges | 1"));
        assertTrue(md.contains("Total Estimated Walking Edges | 1"));
        assertTrue(md.contains("Total Unverified Potential Connections | 1"));
    }

    @Test
    void shouldNeverBridgeAcrossMissingIntermediateStop() {
        List<GraphNode> nodes = List.of(
                new GraphNode(1L, 1L, "S1", "Stop One", 13.0000, 80.2000, TransportMode.MTC_BUS),
                new GraphNode(3L, 1L, "S3", "Stop Three", 13.0200, 80.2200, TransportMode.MTC_BUS),
                new GraphNode(4L, 1L, "S4", "Stop Four", 13.0300, 80.2300, TransportMode.MTC_BUS)
        );

        // Trip 500 visits 1 -> 999 (MISSING) -> 3 -> 4
        // Must NEVER create 1 -> 3 across missing stop 999; MUST still create valid 3 -> 4
        List<GraphRepository.StopTimeRow> stopTimes = List.of(
                new GraphRepository.StopTimeRow(1L, 500L, 10L, TransportMode.MTC_BUS, 1L, 1, 28800L, 28800L),
                new GraphRepository.StopTimeRow(1L, 500L, 10L, TransportMode.MTC_BUS, 999L, 2, 29100L, 29100L),
                new GraphRepository.StopTimeRow(1L, 500L, 10L, TransportMode.MTC_BUS, 3L, 3, 29400L, 29400L),
                new GraphRepository.StopTimeRow(1L, 500L, 10L, TransportMode.MTC_BUS, 4L, 4, 29700L, 29700L)
        );

        GraphBuilder.BuildResult result = new GraphBuilder(null).build(
                List.of(), nodes, c -> stopTimes.forEach(c), List.of(), List.of());

        TransportGraph graph = result.graph();
        GraphBuildReport report = result.report();

        assertTrue(graph.getOutgoingEdges(1L).isEmpty(), "Must NOT create an edge 1 -> 3 across missing stop 999.");
        assertEquals(1, graph.getOutgoingEdges(3L).size(), "Valid consecutive segment 3 -> 4 must still be created.");
        assertEquals(4L, graph.getOutgoingEdges(3L).get(0).getToStopPk());
        assertEquals(1L, report.getTotalRideEdges());
        assertEquals(1, report.getInvalidRecords().size());
        assertTrue(report.getInvalidRecords().get(0).contains("999"));
    }

    @Test
    void shouldPreserveTimedAndInSeatTransferSemanticsAndRejectUnsupportedTypes() {
        List<GraphNode> nodes = List.of(
                new GraphNode(1L, 1L, "S1", "Central Blue", 13.0819, 80.2728, TransportMode.CHENNAI_METRO),
                new GraphNode(2L, 1L, "S2", "Central Green", 13.0819, 80.2728, TransportMode.CHENNAI_METRO)
        );

        List<GraphRepository.OfficialTransferRow> transfers = List.of(
                // Timed transfer (transfer_type = 1)
                new GraphRepository.OfficialTransferRow(1L, 1L, 2L, 10L, 20L, null, null, 1, 60),
                // In-seat trip-to-trip transfer (transfer_type = 4)
                new GraphRepository.OfficialTransferRow(1L, 1L, 2L, null, null, 100L, 200L, 4, 0),
                // Forbidden transfer (transfer_type = 3) -> skipped cleanly
                new GraphRepository.OfficialTransferRow(1L, 2L, 1L, null, null, null, null, 3, null),
                // Unsupported transfer_type = 99 -> rejected and logged
                new GraphRepository.OfficialTransferRow(1L, 2L, 1L, null, null, null, null, 99, 120)
        );

        GraphBuilder.BuildResult result = new GraphBuilder(null).build(
                List.of(), nodes, null, transfers, List.of());

        assertEquals(2L, result.report().getTotalOfficialTransferEdges());
        assertEquals(1, result.report().getInvalidRecords().size());
        assertTrue(result.report().getInvalidRecords().get(0).contains("unsupported GTFS transfer_type=99"));
        assertTrue(result.graph().getOutgoingEdges(2L).isEmpty(), "Forbidden transfer_type=3 must not create an edge.");
        assertTrue(result.graph().getOutgoingEdges(1L).stream().anyMatch(e -> Integer.valueOf(1).equals(e.getTransferType())));
        assertTrue(result.graph().getOutgoingEdges(1L).stream()
                .anyMatch(e -> Integer.valueOf(4).equals(e.getTransferType()) && Long.valueOf(100L).equals(e.getFromTripPk())));
    }

    @Test
    void shouldNotCollapseTransfersWithDifferentMinTimeRouteRestrictionsOrFeedMetadata() {
        List<GraphNode> nodes = List.of(
                new GraphNode(1L, 1L, "S1", "Central", 13.0819, 80.2728, TransportMode.CHENNAI_METRO),
                new GraphNode(2L, 1L, "S2", "Park Town", 13.0815, 80.2740, TransportMode.CHENNAI_METRO)
        );

        // Identical endpoints (1 -> 2) but distinct min_transfer_time_secs (120 vs 240),
        // distinct route restrictions (10->20 vs 10->30), and distinct feedId (1 vs 2)
        List<GraphRepository.OfficialTransferRow> transfers = List.of(
                new GraphRepository.OfficialTransferRow(1L, 1L, 2L, null, null, null, null, 2, 120),
                new GraphRepository.OfficialTransferRow(1L, 1L, 2L, null, null, null, null, 2, 240),
                new GraphRepository.OfficialTransferRow(1L, 1L, 2L, 10L, 20L, null, null, 2, 180),
                new GraphRepository.OfficialTransferRow(1L, 1L, 2L, 10L, 30L, null, null, 2, 180),
                new GraphRepository.OfficialTransferRow(2L, 1L, 2L, null, null, null, null, 2, 120)
        );

        GraphBuilder.BuildResult result = new GraphBuilder(null).build(
                List.of(), nodes, null, transfers, List.of());

        assertEquals(5L, result.report().getTotalOfficialTransferEdges(),
                "Transfers differing in minTransferSeconds, route restrictions, or feedId must not be collapsed.");
        assertEquals(0L, result.report().getDuplicateEdgesSkipped());
        assertEquals(5, result.graph().getOutgoingEdges(1L).size());
    }

    @Test
    void shouldTrackTotalInvalidRecordsSeparatelyFrom500DescriptionCap() {
        GraphBuildReport report = new GraphBuildReport();
        for (int i = 1; i <= 525; i++) {
            report.recordInvalid("Invalid record #" + i);
        }

        assertEquals(525L, report.getTotalInvalidRecords());
        assertEquals(GraphBuildReport.MAX_STORED_INVALID_DESCRIPTIONS, report.getInvalidRecords().size());
        assertEquals(25L, report.getOmittedInvalidDescriptionsCount());

        String md = report.toMarkdown();
        assertTrue(md.contains("Total Rejected Records | 525"));
        assertTrue(md.contains("Rejection Descriptions Stored | 500"));
        assertTrue(md.contains("Descriptions Omitted (Storage Limit) | 25"));
    }
}
