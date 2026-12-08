package com.routemind.planner;

import com.routemind.algorithm.ScheduleContext;
import com.routemind.graph.EdgeType;
import com.routemind.graph.GraphEdge;
import com.routemind.graph.GraphNode;
import com.routemind.graph.TransportGraph;
import com.routemind.model.TransportMode;
import com.routemind.planner.exception.JourneyPlanningException;
import com.routemind.planner.service.JourneyValidationService;
import com.routemind.planner.service.TransferPlanningService;
import com.routemind.utils.GtfsTimeUtils;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Deterministic JUnit 5 test suite covering all 20 Stage 6 Multimodal Journey Planner scenarios.
 */
class JourneyPlannerTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 6, 1);

    @Test
    void test01_To_04_SingleModeJourneysBusMetroSuburbanMrts() {
        TransportGraph g = new TransportGraph();
        g.addNode(new GraphNode(1L, 1L, "S1", "Origin", 13.00, 80.20, TransportMode.MTC_BUS));
        g.addNode(new GraphNode(2L, 1L, "S2", "Dest", 13.05, 80.25, TransportMode.MTC_BUS));

        addRide(g, 1L, 2L, 101L, 1L, TransportMode.MTC_BUS, "08:05:00", "08:35:00", 6000.0);
        addRide(g, 1L, 2L, 102L, 2L, TransportMode.CHENNAI_METRO, "08:05:00", "08:20:00", 6000.0);
        addRide(g, 1L, 2L, 103L, 3L, TransportMode.SUBURBAN_RAIL, "08:05:00", "08:25:00", 6000.0);
        addRide(g, 1L, 2L, 104L, 4L, TransportMode.MRTS, "08:05:00", "08:28:00", 6000.0);

        JourneyPlanner planner = new JourneyPlanner(g, ScheduleContext.empty());

        assertModeOnly(planner, TransportModeFilter.BUS_ONLY, TransportMode.MTC_BUS);
        assertModeOnly(planner, TransportModeFilter.METRO_ONLY, TransportMode.CHENNAI_METRO);
        assertModeOnly(planner, TransportModeFilter.SUBURBAN_ONLY, TransportMode.SUBURBAN_RAIL);
        assertModeOnly(planner, TransportModeFilter.MRTS_ONLY, TransportMode.MRTS);
    }

    @Test
    void test05_BusToMetroJourney() {
        TransportGraph g = multimodalHubGraph();
        JourneyPlanner planner = new JourneyPlanner(g, ScheduleContext.empty());

        JourneyRequest req = JourneyRequest.builder(1L, 3L, MONDAY, GtfsTimeUtils.toSeconds("08:00:00"))
                .modeFilter(TransportModeFilter.BUS_METRO).build();
        JourneyResponse resp = planner.plan(req);

        assertTrue(resp.isFound());
        assertEquals(Set.of(TransportMode.MTC_BUS, TransportMode.CHENNAI_METRO),
                resp.getOptions().get(0).getSummary().getTransportModesUsed());
    }

    @Test
    void test06_MetroToRailJourney() {
        TransportGraph g = multimodalHubGraph();
        JourneyPlanner planner = new JourneyPlanner(g, ScheduleContext.empty());

        JourneyRequest req = JourneyRequest.builder(2L, 4L, MONDAY, GtfsTimeUtils.toSeconds("08:10:00"))
                .modeFilter(TransportModeFilter.METRO_RAIL).build();
        JourneyResponse resp = planner.plan(req);

        assertTrue(resp.isFound());
        assertEquals(Set.of(TransportMode.CHENNAI_METRO, TransportMode.SUBURBAN_RAIL),
                resp.getOptions().get(0).getSummary().getTransportModesUsed());
    }

    @Test
    void test07_BusToRailJourney() {
        TransportGraph g = new TransportGraph();
        g.addNode(new GraphNode(1L, 1L, "B1", "Bus Origin", 13.00, 80.20, TransportMode.MTC_BUS));
        g.addNode(new GraphNode(2L, 1L, "B2", "Tambaram Bus", 12.92, 80.12, TransportMode.MTC_BUS));
        g.addNode(new GraphNode(3L, 2L, "R1", "Tambaram Rail", 12.92, 80.12, TransportMode.SUBURBAN_RAIL));
        g.addNode(new GraphNode(4L, 2L, "R2", "Beach Rail", 13.09, 80.29, TransportMode.SUBURBAN_RAIL));

        addRide(g, 1L, 2L, 11L, 1L, TransportMode.MTC_BUS, "08:00:00", "08:15:00", 3000.0);
        g.addEdge(GraphEdge.builder(2L, 3L, EdgeType.ESTIMATED_WALKING)
                .feedId(1L).minimumTransferSeconds(180).travelTimeSeconds(180L)
                .distanceMeters(200.0).verificationLevel("ESTIMATED_WALKING").build());
        addRide(g, 3L, 4L, 22L, 2L, TransportMode.SUBURBAN_RAIL, "08:20:00", "08:50:00", 18000.0);

        JourneyPlanner planner = new JourneyPlanner(g, ScheduleContext.empty());
        JourneyResponse resp = planner.plan(JourneyRequest.builder(1L, 4L, MONDAY, GtfsTimeUtils.toSeconds("08:00:00"))
                .modeFilter(TransportModeFilter.BUS_RAIL).build());

        assertTrue(resp.isFound());
        assertEquals(Set.of(TransportMode.MTC_BUS, TransportMode.SUBURBAN_RAIL),
                resp.getOptions().get(0).getSummary().getTransportModesUsed());
        assertTrue(resp.getOptions().get(0).getLegs().stream().anyMatch(JourneyLeg::isWalkingOrTransferLeg));
    }

    @Test
    void test08_ThreeModeJourney() {
        TransportGraph g = multimodalHubGraph();
        JourneyPlanner planner = new JourneyPlanner(g, ScheduleContext.empty());

        JourneyResponse resp = planner.plan(JourneyRequest.builder(1L, 4L, MONDAY, GtfsTimeUtils.toSeconds("08:00:00"))
                .modeFilter(TransportModeFilter.ALL_MODES).build());

        assertTrue(resp.isFound());
        JourneySummary sum = resp.getOptions().get(0).getSummary();
        assertEquals(3, sum.getTransportModeCount());
        assertEquals(Set.of(TransportMode.MTC_BUS, TransportMode.CHENNAI_METRO, TransportMode.SUBURBAN_RAIL),
                sum.getTransportModesUsed());
        assertTrue(JourneyPlanner.formatResponse(resp).contains("RouteMind Multimodal Journey Plan"));
    }

    @Test
    void test09_MaximumTransferLimit() {
        TransportGraph g = multimodalHubGraph();
        JourneyPlanner planner = new JourneyPlanner(g, ScheduleContext.empty());

        // 1 -> 4 requires 2 transfers (Bus -> Metro -> Suburban)
        JourneyResponse denied = planner.plan(JourneyRequest.builder(1L, 4L, MONDAY, GtfsTimeUtils.toSeconds("08:00:00"))
                .maxTransfers(1).build());
        JourneyResponse allowed = planner.plan(JourneyRequest.builder(1L, 4L, MONDAY, GtfsTimeUtils.toSeconds("08:00:00"))
                .maxTransfers(2).build());

        assertFalse(denied.isFound());
        assertTrue(allowed.isFound());
    }

    @Test
    void test10_WalkingDistanceLimit() {
        TransportGraph g = new TransportGraph();
        g.addNode(new GraphNode(1L, 1L, "B1", "Stop A", 13.00, 80.20, TransportMode.MTC_BUS));
        g.addNode(new GraphNode(2L, 2L, "M1", "Stop B", 13.005, 80.205, TransportMode.CHENNAI_METRO));
        g.addEdge(GraphEdge.builder(1L, 2L, EdgeType.ESTIMATED_WALKING)
                .feedId(1L).minimumTransferSeconds(400).travelTimeSeconds(400L)
                .distanceMeters(500.0).verificationLevel("ESTIMATED_WALKING").build());

        JourneyPlanner planner = new JourneyPlanner(g, ScheduleContext.empty());
        assertFalse(planner.plan(JourneyRequest.builder(1L, 2L, MONDAY, 28800L)
                .maxWalkingDistanceMeters(300.0).build()).isFound());
        assertTrue(planner.plan(JourneyRequest.builder(1L, 2L, MONDAY, 28800L)
                .maxWalkingDistanceMeters(600.0).build()).isFound());
    }

    @Test
    void test11_TransportModeFilteringStrictlyEnforced() {
        TransportGraph g = multimodalHubGraph();
        JourneyPlanner planner = new JourneyPlanner(g, ScheduleContext.empty());

        // 1 -> 4 needs Metro & Suburban, so BUS_ONLY must find no journey
        JourneyResponse resp = planner.plan(JourneyRequest.builder(1L, 4L, MONDAY, GtfsTimeUtils.toSeconds("08:00:00"))
                .modeFilter(TransportModeFilter.BUS_ONLY).build());
        assertFalse(resp.isFound());
    }

    @Test
    void test12_To_14_FastestFewestTransfersAndLeastWalkingAlternatives() {
        TransportGraph g = new TransportGraph();
        g.addNode(new GraphNode(1L, 1L, "S1", "Origin", 13.00, 80.20, TransportMode.MTC_BUS));
        g.addNode(new GraphNode(2L, 1L, "S2", "WalkHub", 13.005, 80.205, TransportMode.CHENNAI_METRO));
        g.addNode(new GraphNode(3L, 1L, "S3", "MidHub", 13.02, 80.22, TransportMode.CHENNAI_METRO));
        g.addNode(new GraphNode(4L, 1L, "S4", "Dest", 13.05, 80.25, TransportMode.CHENNAI_METRO));

        // Option A (Fastest, 1 transfer + walk): 1 --walk 200s--> 2 --metro 08:05->08:15--> 4 (arrives 08:15)
        g.addEdge(GraphEdge.builder(1L, 2L, EdgeType.ESTIMATED_WALKING)
                .feedId(1L).minimumTransferSeconds(200).travelTimeSeconds(200L)
                .distanceMeters(250.0).verificationLevel("ESTIMATED_WALKING").build());
        addRide(g, 2L, 4L, 10L, 1L, TransportMode.CHENNAI_METRO, "08:05:00", "08:15:00", 5000.0);

        // Option B (Direct 0 transfers, 0 walking, slower): 1 --bus 08:02->08:30--> 4 (arrives 08:30)
        addRide(g, 1L, 4L, 20L, 2L, TransportMode.MTC_BUS, "08:02:00", "08:30:00", 5500.0);

        // Option C (1 transfer, 0 walk, medium): 1 --bus 08:01->08:10--> 3 --metro 08:12->08:20--> 4 (arrives 08:20)
        addRide(g, 1L, 3L, 30L, 3L, TransportMode.MTC_BUS, "08:01:00", "08:10:00", 2500.0);
        addRide(g, 3L, 4L, 31L, 4L, TransportMode.CHENNAI_METRO, "08:12:00", "08:20:00", 3000.0);

        JourneyPlanner planner = new JourneyPlanner(g, ScheduleContext.empty());

        JourneyResponse fastest = planner.plan(JourneyRequest.builder(1L, 4L, MONDAY, GtfsTimeUtils.toSeconds("08:00:00"))
                .ranking(JourneyRanking.FASTEST).requestedAlternatives(3).build());
        assertTrue(fastest.isFound());
        assertEquals(GtfsTimeUtils.toSeconds("08:15:00"), fastest.getOptions().get(0).getSummary().getArrivalSeconds());

        JourneyResponse leastWalk = planner.plan(JourneyRequest.builder(1L, 4L, MONDAY, GtfsTimeUtils.toSeconds("08:00:00"))
                .ranking(JourneyRanking.LEAST_WALKING).requestedAlternatives(3).build());
        assertTrue(leastWalk.isFound());
        assertEquals(0L, leastWalk.getOptions().get(0).getSummary().getTotalWalkingSeconds());

        JourneyResponse fewestTransfers = planner.plan(JourneyRequest.builder(1L, 4L, MONDAY, GtfsTimeUtils.toSeconds("08:00:00"))
                .ranking(JourneyRanking.FEWEST_TRANSFERS).requestedAlternatives(3).build());
        assertTrue(fewestTransfers.isFound());
        assertEquals(0, fewestTransfers.getOptions().get(0).getSummary().getTotalTransfers());
    }

    @Test
    void test15_And_16_InvalidSourceAndDestination() {
        TransportGraph g = multimodalHubGraph();
        JourneyPlanner planner = new JourneyPlanner(g, ScheduleContext.empty());

        assertThrows(JourneyPlanningException.class, () ->
                planner.plan(JourneyRequest.builder(999L, 2L, MONDAY, 28800L).build()));
        assertThrows(JourneyPlanningException.class, () ->
                planner.plan(JourneyRequest.builder(1L, 888L, MONDAY, 28800L).build()));
    }

    @Test
    void test17_ForbiddenTransferRejection() {
        TransportGraph g = new TransportGraph();
        g.addNode(new GraphNode(1L, 1L, "S1", "A", 13.00, 80.20, TransportMode.MTC_BUS));
        g.addNode(new GraphNode(2L, 1L, "S2", "B", 13.01, 80.21, TransportMode.CHENNAI_METRO));
        g.addEdge(GraphEdge.builder(1L, 2L, EdgeType.OFFICIAL_TRANSFER)
                .feedId(1L).transferType(3).minimumTransferSeconds(60).travelTimeSeconds(60L)
                .distanceMeters(50.0).verificationLevel("OFFICIAL_GTFS").build());

        JourneyPlanner planner = new JourneyPlanner(g, ScheduleContext.empty());
        assertFalse(planner.plan(JourneyRequest.builder(1L, 2L, MONDAY, 28800L).build()).isFound());
    }

    @Test
    void test18_JourneyChronologyValidation() {
        TransportGraph g = multimodalHubGraph();
        JourneyValidationService validator = new JourneyValidationService(g, new TransferPlanningService());
        JourneyRequest req = JourneyRequest.builder(1L, 3L, MONDAY, 28800L).build();

        // Leg 2 departs BEFORE Leg 1 arrives -> chronology violation
        JourneyLeg leg1 = new JourneyLeg(1, EdgeType.RIDE, TransportMode.MTC_BUS,
                1L, "10A", "Route 10A", 10L, "T10", 1L, "A", 2L, "B",
                1, 28800L, 29400L, 0L, 600L, 1000.0, null, "SCHEDULED_GTFS", null, false);
        JourneyLeg leg2 = new JourneyLeg(2, EdgeType.RIDE, TransportMode.CHENNAI_METRO,
                2L, "Blue", "Blue Line", 20L, "T20", 2L, "B", 3L, "C",
                1, 29100L, 29700L, 0L, 600L, 2000.0, null, "SCHEDULED_GTFS", null, false);

        JourneySummary sum = new JourneySummary(28800L, 29700L, 900L, 1200L, 0L, 0L, 1,
                Set.of(TransportMode.MTC_BUS, TransportMode.CHENNAI_METRO), 3000.0, "N/A");
        JourneyOption badOption = new JourneyOption("Bad", List.of(leg1, leg2), sum, "sig");

        List<String> violations = validator.validate(badOption, req);
        assertFalse(violations.isEmpty());
        assertTrue(violations.stream().anyMatch(v -> v.contains("Chronology violation")));
    }

    @Test
    void test19_DuplicateAlternativeElimination() {
        TransportGraph g = new TransportGraph();
        g.addNode(new GraphNode(1L, 1L, "S1", "A", 13.00, 80.20, TransportMode.CHENNAI_METRO));
        g.addNode(new GraphNode(2L, 1L, "S2", "B", 13.02, 80.22, TransportMode.CHENNAI_METRO));
        addRide(g, 1L, 2L, 10L, 1L, TransportMode.CHENNAI_METRO, "08:05:00", "08:15:00", 2000.0);

        JourneyPlanner planner = new JourneyPlanner(g, ScheduleContext.empty());
        JourneyResponse resp = planner.plan(JourneyRequest.builder(1L, 2L, MONDAY, GtfsTimeUtils.toSeconds("08:00:00"))
                .requestedAlternatives(3).build());

        assertTrue(resp.isFound());
        assertEquals(1, resp.getOptions().size(), "Only 1 distinct route exists; must not fabricate duplicates.");
    }

    @Test
    void test20_NoValidJourneyAvailable() {
        TransportGraph g = new TransportGraph();
        g.addNode(new GraphNode(1L, 1L, "S1", "Isolated A", 13.00, 80.20, TransportMode.MTC_BUS));
        g.addNode(new GraphNode(2L, 1L, "S2", "Isolated B", 13.05, 80.25, TransportMode.MTC_BUS));

        JourneyPlanner planner = new JourneyPlanner(g, ScheduleContext.empty());
        JourneyResponse resp = planner.plan(JourneyRequest.builder(1L, 2L, MONDAY, 28800L).build());

        assertFalse(resp.isFound());
        assertTrue(resp.getOptions().isEmpty());
    }

    @Test
    void test21_ValidationCatchesBrokenTripSequenceBadFrequencyFlagAndOfficialWalkLimit() {
        TransportGraph g = multimodalHubGraph();
        ScheduleContext ctx = ScheduleContext.builder()
                .addFrequency(new com.routemind.model.Frequency(1L, 101L, 28800L, 36000L, 600, 0))
                .build();
        JourneyValidationService validator = new JourneyValidationService(g, new TransferPlanningService(), ctx);
        JourneyRequest req = JourneyRequest.builder(1L, 3L, MONDAY, 28800L)
                .maxWalkingDistanceMeters(200.0).build();

        // Leg 1 claims tripPk=101 goes 1 -> 3 directly (invalid consecutive path) AND frequencyBased=false for exact_times=0!
        JourneyLeg badTripLeg = new JourneyLeg(1, EdgeType.RIDE, TransportMode.MTC_BUS,
                10L, "10A", "Route 10A", 101L, "T101", 1L, "Adyar", 2L, "Guindy",
                1, 28920L, 29520L, 120L, 600L, 4000.0, null, "SCHEDULED_GTFS", null, false);
        // Official transfer of 350m exceeds maxWalkingDistanceMeters=200m
        JourneyLeg longOfficialWalk = new JourneyLeg(2, EdgeType.OFFICIAL_TRANSFER, null,
                null, null, null, null, null, 2L, "Guindy", 3L, "Central",
                1, 29520L, 29820L, 0L, 300L, 350.0, "Official", "OFFICIAL_GTFS", 2, false);

        JourneySummary sum = new JourneySummary(28800L, 29820L, 1020L, 600L, 120L, 300L, 0,
                Set.of(TransportMode.MTC_BUS), 4350.0, "N/A");
        List<String> violations = validator.validate(
                new JourneyOption("Test", List.of(badTripLeg, longOfficialWalk), sum, "sig"), req);

        assertTrue(violations.stream().anyMatch(v -> v.contains("frequencyBased")));
        assertTrue(violations.stream().anyMatch(v -> v.contains("Walking distance")));

        // Broken consecutive trip path (trip 101 does NOT go 1 -> 3 in 1 hop)
        JourneyLeg brokenPathLeg = new JourneyLeg(1, EdgeType.RIDE, TransportMode.MTC_BUS,
                10L, "10A", "Route 10A", 101L, "T101", 1L, "Adyar", 3L, "Central",
                1, 28920L, 29520L, 120L, 600L, 4000.0, null, "SCHEDULED_GTFS", null, true);
        List<String> pathViolations = validator.validate(
                new JourneyOption("Broken", List.of(brokenPathLeg), sum, "sig2"), req);
        assertTrue(pathViolations.stream().anyMatch(v -> v.contains("valid consecutive stop sequence")));
    }

    @Test
    void test22_HeuristicAlternativeLabelsAreExplicitAndNonDuplicate() {
        TransportGraph g = new TransportGraph();
        g.addNode(new GraphNode(1L, 1L, "S1", "Origin", 13.00, 80.20, TransportMode.MTC_BUS));
        g.addNode(new GraphNode(2L, 1L, "S2", "Mid", 13.02, 80.22, TransportMode.CHENNAI_METRO));
        g.addNode(new GraphNode(3L, 1L, "S3", "Dest", 13.05, 80.25, TransportMode.CHENNAI_METRO));

        // Direct slower bus vs faster 1-transfer bus+metro
        addRide(g, 1L, 3L, 10L, 1L, TransportMode.MTC_BUS, "08:02:00", "08:30:00", 5500.0);
        addRide(g, 1L, 2L, 20L, 2L, TransportMode.MTC_BUS, "08:01:00", "08:08:00", 2500.0);
        addRide(g, 2L, 3L, 21L, 3L, TransportMode.CHENNAI_METRO, "08:10:00", "08:18:00", 3000.0);

        JourneyPlanner planner = new JourneyPlanner(g, ScheduleContext.empty());
        JourneyResponse resp = planner.plan(JourneyRequest.builder(1L, 3L, MONDAY, GtfsTimeUtils.toSeconds("08:00:00"))
                .requestedAlternatives(3).build());

        assertTrue(resp.isFound());
        assertEquals(2, resp.getOptions().size());
        assertEquals("Fastest (Earliest Arrival)", resp.getOptions().get(0).getOptionLabel());
        assertEquals("Fewer Transfers (Heuristic)", resp.getOptions().get(1).getOptionLabel());
    }

    private static void assertModeOnly(JourneyPlanner planner, TransportModeFilter filter, TransportMode expected) {
        JourneyResponse resp = planner.plan(JourneyRequest.builder(1L, 2L, MONDAY, GtfsTimeUtils.toSeconds("08:00:00"))
                .modeFilter(filter).build());
        assertTrue(resp.isFound());
        assertEquals(Set.of(expected), resp.getOptions().get(0).getSummary().getTransportModesUsed());
    }

    private static TransportGraph multimodalHubGraph() {
        TransportGraph g = new TransportGraph();
        g.addNode(new GraphNode(1L, 1L, "B1", "Adyar Bus", 13.00, 80.25, TransportMode.MTC_BUS));
        g.addNode(new GraphNode(2L, 1L, "M1", "Guindy Metro", 13.01, 80.21, TransportMode.CHENNAI_METRO));
        g.addNode(new GraphNode(3L, 1L, "M2", "Central Metro", 13.08, 80.27, TransportMode.CHENNAI_METRO));
        g.addNode(new GraphNode(4L, 1L, "R1", "Avadi Rail", 13.11, 80.10, TransportMode.SUBURBAN_RAIL));

        addRide(g, 1L, 2L, 101L, 10L, TransportMode.MTC_BUS, "08:02:00", "08:12:00", 4000.0);
        addRide(g, 2L, 3L, 201L, 20L, TransportMode.CHENNAI_METRO, "08:15:00", "08:30:00", 9000.0);
        addRide(g, 3L, 4L, 301L, 30L, TransportMode.SUBURBAN_RAIL, "08:35:00", "09:05:00", 20000.0);
        return g;
    }

    private static void addRide(TransportGraph g, long from, long to, long tripPk, long routePk,
                                TransportMode mode, String dep, String arr, double distMeters) {
        long depS = GtfsTimeUtils.toSeconds(dep);
        long arrS = GtfsTimeUtils.toSeconds(arr);
        g.addEdge(GraphEdge.builder(from, to, EdgeType.RIDE)
                .tripPk(tripPk).routePk(routePk).feedId(1L).transportMode(mode)
                .departureSeconds(depS).arrivalSeconds(arrS).travelTimeSeconds(arrS - depS)
                .distanceMeters(distMeters).verificationLevel("SCHEDULED_GTFS").build());
    }
}
