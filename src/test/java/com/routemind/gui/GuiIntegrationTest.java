package com.routemind.gui;

import com.routemind.algorithm.ScheduleContext;
import com.routemind.graph.EdgeType;
import com.routemind.graph.GraphEdge;
import com.routemind.graph.GraphNode;
import com.routemind.graph.TransportGraph;
import com.routemind.model.TransportMode;
import com.routemind.planner.JourneyRequest;
import com.routemind.planner.JourneyResponse;
import com.routemind.planner.service.JourneyPlanningService;
import com.routemind.utils.GtfsTimeUtils;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Headless-safe JUnit 5 tests for Stage 7 Swing GUI integration (scenarios 1–8):
 * bootstrap error handling, JourneyRequest form construction, invalid inputs,
 * empty source/destination, mode filtering, response display, no-route handling,
 * and dashboard/statistics panel updates.
 */
class GuiIntegrationTest {

    @Test
    void test01_BootstrapHandlesMissingDatabaseGracefullyWithoutCrashing() {
        RouteMindApplication.BootstrapData data = RouteMindApplication.loadBootstrapData();
        assertNotNull(data);
        // Either connected to a live local DB or returned a clean user-friendly error message
        assertTrue(data.graph() != null || data.errorMessage() != null);
    }

    @Test
    void test02_JourneyRequestConstructionFromPlannerPanel() {
        JourneyPlannerPanel panel = new JourneyPlannerPanel();
        GraphNode src = new GraphNode(1L, 1L, "S1", "Central Metro", 13.0819, 80.2728, TransportMode.CHENNAI_METRO);
        GraphNode dst = new GraphNode(2L, 1L, "S2", "Airport Metro", 12.9807, 80.1639, TransportMode.CHENNAI_METRO);

        panel.setAvailableStops(List.of(src, dst));
        panel.setSourceStop(src);
        panel.setDestinationStop(dst);
        panel.setFormDateAndTime("2026-06-01", "08:30:00");
        panel.setSelectedModes(Set.of(TransportMode.CHENNAI_METRO));

        JourneyRequest req = panel.buildRequestFromForm();
        assertEquals(1L, req.getSourceStopPk());
        assertEquals(2L, req.getDestinationStopPk());
        assertEquals(LocalDate.of(2026, 6, 1), req.getTravelDate());
        assertEquals(GtfsTimeUtils.toSeconds("08:30:00"), req.getDepartureTimeSeconds());
        assertEquals(Set.of(TransportMode.CHENNAI_METRO), req.getAllowedModes());
    }

    @Test
    void test03_And_04_InvalidFormInputsAndEmptyStopsRejected() {
        JourneyPlannerPanel panel = new JourneyPlannerPanel();
        // Empty source/destination
        assertThrows(IllegalArgumentException.class, panel::buildRequestFromForm);

        GraphNode src = new GraphNode(1L, 1L, "S1", "A", 13.0, 80.2, TransportMode.MTC_BUS);
        GraphNode dst = new GraphNode(2L, 1L, "S2", "B", 13.1, 80.3, TransportMode.MTC_BUS);
        panel.setSourceStop(src);
        panel.setDestinationStop(dst);

        // Invalid date format
        panel.setFormDateAndTime("not-a-date", "08:00:00");
        assertThrows(IllegalArgumentException.class, panel::buildRequestFromForm);

        // Invalid time format
        panel.setFormDateAndTime("2026-06-01", "99:99");
        assertThrows(IllegalArgumentException.class, panel::buildRequestFromForm);

        // No transport modes selected
        panel.setFormDateAndTime("2026-06-01", "08:00:00");
        panel.setSelectedModes(Set.of());
        assertThrows(IllegalArgumentException.class, panel::buildRequestFromForm);
    }

    @Test
    void test05_To_08_ResponseDisplayNoRouteAndErrorHandling() {
        TransportGraph g = new TransportGraph();
        g.addNode(new GraphNode(1L, 1L, "S1", "Alandur", 13.0042, 80.2015, TransportMode.CHENNAI_METRO));
        g.addNode(new GraphNode(2L, 1L, "S2", "Guindy", 13.0093, 80.2131, TransportMode.CHENNAI_METRO));
        g.addEdge(GraphEdge.builder(1L, 2L, EdgeType.RIDE)
                .tripPk(10L).routePk(1L).feedId(1L).transportMode(TransportMode.CHENNAI_METRO)
                .departureSeconds(30000L).arrivalSeconds(30240L).travelTimeSeconds(240L)
                .distanceMeters(1400.0).verificationLevel("SCHEDULED_GTFS").build());

        JourneyPlanningService service = new JourneyPlanningService(g, ScheduleContext.empty());

        // Valid Metro response displayed in JourneyResultsPanel & JourneyDetailsPanel
        JourneyRequest metroReq = JourneyRequest.builder(1L, 2L, LocalDate.of(2026, 6, 1), 29900L)
                .allowedModes(Set.of(TransportMode.CHENNAI_METRO)).build();
        JourneyResponse foundResp = service.planJourney(metroReq);
        assertTrue(foundResp.isFound());

        JourneyResultsPanel resultsPanel = new JourneyResultsPanel();
        JourneyDetailsPanel detailsPanel = new JourneyDetailsPanel();
        resultsPanel.setOnSelectOption(detailsPanel::displayOption);
        resultsPanel.displayResponse(foundResp);
        assertEquals(1, resultsPanel.getDisplayedCardCount());

        // Mode filter excluding Metro produces no-route response handled cleanly
        JourneyRequest busOnlyReq = JourneyRequest.builder(1L, 2L, LocalDate.of(2026, 6, 1), 29900L)
                .allowedModes(Set.of(TransportMode.MTC_BUS)).build();
        JourneyResponse noRouteResp = service.planJourney(busOnlyReq);
        assertFalse(noRouteResp.isFound());
        resultsPanel.displayResponse(noRouteResp);
        assertEquals(0, resultsPanel.getDisplayedCardCount());

        // DashboardPanel & NetworkStatisticsPanel handle live graph and empty graph cleanly
        DashboardPanel dashboard = new DashboardPanel();
        dashboard.updateMetrics(g, null, "Connected", "Loaded");
        dashboard.updateMetrics(null, null, "Disconnected", "Not Loaded");
    }

    @Test
    void test09_RepeatedReloadGuardAndCredentialSafeErrorSanitization() {
        RouteMindApplication.ReloadCoordinator coordinator = new RouteMindApplication.ReloadCoordinator();
        long gen1 = coordinator.tryBeginReload();
        assertTrue(gen1 > 0);
        assertTrue(coordinator.isInProgress());
        assertTrue(coordinator.isCurrent(gen1));

        // Second simultaneous reload request must be rejected (-1L)
        assertEquals(-1L, coordinator.tryBeginReload());

        // Finishing gen1 unlocks subsequent reload
        coordinator.finishReload(gen1);
        assertFalse(coordinator.isInProgress());
        long gen2 = coordinator.tryBeginReload();
        assertTrue(gen2 > gen1);
        assertFalse(coordinator.isCurrent(gen1), "Previous generation must be recognized as stale.");
        coordinator.finishReload(gen2);

        // Verify password fragments are redacted from error messages
        String sanitized = RouteMindApplication.sanitizeErrorMessage(
                "Access denied for jdbc:mysql://localhost/routemind_db?user=root&password=SuperSecret123");
        assertFalse(sanitized.contains("SuperSecret123"));
        assertTrue(sanitized.contains("password=***"));
    }
}
