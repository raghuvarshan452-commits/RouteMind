package com.routemind.integration;

import com.routemind.algorithm.ScheduleContext;
import com.routemind.graph.EdgeType;
import com.routemind.graph.GraphBuilder;
import com.routemind.graph.GraphNode;
import com.routemind.graph.GraphValidator;
import com.routemind.graph.TransportGraph;
import com.routemind.graph.repository.GraphRepository;
import com.routemind.gui.JourneyDetailsPanel;
import com.routemind.gui.JourneyPlannerPanel;
import com.routemind.gui.JourneyResultsPanel;
import com.routemind.gui.RouteMindApplication;
import com.routemind.model.Frequency;
import com.routemind.model.TransportMode;
import com.routemind.planner.JourneyLeg;
import com.routemind.planner.JourneyOption;
import com.routemind.planner.JourneyRanking;
import com.routemind.planner.JourneyRequest;
import com.routemind.planner.JourneyResponse;
import com.routemind.planner.JourneySummary;
import com.routemind.planner.service.JourneyPlanningService;
import com.routemind.planner.service.JourneyValidationService;
import com.routemind.planner.service.TransferPlanningService;
import com.routemind.visualization.GraphInteractionHandler;
import com.routemind.visualization.GraphLayoutEngine;
import com.routemind.visualization.GraphRenderer;
import com.routemind.visualization.RouteHighlighter;
import com.routemind.visualization.TransportGraphPanel;
import com.routemind.visualization.model.VisualizationConfig;
import org.junit.jupiter.api.Test;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * End-to-end Stage 9 integration test verifying the complete RouteMind pipeline
 * from GraphBuilder -> TransportGraph -> GraphValidator -> TimeDependentDijkstra
 * -> JourneyPlanningService -> JourneyValidationService -> Swing UI Panels
 * -> Java2D Visualization & RouteHighlighter (headless-safe).
 */
class RouteMindEndToEndIntegrationTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 12, 7);
    private static final LocalDate SUNDAY = LocalDate.of(2026, 12, 6);

    @Test
    void testFullMultimodalPipelineBusMetroSuburbanToVisualization() {
        GraphBuilder.BuildResult built = buildChennaiMultimodalFixture();
        TransportGraph graph = built.graph();

        // 1. Graph validation in both FULL and LIGHTWEIGHT_PRODUCTION modes
        GraphValidator validator = new GraphValidator();
        GraphValidator.ValidationReport fullReport = validator.validate(graph, GraphValidator.ValidationMode.FULL);
        GraphValidator.ValidationReport lightReport = validator.validate(graph, GraphValidator.ValidationMode.LIGHTWEIGHT_PRODUCTION);
        assertTrue(fullReport.isValid(), "FULL validation must pass on clean multimodal graph");
        assertTrue(lightReport.isValid(), "LIGHTWEIGHT_PRODUCTION validation must pass");
        assertEquals(6, graph.getNodeCount());

        // 2. Schedule context with active weekday calendar + route metadata
        ScheduleContext ctx = buildScheduleContext();

        // 3. Plan multimodal journey: Bus (S1->S2) -> Official Transfer (S2->S3) -> Metro (S3->S4) -> Est. Walk (S4->S5) -> Rail (S5->S6)
        JourneyPlanningService service = new JourneyPlanningService(graph, ctx);
        JourneyRequest req = JourneyRequest.builder(1L, 6L, MONDAY, 8 * 3600L)
                .allowedModes(EnumSet.of(TransportMode.MTC_BUS, TransportMode.CHENNAI_METRO, TransportMode.SUBURBAN_RAIL))
                .maxTransfers(3)
                .maxWalkingDistanceMeters(600.0)
                .estimatedWalkingEnabled(true)
                .ranking(JourneyRanking.FASTEST)
                .build();

        JourneyResponse response = service.planJourney(req);
        assertTrue(response.isFound(), "Multimodal journey must be found");
        assertFalse(response.getOptions().isEmpty());

        JourneyOption best = response.getOptions().get(0);
        assertEquals(Set.of(TransportMode.MTC_BUS, TransportMode.CHENNAI_METRO, TransportMode.SUBURBAN_RAIL),
                best.getSummary().getTransportModesUsed());
        assertEquals(2, best.getSummary().getTotalTransfers());

        // 4. Independent JourneyValidationService verification (calendar + summary + consecutive edges)
        JourneyValidationService validationService = new JourneyValidationService(graph, new TransferPlanningService(), ctx);
        List<String> violations = validationService.validate(best, req);
        assertTrue(violations.isEmpty(), "Expected zero validation violations, got: " + violations);

        // 5. Headless Swing panels (JourneyPlannerPanel, JourneyResultsPanel, JourneyDetailsPanel)
        JourneyPlannerPanel plannerPanel = new JourneyPlannerPanel();
        plannerPanel.setPlanningService(service);
        plannerPanel.setAvailableStops(graph.getAllNodes());
        plannerPanel.setSourceStop(graph.getNode(1L).orElseThrow());
        plannerPanel.setDestinationStop(graph.getNode(6L).orElseThrow());
        plannerPanel.setFormDateAndTime("2026-12-07", "08:00:00");
        JourneyRequest formReq = plannerPanel.buildRequestFromForm();
        assertEquals(1L, formReq.getSourceStopPk());
        assertEquals(6L, formReq.getDestinationStopPk());
        plannerPanel.cancelPendingTasks();

        JourneyResultsPanel resultsPanel = new JourneyResultsPanel();
        resultsPanel.displayResponse(response);
        JourneyDetailsPanel detailsPanel = new JourneyDetailsPanel();
        detailsPanel.displayOption(best);

        // 6. Java2D Visualization + RouteHighlighter + Offscreen Render
        GraphLayoutEngine layoutEngine = new GraphLayoutEngine();
        GraphLayoutEngine.LayoutResult layout = layoutEngine.computeLayout(graph);
        assertEquals(6, layout.getNodesByStopPk().size());

        RouteHighlighter highlighter = new RouteHighlighter();
        highlighter.highlightJourney(best, graph);
        assertTrue(highlighter.hasActiveHighlight());
        assertFalse(highlighter.hasInconsistencies(), "Highlighted multimodal route must have zero inconsistencies");
        assertTrue(highlighter.getHighlightedSegments().stream().anyMatch(s -> s.edgeType() == EdgeType.OFFICIAL_TRANSFER));
        assertTrue(highlighter.getHighlightedSegments().stream().anyMatch(s -> s.edgeType() == EdgeType.ESTIMATED_WALKING));

        BufferedImage img = new BufferedImage(800, 600, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        try {
            GraphRenderer renderer = new GraphRenderer();
            GraphInteractionHandler interaction = new GraphInteractionHandler();
            interaction.indexNodes(layout.getNodesByStopPk().values());
            interaction.fitToViewport(layout.getNodesByStopPk().values(), 800, 600);
            renderer.render(g2, 800, 600, layout, new VisualizationConfig(), interaction, highlighter);
        } finally {
            g2.dispose();
        }

        // Clean shutdown check on TransportGraphPanel
        TransportGraphPanel graphPanel = new TransportGraphPanel();
        graphPanel.cancelPendingTasks();
    }

    @Test
    void testValidationRejectsInactiveCalendarAndSummaryMismatch() {
        GraphBuilder.BuildResult built = buildChennaiMultimodalFixture();
        TransportGraph graph = built.graph();
        ScheduleContext ctx = buildScheduleContext();

        JourneyPlanningService service = new JourneyPlanningService(graph, ctx);
        JourneyRequest mondayReq = JourneyRequest.builder(1L, 2L, MONDAY, 8 * 3600L).build();
        JourneyResponse mondayResp = service.planJourney(mondayReq);
        assertTrue(mondayResp.isFound());

        JourneyOption mondayOption = mondayResp.getOptions().get(0);
        JourneyValidationService validator = new JourneyValidationService(graph, new TransferPlanningService(), ctx);

        // Re-validating Monday's weekday-only bus option against Sunday must fail calendar check
        JourneyRequest sundayReq = JourneyRequest.builder(1L, 2L, SUNDAY, 8 * 3600L).build();
        List<String> calendarViolations = validator.validate(mondayOption, sundayReq);
        assertTrue(calendarViolations.stream().anyMatch(v -> v.contains("does not operate on")),
                "Must reject trip that does not operate on requested date");

        // Tampered summary (wrong totalJourneySeconds) must be caught
        JourneySummary badSummary = new JourneySummary(
                mondayOption.getSummary().getDepartureSeconds(),
                mondayOption.getSummary().getArrivalSeconds(),
                999999L,
                mondayOption.getSummary().getTotalTravelSeconds(),
                mondayOption.getSummary().getTotalWaitingSeconds(),
                mondayOption.getSummary().getTotalWalkingSeconds(),
                mondayOption.getSummary().getTotalTransfers(),
                mondayOption.getSummary().getTransportModesUsed(),
                mondayOption.getSummary().getEstimatedDistanceMeters(),
                mondayOption.getSummary().getFareStatusNote()
        );
        JourneyOption tampered = new JourneyOption("Tampered", mondayOption.getLegs(), badSummary, "sig");
        List<String> summaryViolations = validator.validate(tampered, mondayReq);
        assertTrue(summaryViolations.stream().anyMatch(v -> v.contains("totalJourneySeconds")),
                "Must detect summary vs legs duration mismatch");
    }

    @Test
    void testFrequencyAndPostMidnightEndToEnd() {
        GraphBuilder.BuildResult built = buildChennaiMultimodalFixture();
        TransportGraph graph = built.graph();

        // Add Sunday frequency rule on Metro trip 200 (exact_times=0)
        ScheduleContext.Builder sb = ScheduleContext.builder()
                .addCalendar(2L, "CMRL_SUN", new boolean[]{false, false, false, false, false, false, true},
                        LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31))
                .addTripService(200L, 2L, "M_T200", "CMRL_SUN", 8 * 3600L + 15 * 60L)
                .addFrequency(new Frequency(2L, 200L, 8 * 3600L, 12 * 3600L, 600, 0))
                .addRouteInfo(20L, "Blue", "Airport - Wimco Nagar", TransportMode.CHENNAI_METRO);
        ScheduleContext ctx = sb.build();

        JourneyPlanningService service = new JourneyPlanningService(graph, ctx);
        JourneyRequest req = JourneyRequest.builder(3L, 4L, SUNDAY, 9 * 3600L)
                .allowedModes(EnumSet.of(TransportMode.CHENNAI_METRO))
                .build();

        JourneyResponse resp = service.planJourney(req);
        assertTrue(resp.isFound(), "Sunday frequency-based Metro leg must be found");
        JourneyLeg metroLeg = resp.getOptions().get(0).getLegs().get(0);
        assertTrue(metroLeg.isFrequencyBased(), "exact_times=0 frequency leg must be flagged frequencyBased");
    }

    @Test
    void testCredentialSanitizationAndReloadCoordinatorLifecycle() {
        String raw = "Access denied for jdbc:mysql://localhost:3306/routemind_db?user=root&password=SuperSecret123;pwd=abc";
        String sanitized = RouteMindApplication.sanitizeErrorMessage(raw);
        assertFalse(sanitized.contains("SuperSecret123"));
        assertFalse(sanitized.contains("abc"));
        assertTrue(sanitized.contains("password=***"));

        RouteMindApplication.ReloadCoordinator coord = new RouteMindApplication.ReloadCoordinator();
        long gen1 = coord.tryBeginReload();
        assertTrue(gen1 > 0);
        assertEquals(-1L, coord.tryBeginReload(), "Overlapping reload must be rejected");
        coord.finishReload(gen1);
        long gen2 = coord.tryBeginReload();
        assertTrue(gen2 > gen1);
        assertFalse(coord.isCurrent(gen1));
        assertTrue(coord.isCurrent(gen2));
        coord.finishReload(gen2);
    }

    private GraphBuilder.BuildResult buildChennaiMultimodalFixture() {
        List<GraphRepository.ActiveFeed> feeds = List.of(
                new GraphRepository.ActiveFeed(1L, "MTC", "MTC Bus", "1.0"),
                new GraphRepository.ActiveFeed(2L, "CMRL", "Chennai Metro", "1.0"),
                new GraphRepository.ActiveFeed(3L, "SR", "Suburban Rail", "1.0")
        );

        List<GraphNode> nodes = List.of(
                new GraphNode(1L, 1L, "MTC_1", "Broadway Bus Terminus", 13.0880, 80.2830, TransportMode.MTC_BUS, 0, null),
                new GraphNode(2L, 1L, "MTC_2", "Central Bus Stop", 13.0825, 80.2750, TransportMode.MTC_BUS, 0, null),
                new GraphNode(3L, 2L, "CMRL_1", "Puratchi Thalaivar Dr. M.G.R. Central Metro", 13.0820, 80.2755, TransportMode.CHENNAI_METRO, 0, null),
                new GraphNode(4L, 2L, "CMRL_2", "Guindy Metro", 13.0090, 80.2130, TransportMode.CHENNAI_METRO, 0, null),
                new GraphNode(5L, 3L, "SR_1", "Guindy Railway Station", 13.0085, 80.2136, TransportMode.SUBURBAN_RAIL, 0, null),
                new GraphNode(6L, 3L, "SR_2", "Tambaram Railway Station", 12.9255, 80.1170, TransportMode.SUBURBAN_RAIL, 0, null)
        );

        List<GraphRepository.StopTimeRow> stopTimes = List.of(
                // MTC Bus Trip 100: S1 (08:02) -> S2 (08:10)
                new GraphRepository.StopTimeRow(1L, 100L, 10L, TransportMode.MTC_BUS, 1L, 1, 8 * 3600L + 120L, 8 * 3600L + 120L),
                new GraphRepository.StopTimeRow(1L, 100L, 10L, TransportMode.MTC_BUS, 2L, 2, 8 * 3600L + 600L, 8 * 3600L + 600L),
                // CMRL Metro Trip 200: S3 (08:15) -> S4 (08:30)
                new GraphRepository.StopTimeRow(2L, 200L, 20L, TransportMode.CHENNAI_METRO, 3L, 1, 8 * 3600L + 900L, 8 * 3600L + 900L),
                new GraphRepository.StopTimeRow(2L, 200L, 20L, TransportMode.CHENNAI_METRO, 4L, 2, 8 * 3600L + 1800L, 8 * 3600L + 1800L),
                // SR Suburban Rail Trip 300: S5 (08:36) -> S6 (08:55)
                new GraphRepository.StopTimeRow(3L, 300L, 30L, TransportMode.SUBURBAN_RAIL, 5L, 1, 8 * 3600L + 2160L, 8 * 3600L + 2160L),
                new GraphRepository.StopTimeRow(3L, 300L, 30L, TransportMode.SUBURBAN_RAIL, 6L, 2, 8 * 3600L + 3300L, 8 * 3600L + 3300L)
        );

        List<GraphRepository.OfficialTransferRow> officialTransfers = List.of();
        List<GraphRepository.InterchangeRow> interchanges = List.of(
                new GraphRepository.InterchangeRow(1L, 2L, 3L, "OFFICIAL_GTFS", 180, 100.0),
                new GraphRepository.InterchangeRow(2L, 4L, 5L, "ESTIMATED_WALKING", 180, 120.0)
        );

        GraphBuilder builder = new GraphBuilder(null);
        return builder.build(feeds, nodes, consumer -> stopTimes.forEach(consumer), officialTransfers, interchanges);
    }

    private ScheduleContext buildScheduleContext() {
        boolean[] weekdays = new boolean[]{true, true, true, true, true, false, false};
        LocalDate start = LocalDate.of(2026, 1, 1);
        LocalDate end = LocalDate.of(2026, 12, 31);
        return ScheduleContext.builder()
                .addCalendar(1L, "MTC_WD", weekdays, start, end)
                .addCalendar(2L, "CMRL_WD", weekdays, start, end)
                .addCalendar(3L, "SR_WD", weekdays, start, end)
                .addTripService(100L, 1L, "B_100", "MTC_WD", 8 * 3600L + 120L)
                .addTripService(200L, 2L, "M_200", "CMRL_WD", 8 * 3600L + 900L)
                .addTripService(300L, 3L, "R_300", "SR_WD", 8 * 3600L + 2160L)
                .addRouteInfo(10L, "21G", "Broadway - Central", TransportMode.MTC_BUS)
                .addRouteInfo(20L, "Blue", "Central Metro - Guindy Metro", TransportMode.CHENNAI_METRO)
                .addRouteInfo(30L, "Beach-TBM", "Chennai Beach - Tambaram", TransportMode.SUBURBAN_RAIL)
                .build();
    }
}
