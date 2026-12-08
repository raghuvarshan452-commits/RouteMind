package com.routemind.algorithm;

import com.routemind.algorithm.exception.RoutingException;
import com.routemind.graph.EdgeType;
import com.routemind.graph.GraphEdge;
import com.routemind.graph.GraphNode;
import com.routemind.graph.TransportGraph;
import com.routemind.model.Frequency;
import com.routemind.model.TransportMode;
import com.routemind.utils.GtfsTimeUtils;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Deterministic JUnit 5 test suite covering all 17 Stage 5 Time-Dependent Dijkstra scenarios.
 */
class TimeDependentDijkstraTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 6, 1);
    private static final LocalDate SUNDAY = LocalDate.of(2026, 6, 7);

    @Test
    void test01_DirectJourney() {
        TransportGraph g = twoNodeGraph();
        addRide(g, 1L, 2L, 100L, 10L, TransportMode.CHENNAI_METRO, "08:05:00", "08:15:00", 2000.0);

        AlgorithmResult res = new TimeDependentDijkstra(g, ScheduleContext.empty())
                .findEarliestArrival(1L, 2L, MONDAY, GtfsTimeUtils.toSeconds("08:00:00"), AlgorithmConfig.defaults());

        assertTrue(res.isFound());
        assertEquals(GtfsTimeUtils.toSeconds("08:15:00"), res.getEarliestArrivalSeconds());
        assertEquals(300L, res.getTotalWaitingSeconds());
        assertEquals(600L, res.getTotalInVehicleSeconds());
        assertEquals(0, res.getTransferCount());
    }

    @Test
    void test02_And_03_MultipleDeparturesAndEarliestArrivalSelection() {
        TransportGraph g = twoNodeGraph();
        // Earlier departure arrives LATER (slow bus: 08:05 -> 08:40)
        addRide(g, 1L, 2L, 101L, 10L, TransportMode.MTC_BUS, "08:05:00", "08:40:00", 5000.0);
        // Slightly later departure arrives EARLIER (express metro: 08:10 -> 08:22)
        addRide(g, 1L, 2L, 102L, 11L, TransportMode.CHENNAI_METRO, "08:10:00", "08:22:00", 5000.0);

        AlgorithmResult res = new TimeDependentDijkstra(g, ScheduleContext.empty())
                .findEarliestArrival(1L, 2L, MONDAY, GtfsTimeUtils.toSeconds("08:00:00"), AlgorithmConfig.defaults());

        assertTrue(res.isFound());
        assertEquals(GtfsTimeUtils.toSeconds("08:22:00"), res.getEarliestArrivalSeconds());
        assertEquals(Long.valueOf(102L), res.getSegments().get(0).tripPk());
    }

    @Test
    void test04_MissedDeparture() {
        TransportGraph g = twoNodeGraph();
        addRide(g, 1L, 2L, 101L, 10L, TransportMode.MTC_BUS, "07:55:00", "08:10:00", 2000.0);

        AlgorithmResult res = new TimeDependentDijkstra(g, ScheduleContext.empty())
                .findEarliestArrival(1L, 2L, MONDAY, GtfsTimeUtils.toSeconds("08:00:00"), AlgorithmConfig.defaults());

        assertFalse(res.isFound());
    }

    @Test
    void test05_WaitingTimeCalculation() {
        TransportGraph g = threeNodeGraph();
        addRide(g, 1L, 2L, 101L, 10L, TransportMode.MTC_BUS, "08:05:00", "08:15:00", 1500.0);
        addRide(g, 2L, 3L, 202L, 20L, TransportMode.CHENNAI_METRO, "08:25:00", "08:35:00", 2500.0);

        AlgorithmResult res = new TimeDependentDijkstra(g, ScheduleContext.empty())
                .findEarliestArrival(1L, 3L, MONDAY, GtfsTimeUtils.toSeconds("08:00:00"), AlgorithmConfig.defaults());

        assertTrue(res.isFound());
        // Wait 5 min at stop 1 + 10 min at stop 2 = 900s
        assertEquals(900L, res.getTotalWaitingSeconds());
        assertEquals(1200L, res.getTotalInVehicleSeconds());
        assertEquals(1, res.getTransferCount());
    }

    @Test
    void test06_And_07_MidnightCrossingAndExtendedGtfsTimes() {
        TransportGraph g = threeNodeGraph();
        addRide(g, 1L, 2L, 301L, 10L, TransportMode.MTC_BUS, "23:50:00", "24:15:00", 3000.0);
        addRide(g, 2L, 3L, 301L, 10L, TransportMode.MTC_BUS, "24:20:00", "25:15:00", 4000.0);

        AlgorithmResult res = new TimeDependentDijkstra(g, ScheduleContext.empty())
                .findEarliestArrival(1L, 3L, MONDAY, GtfsTimeUtils.toSeconds("23:45:00"), AlgorithmConfig.defaults());

        assertTrue(res.isFound());
        assertEquals(GtfsTimeUtils.toSeconds("25:15:00"), res.getEarliestArrivalSeconds());
        assertEquals(MONDAY, res.getServiceDate());
        assertEquals(0, res.getTransferCount(), "Same-trip continuation across midnight is 0 transfers.");
    }

    @Test
    void test08_CalendarWeekdayRestrictions() {
        TransportGraph g = twoNodeGraph();
        addRide(g, 1L, 2L, 401L, 10L, TransportMode.SUBURBAN_RAIL, "08:10:00", "08:30:00", 4000.0);

        // Mon-Sat only (Sunday = false)
        ScheduleContext ctx = ScheduleContext.builder()
                .addCalendar(1L, "MON_SAT", new boolean[]{true, true, true, true, true, true, false},
                        LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31))
                .addTripService(401L, 1L, "T401", "MON_SAT", GtfsTimeUtils.toSeconds("08:10:00"))
                .build();

        TimeDependentDijkstra router = new TimeDependentDijkstra(g, ctx);
        assertTrue(router.findEarliestArrival(1L, 2L, MONDAY, GtfsTimeUtils.toSeconds("08:00:00"), AlgorithmConfig.defaults()).isFound());
        assertFalse(router.findEarliestArrival(1L, 2L, SUNDAY, GtfsTimeUtils.toSeconds("08:00:00"), AlgorithmConfig.defaults()).isFound());
    }

    @Test
    void test09_CalendarDateExceptions() {
        TransportGraph g = twoNodeGraph();
        addRide(g, 1L, 2L, 402L, 10L, TransportMode.SUBURBAN_RAIL, "08:10:00", "08:30:00", 4000.0);

        ScheduleContext ctx = ScheduleContext.builder()
                .addCalendar(1L, "WKDAY", new boolean[]{true, true, true, true, true, false, false},
                        LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31))
                .addCalendarDateException(1L, "WKDAY", MONDAY, 2) // Removed on Monday
                .addCalendarDateException(1L, "WKDAY", SUNDAY, 1) // Added on Sunday
                .addTripService(402L, 1L, "T402", "WKDAY", GtfsTimeUtils.toSeconds("08:10:00"))
                .build();

        TimeDependentDijkstra router = new TimeDependentDijkstra(g, ctx);
        assertFalse(router.findEarliestArrival(1L, 2L, MONDAY, GtfsTimeUtils.toSeconds("08:00:00"), AlgorithmConfig.defaults()).isFound());
        assertTrue(router.findEarliestArrival(1L, 2L, SUNDAY, GtfsTimeUtils.toSeconds("08:00:00"), AlgorithmConfig.defaults()).isFound());
    }

    @Test
    void test10_FrequencyExactTimesOne() {
        TransportGraph g = twoNodeGraph();
        // Template trip starts at 06:00:00, takes 10 min
        addRide(g, 1L, 2L, 501L, 10L, TransportMode.CHENNAI_METRO, "06:00:00", "06:10:00", 3000.0);

        ScheduleContext ctx = ScheduleContext.builder()
                .addTripService(501L, 1L, "BLUE_EXACT", "DAILY", GtfsTimeUtils.toSeconds("06:00:00"))
                .addCalendar(1L, "DAILY", new boolean[]{true, true, true, true, true, true, true},
                        LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31))
                .addFrequency(new Frequency(1L, 501L, GtfsTimeUtils.toSeconds("06:00:00"),
                        GtfsTimeUtils.toSeconds("22:00:00"), 600, 1)) // every 10 min exact
                .build();

        // Ready at 08:03:00 -> next exact departure is 08:10:00 -> arrives 08:20:00
        AlgorithmResult res = new TimeDependentDijkstra(g, ctx)
                .findEarliestArrival(1L, 2L, MONDAY, GtfsTimeUtils.toSeconds("08:03:00"), AlgorithmConfig.defaults());

        assertTrue(res.isFound());
        assertEquals(GtfsTimeUtils.toSeconds("08:20:00"), res.getEarliestArrivalSeconds());
        assertFalse(res.getSegments().get(0).frequencyBased(), "exact_times=1 is a scheduled departure.");
    }

    @Test
    void test11_FrequencyExactTimesZero() {
        TransportGraph g = twoNodeGraph();
        addRide(g, 1L, 2L, 502L, 10L, TransportMode.CHENNAI_METRO, "05:00:00", "05:10:00", 3000.0);

        ScheduleContext ctx = ScheduleContext.builder()
                .addTripService(502L, 1L, "BLUE_SU", "SU", GtfsTimeUtils.toSeconds("05:00:00"))
                .addCalendar(1L, "SU", new boolean[]{false, false, false, false, false, false, true},
                        LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31))
                .addFrequency(new Frequency(1L, 502L, GtfsTimeUtils.toSeconds("05:00:00"),
                        GtfsTimeUtils.toSeconds("23:00:00"), 480, 0)) // 8 min headway -> expected wait 240s
                .build();

        // Ready at 08:00:00 -> expected wait 240s -> board 08:04:00 -> arrive 08:14:00
        AlgorithmResult res = new TimeDependentDijkstra(g, ctx)
                .findEarliestArrival(1L, 2L, SUNDAY, GtfsTimeUtils.toSeconds("08:00:00"), AlgorithmConfig.defaults());

        assertTrue(res.isFound());
        assertEquals(GtfsTimeUtils.toSeconds("08:14:00"), res.getEarliestArrivalSeconds());
        assertEquals(240L, res.getTotalWaitingSeconds());
        assertTrue(res.getSegments().get(0).frequencyBased(), "exact_times=0 must be flagged frequencyBased.");
    }

    @Test
    void test12_MinimumTransferTime() {
        TransportGraph g = new TransportGraph();
        g.addNode(new GraphNode(1L, 1L, "S1", "A", 13.00, 80.20, TransportMode.CHENNAI_METRO));
        g.addNode(new GraphNode(2L, 1L, "S2", "B-Blue", 13.01, 80.21, TransportMode.CHENNAI_METRO));
        g.addNode(new GraphNode(3L, 1L, "S3", "B-Green", 13.01, 80.21, TransportMode.CHENNAI_METRO));
        g.addNode(new GraphNode(4L, 1L, "S4", "C", 13.02, 80.22, TransportMode.CHENNAI_METRO));

        addRide(g, 1L, 2L, 601L, 10L, TransportMode.CHENNAI_METRO, "08:00:00", "08:10:00", 1500.0);
        // Official transfer requires 300s (5 min) -> ready at S3 at 08:15:00
        g.addEdge(GraphEdge.builder(2L, 3L, EdgeType.OFFICIAL_TRANSFER)
                .feedId(1L).transferType(2).minimumTransferSeconds(300).travelTimeSeconds(300L)
                .distanceMeters(100.0).verificationLevel("OFFICIAL_GTFS").build());
        // Cannot catch 08:13:00 (too early); must catch 08:16:00
        addRide(g, 3L, 4L, 602L, 20L, TransportMode.CHENNAI_METRO, "08:13:00", "08:23:00", 1500.0);
        addRide(g, 3L, 4L, 603L, 20L, TransportMode.CHENNAI_METRO, "08:16:00", "08:26:00", 1500.0);

        AlgorithmResult res = new TimeDependentDijkstra(g, ScheduleContext.empty())
                .findEarliestArrival(1L, 4L, MONDAY, GtfsTimeUtils.toSeconds("08:00:00"), AlgorithmConfig.defaults());

        assertTrue(res.isFound());
        assertEquals(GtfsTimeUtils.toSeconds("08:26:00"), res.getEarliestArrivalSeconds());
        assertEquals(1, res.getTransferCount());
    }

    @Test
    void test13_ForbiddenTransferNeverAllowed() {
        TransportGraph g = twoNodeGraph();
        g.addEdge(GraphEdge.builder(1L, 2L, EdgeType.OFFICIAL_TRANSFER)
                .feedId(1L).transferType(3).minimumTransferSeconds(60).travelTimeSeconds(60L)
                .distanceMeters(50.0).verificationLevel("OFFICIAL_GTFS").build());

        AlgorithmResult res = new TimeDependentDijkstra(g, ScheduleContext.empty())
                .findEarliestArrival(1L, 2L, MONDAY, GtfsTimeUtils.toSeconds("08:00:00"), AlgorithmConfig.defaults());

        assertFalse(res.isFound(), "Forbidden transfer_type=3 must never be traversed.");
    }

    @Test
    void test14_MaximumTransferRestriction() {
        TransportGraph g = threeNodeGraph();
        addRide(g, 1L, 2L, 701L, 10L, TransportMode.MTC_BUS, "08:00:00", "08:10:00", 1000.0);
        addRide(g, 2L, 3L, 702L, 20L, TransportMode.CHENNAI_METRO, "08:15:00", "08:25:00", 2000.0);

        AlgorithmConfig zeroTransfers = AlgorithmConfig.builder().maxTransfers(0).build();
        AlgorithmConfig oneTransfer = AlgorithmConfig.builder().maxTransfers(1).build();
        TimeDependentDijkstra router = new TimeDependentDijkstra(g, ScheduleContext.empty());

        assertFalse(router.findEarliestArrival(1L, 3L, MONDAY, GtfsTimeUtils.toSeconds("08:00:00"), zeroTransfers).isFound());
        assertTrue(router.findEarliestArrival(1L, 3L, MONDAY, GtfsTimeUtils.toSeconds("08:00:00"), oneTransfer).isFound());
    }

    @Test
    void test15_UnreachableDestination() {
        TransportGraph g = twoNodeGraph(); // No edges connecting 1 -> 2
        AlgorithmResult res = new TimeDependentDijkstra(g, ScheduleContext.empty())
                .findEarliestArrival(1L, 2L, MONDAY, GtfsTimeUtils.toSeconds("08:00:00"), AlgorithmConfig.defaults());
        assertFalse(res.isFound());
    }

    @Test
    void test16_EmptyGraphThrowsRoutingException() {
        TimeDependentDijkstra router = new TimeDependentDijkstra(new TransportGraph(), ScheduleContext.empty());
        assertThrows(RoutingException.class, () ->
                router.findEarliestArrival(1L, 2L, MONDAY, 28800L, AlgorithmConfig.defaults()));
    }

    @Test
    void test17_SourceEqualsDestination() {
        TransportGraph g = twoNodeGraph();
        long dep = GtfsTimeUtils.toSeconds("08:00:00");
        AlgorithmResult res = new TimeDependentDijkstra(g, ScheduleContext.empty())
                .findEarliestArrival(1L, 1L, MONDAY, dep, AlgorithmConfig.defaults());

        assertTrue(res.isFound());
        assertEquals(dep, res.getEarliestArrivalSeconds());
        assertEquals(0L, res.getTotalJourneyDurationSeconds());
        assertTrue(res.getSegments().isEmpty());
    }

    @Test
    void test18_FrequencyWindowBoundaryBeforeAndAfterClose() {
        TransportGraph g = twoNodeGraph();
        addRide(g, 1L, 2L, 801L, 10L, TransportMode.CHENNAI_METRO, "08:00:00", "08:10:00", 2500.0);

        // Window 08:00:00 -> 09:00:00, headway 600s -> expected wait = 300s (5 min)
        ScheduleContext ctx = ScheduleContext.builder()
                .addTripService(801L, 1L, "FREQ_WIN", "DAILY", GtfsTimeUtils.toSeconds("08:00:00"))
                .addCalendar(1L, "DAILY", new boolean[]{true, true, true, true, true, true, true},
                        LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31))
                .addFrequency(new Frequency(1L, 801L, GtfsTimeUtils.toSeconds("08:00:00"),
                        GtfsTimeUtils.toSeconds("09:00:00"), 600, 0))
                .build();

        TimeDependentDijkstra router = new TimeDependentDijkstra(g, ctx);

        // 08:54:00 + 300s wait = 08:59:00 <= 09:00:00 (valid, flagged frequencyBased)
        AlgorithmResult beforeClose = router.findEarliestArrival(
                1L, 2L, MONDAY, GtfsTimeUtils.toSeconds("08:54:00"), AlgorithmConfig.defaults());
        assertTrue(beforeClose.isFound());
        assertEquals(GtfsTimeUtils.toSeconds("09:09:00"), beforeClose.getEarliestArrivalSeconds());
        assertTrue(beforeClose.getSegments().get(0).frequencyBased());

        // 08:56:00 + 300s wait = 09:01:00 > 09:00:00 (exceeds frequency window end -> rejected)
        AlgorithmResult pastClose = router.findEarliestArrival(
                1L, 2L, MONDAY, GtfsTimeUtils.toSeconds("08:56:00"), AlgorithmConfig.defaults());
        assertFalse(pastClose.isFound(), "Estimated boarding past frequency window end must be rejected.");

        // 09:01:00 (after window closed -> rejected)
        AlgorithmResult afterClose = router.findEarliestArrival(
                1L, 2L, MONDAY, GtfsTimeUtils.toSeconds("09:01:00"), AlgorithmConfig.defaults());
        assertFalse(afterClose.isFound());
    }

    @Test
    void test19_InSeatTransferPreservesVehicleContinuationZeroTransferAndZeroWalking() {
        TransportGraph g = threeNodeGraph();
        addRide(g, 1L, 2L, 901L, 10L, TransportMode.CHENNAI_METRO, "08:00:00", "08:10:00", 2000.0);
        // Official in-seat transfer (transfer_type = 4) from trip 901 -> trip 902 at stop 2
        g.addEdge(GraphEdge.builder(2L, 2L, EdgeType.OFFICIAL_TRANSFER)
                .feedId(1L).transferType(4).fromTripPk(901L).toTripPk(902L)
                .minimumTransferSeconds(0).travelTimeSeconds(0L)
                .distanceMeters(0.0).verificationLevel("OFFICIAL_GTFS").build());
        addRide(g, 2L, 3L, 902L, 20L, TransportMode.CHENNAI_METRO, "08:12:00", "08:22:00", 2500.0);

        // Even with maxTransfers = 0 and maxWalkingDistanceMeters = 0, in-seat transfer succeeds!
        AlgorithmConfig strictConfig = AlgorithmConfig.builder()
                .maxTransfers(0)
                .maxWalkingDistanceMeters(0.0)
                .build();

        AlgorithmResult res = new TimeDependentDijkstra(g, ScheduleContext.empty())
                .findEarliestArrival(1L, 3L, MONDAY, GtfsTimeUtils.toSeconds("08:00:00"), strictConfig);

        assertTrue(res.isFound(), "In-seat transfer must succeed even when maxTransfers=0.");
        assertEquals(0, res.getTransferCount(), "In-seat transfer must not increment passenger transfersUsed.");
        assertEquals(0L, res.getTotalWalkingSeconds(), "In-seat transfer must not add walking time.");
        assertEquals(GtfsTimeUtils.toSeconds("08:22:00"), res.getEarliestArrivalSeconds());
    }

    @Test
    void test20_PreviousServiceDaySupportAt0030AndCalendarException() {
        TransportGraph g = twoNodeGraph();
        // Sunday-only late-night trip running at 24:35:00 -> 24:50:00 (which is Monday 00:35 -> 00:50)
        addRide(g, 1L, 2L, 950L, 10L, TransportMode.MTC_BUS, "24:35:00", "24:50:00", 3000.0);

        ScheduleContext sundayOnly = ScheduleContext.builder()
                .addCalendar(1L, "SUN_ONLY", new boolean[]{false, false, false, false, false, false, true},
                        LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31))
                .addTripService(950L, 1L, "SUN_NIGHT", "SUN_ONLY", GtfsTimeUtils.toSeconds("24:35:00"))
                .build();

        // Request on Monday (2026-06-08) at 00:30:00 -> catches Sunday (2026-06-07)'s 24:35 trip!
        LocalDate nextMonday = SUNDAY.plusDays(1);
        AlgorithmResult caught = new TimeDependentDijkstra(g, sundayOnly)
                .findEarliestArrival(1L, 2L, nextMonday, GtfsTimeUtils.toSeconds("00:30:00"), AlgorithmConfig.defaults());
        assertTrue(caught.isFound(), "Post-midnight query at 00:30 must find previous-day 24:35 trip.");
        assertEquals(GtfsTimeUtils.toSeconds("00:50:00"), caught.getEarliestArrivalSeconds());
        assertEquals(300L, caught.getTotalWaitingSeconds());

        // Now add a calendar_dates removal exception on Sunday -> Monday 00:30 must NOT catch it
        ScheduleContext sundayRemoved = ScheduleContext.builder()
                .addCalendar(1L, "SUN_ONLY", new boolean[]{false, false, false, false, false, false, true},
                        LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31))
                .addCalendarDateException(1L, "SUN_ONLY", SUNDAY, 2)
                .addTripService(950L, 1L, "SUN_NIGHT", "SUN_ONLY", GtfsTimeUtils.toSeconds("24:35:00"))
                .build();

        AlgorithmResult blocked = new TimeDependentDijkstra(g, sundayRemoved)
                .findEarliestArrival(1L, 2L, nextMonday, GtfsTimeUtils.toSeconds("00:30:00"), AlgorithmConfig.defaults());
        assertFalse(blocked.isFound(), "Previous-day calendar_dates removal exception must block 00:30 boarding.");
    }

    @Test
    void test21_WalkingDistanceLimitConsistentAcrossOfficialEstimatedAndNonFinite() {
        TransportGraph g = twoNodeGraph();
        // Official walking transfer of 400m
        g.addEdge(GraphEdge.builder(1L, 2L, EdgeType.OFFICIAL_TRANSFER)
                .feedId(1L).transferType(2).minimumTransferSeconds(360).travelTimeSeconds(360L)
                .distanceMeters(400.0).verificationLevel("OFFICIAL_GTFS").build());

        TimeDependentDijkstra router = new TimeDependentDijkstra(g, ScheduleContext.empty());
        // Limit 300m must reject 400m OFFICIAL_TRANSFER
        assertFalse(router.findEarliestArrival(1L, 2L, MONDAY, 28800L,
                AlgorithmConfig.builder().maxWalkingDistanceMeters(300.0).build()).isFound());
        // Limit 500m allows 400m OFFICIAL_TRANSFER
        assertTrue(router.findEarliestArrival(1L, 2L, MONDAY, 28800L,
                AlgorithmConfig.builder().maxWalkingDistanceMeters(500.0).build()).isFound());

        // Non-finite NaN distance must NEVER bypass walking limit
        TransportGraph nanGraph = twoNodeGraph();
        nanGraph.addEdge(GraphEdge.builder(1L, 2L, EdgeType.ESTIMATED_WALKING)
                .feedId(1L).minimumTransferSeconds(120).travelTimeSeconds(120L)
                .distanceMeters(Double.NaN).verificationLevel("ESTIMATED_WALKING").build());
        assertFalse(new TimeDependentDijkstra(nanGraph, ScheduleContext.empty())
                .findEarliestArrival(1L, 2L, MONDAY, 28800L, AlgorithmConfig.defaults()).isFound());
    }

    private static TransportGraph twoNodeGraph() {
        TransportGraph g = new TransportGraph();
        g.addNode(new GraphNode(1L, 1L, "S1", "Stop 1", 13.00, 80.20, TransportMode.MTC_BUS));
        g.addNode(new GraphNode(2L, 1L, "S2", "Stop 2", 13.02, 80.22, TransportMode.MTC_BUS));
        return g;
    }

    private static TransportGraph threeNodeGraph() {
        TransportGraph g = twoNodeGraph();
        g.addNode(new GraphNode(3L, 1L, "S3", "Stop 3", 13.04, 80.24, TransportMode.CHENNAI_METRO));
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
