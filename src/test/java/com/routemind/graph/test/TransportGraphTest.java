package com.routemind.graph.test;

import com.routemind.graph.EdgeType;
import com.routemind.graph.GraphEdge;
import com.routemind.graph.GraphNode;
import com.routemind.graph.TransportGraph;
import com.routemind.model.TransportMode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link TransportGraph} core operations: node insertion,
 * duplicate handling, directed edge addition, endpoint validation,
 * immutability of views, and empty graph behavior.
 */
class TransportGraphTest {

    @Test
    void shouldHandleEmptyGraphCleanly() {
        TransportGraph graph = new TransportGraph();
        assertEquals(0, graph.getNodeCount());
        assertEquals(0L, graph.getEdgeCount());
        assertTrue(graph.getAllNodes().isEmpty());
        assertTrue(graph.getAllEdges().isEmpty());
        assertTrue(graph.getOutgoingEdges(999L).isEmpty());
        assertFalse(graph.containsNode(1L));
    }

    @Test
    void shouldAddNodesAndRejectDuplicatesByStopPkOnly() {
        TransportGraph graph = new TransportGraph();
        GraphNode busStop = new GraphNode(10L, 1L, "100", "Central", 13.0827, 80.2707, TransportMode.MTC_BUS);
        GraphNode duplicatePk = new GraphNode(10L, 1L, "100", "Central Dup", 13.0827, 80.2707, TransportMode.MTC_BUS);
        // Same name, coordinates, and gtfsStopId in a DIFFERENT feed must remain a distinct node
        GraphNode metroStop = new GraphNode(20L, 2L, "100", "Central", 13.0827, 80.2707, TransportMode.CHENNAI_METRO);

        assertTrue(graph.addNode(busStop));
        assertFalse(graph.addNode(duplicatePk), "Duplicate stopPk must not be added twice.");
        assertTrue(graph.addNode(metroStop), "Distinct stopPk in another feed must remain separate.");

        assertEquals(2, graph.getNodeCount());
        assertEquals("Central", graph.getNode(10L).orElseThrow().getStopName());
        assertEquals(2L, graph.getNode(20L).orElseThrow().getFeedId());
    }

    @Test
    void shouldAddDirectedEdgesAndRetrieveOutgoingEdges() {
        TransportGraph graph = new TransportGraph();
        graph.addNode(new GraphNode(1L, 1L, "S1", "Alandur", 13.0042, 80.2015, TransportMode.CHENNAI_METRO));
        graph.addNode(new GraphNode(2L, 1L, "S2", "Guindy", 13.0093, 80.2131, TransportMode.CHENNAI_METRO));

        GraphEdge edge = GraphEdge.builder(1L, 2L, EdgeType.RIDE)
                .tripPk(101L)
                .routePk(5L)
                .feedId(1L)
                .transportMode(TransportMode.CHENNAI_METRO)
                .departureSeconds(28800L)
                .arrivalSeconds(29040L)
                .travelTimeSeconds(240L)
                .distanceMeters(1380.0)
                .verificationLevel("SCHEDULED_GTFS")
                .build();

        graph.addEdge(edge);

        assertEquals(1L, graph.getEdgeCount());
        List<GraphEdge> from1 = graph.getOutgoingEdges(1L);
        assertEquals(1, from1.size());
        assertEquals(2L, from1.get(0).getToStopPk());
        // Directed: reverse direction must have no edges
        assertTrue(graph.getOutgoingEdges(2L).isEmpty());
        // Returned collections must be unmodifiable
        assertThrows(UnsupportedOperationException.class, () -> from1.add(edge));
    }

    @Test
    void shouldRejectEdgesWithMissingEndpoints() {
        TransportGraph graph = new TransportGraph();
        graph.addNode(new GraphNode(1L, 1L, "S1", "Central", 13.0827, 80.2707, TransportMode.MTC_BUS));

        GraphEdge missingTo = GraphEdge.builder(1L, 999L, EdgeType.OFFICIAL_TRANSFER)
                .feedId(1L)
                .minimumTransferSeconds(180)
                .travelTimeSeconds(180L)
                .verificationLevel("OFFICIAL_GTFS")
                .build();

        GraphEdge missingFrom = GraphEdge.builder(888L, 1L, EdgeType.OFFICIAL_TRANSFER)
                .feedId(1L)
                .minimumTransferSeconds(180)
                .travelTimeSeconds(180L)
                .verificationLevel("OFFICIAL_GTFS")
                .build();

        assertThrows(IllegalArgumentException.class, () -> graph.addEdge(missingTo));
        assertThrows(IllegalArgumentException.class, () -> graph.addEdge(missingFrom));
        assertEquals(0L, graph.getEdgeCount());
    }
}
