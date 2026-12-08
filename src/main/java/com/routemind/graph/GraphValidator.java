package com.routemind.graph;

import com.routemind.utils.GeoUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Memory-efficient validator for {@link TransportGraph}.
 *
 * <p>Uses zero-copy {@link TransportGraph#forEachEdge} traversal and an
 * {@code O(V)} Disjoint-Set Union (Union-Find) algorithm to compute weakly
 * connected components without allocating a duplicate undirected adjacency list.</p>
 *
 * <p>Disconnected components are reported as informational observations rather
 * than automatically invalidating the graph.</p>
 */
public class GraphValidator {

    public enum ValidationMode {
        /** Performs all structural checks plus exact per-node duplicate edge detection (O(max out-degree) memory). */
        FULL,
        /** Performs all structural/integrity checks while explicitly skipping exhaustive duplicate key hashing for peak production speed. */
        LIGHTWEIGHT_PRODUCTION
    }

    private static final Set<String> VALID_TRANSFER_CLASSIFICATIONS = Set.of(
            "OFFICIAL_GTFS",
            "ESTIMATED_WALKING",
            "UNVERIFIED_POTENTIAL"
    );

    public ValidationReport validate(TransportGraph graph) {
        return validate(graph, ValidationMode.FULL);
    }

    public ValidationReport validate(TransportGraph graph, ValidationMode mode) {
        Objects.requireNonNull(graph, "TransportGraph must not be null");
        ValidationMode effectiveMode = (mode != null) ? mode : ValidationMode.FULL;
        boolean checkDuplicates = (effectiveMode == ValidationMode.FULL);

        List<String> invalidEdges = new ArrayList<>();
        List<String> missingOrInvalidMetadata = new ArrayList<>();
        Set<Long> seenNodePks = new HashSet<>(graph.getNodeCount() * 2 + 1);

        // Compact node-index map for O(V) Disjoint-Set Union (Union-Find)
        int nodeCount = graph.getNodeCount();
        Map<Long, Integer> nodeIndex = new HashMap<>(nodeCount * 2 + 1);
        int idx = 0;

        for (GraphNode node : graph.getAllNodes()) {
            if (!seenNodePks.add(node.getStopPk())) {
                missingOrInvalidMetadata.add("Duplicate stopPk detected: " + node.getStopPk());
            } else {
                nodeIndex.put(node.getStopPk(), idx++);
            }
            if (!GeoUtils.isValidCoordinate(node.getLatitude(), node.getLongitude())) {
                missingOrInvalidMetadata.add("Invalid coordinates (" + node.getLatitude() + ", "
                        + node.getLongitude() + ") for stopPk=" + node.getStopPk());
            }
            if (node.getStopName().isBlank() && node.getLocationType() <= 2) {
                missingOrInvalidMetadata.add("Blank stopName for boardable/station stopPk=" + node.getStopPk());
            }
        }

        UnionFind uf = new UnionFind(idx);
        // Reusable per-node set: since structuralKey() includes fromStopPk, duplicates can only
        // occur within the same node's outgoing adjacency list -> O(max out-degree) memory, never O(E).
        Set<String> localNodeEdgeKeys = checkDuplicates ? new HashSet<>() : null;
        long rideEdges = 0L;
        long transferEdges = 0L;
        long duplicateEdges = 0L;

        for (GraphNode fromNode : graph.getAllNodes()) {
            if (checkDuplicates) {
                localNodeEdgeKeys.clear();
            }
            Integer u = nodeIndex.get(fromNode.getStopPk());

            for (GraphEdge edge : graph.getOutgoingEdges(fromNode.getStopPk())) {
                if (checkDuplicates && !localNodeEdgeKeys.add(edge.structuralKey())) {
                    duplicateEdges++;
                }

                Optional<GraphNode> toOpt = graph.getNode(edge.getToStopPk());
                if (edge.getFromStopPk() != fromNode.getStopPk() || toOpt.isEmpty()) {
                    invalidEdges.add("Edge references nonexistent or mismatched node: "
                            + edge.getFromStopPk() + " -> " + edge.getToStopPk());
                    continue;
                }

                GraphNode toNode = toOpt.get();

                // Union endpoints in O(alpha(V)) for weakly connected component counting
                Integer v = nodeIndex.get(edge.getToStopPk());
                if (u != null && v != null) {
                    uf.union(u, v);
                }

                // Distance validation (finite and non-negative)
                double dist = edge.getDistanceMeters();
                if (!Double.isFinite(dist) || dist < 0.0) {
                    invalidEdges.add("Invalid or non-finite distanceMeters=" + dist
                            + " on edge " + edge.getFromStopPk() + " -> " + edge.getToStopPk());
                }

                if (edge.getTravelTimeSeconds() < 0) {
                    invalidEdges.add("Negative travelTimeSeconds=" + edge.getTravelTimeSeconds()
                            + " on edge " + edge.getFromStopPk() + " -> " + edge.getToStopPk());
                }

                if (edge.isRideEdge()) {
                    rideEdges++;
                    validateRideEdge(edge, fromNode, toNode, invalidEdges, missingOrInvalidMetadata);
                } else {
                    transferEdges++;
                    validateTransferEdge(edge, fromNode, toNode, invalidEdges);
                }
            }
        }

        int disconnectedComponents = (idx == 0) ? 0 : uf.getComponentCount();

        return new ValidationReport(
                effectiveMode,
                checkDuplicates,
                nodeCount,
                rideEdges,
                transferEdges,
                invalidEdges,
                duplicateEdges,
                disconnectedComponents,
                missingOrInvalidMetadata
        );
    }

    private static void validateRideEdge(GraphEdge edge, GraphNode fromNode, GraphNode toNode,
                                         List<String> invalidEdges, List<String> missingOrInvalidMetadata) {
        if (edge.getTripPk() == null || edge.getTripPk() <= 0) {
            invalidEdges.add("RIDE edge missing valid tripPk: "
                    + edge.getFromStopPk() + " -> " + edge.getToStopPk());
        }
        if (edge.getRoutePk() == null || edge.getRoutePk() <= 0) {
            invalidEdges.add("RIDE edge missing valid routePk: "
                    + edge.getFromStopPk() + " -> " + edge.getToStopPk());
        }
        if (edge.getTransportMode() == null) {
            missingOrInvalidMetadata.add("RIDE edge missing transportMode for tripPk=" + edge.getTripPk());
        }
        if (edge.getFeedId() <= 0
                || edge.getFeedId() != fromNode.getFeedId()
                || edge.getFeedId() != toNode.getFeedId()) {
            invalidEdges.add("Feed ID mismatch on RIDE edge (edgeFeed=" + edge.getFeedId()
                    + ", fromFeed=" + fromNode.getFeedId() + ", toFeed=" + toNode.getFeedId()
                    + ") for tripPk=" + edge.getTripPk());
        }
        if (edge.getDepartureSeconds() < 0 || edge.getArrivalSeconds() < edge.getDepartureSeconds()) {
            invalidEdges.add("Invalid departure/arrival (" + edge.getDepartureSeconds()
                    + " -> " + edge.getArrivalSeconds() + ") on tripPk=" + edge.getTripPk());
        } else if ((edge.getArrivalSeconds() - edge.getDepartureSeconds()) != edge.getTravelTimeSeconds()) {
            invalidEdges.add("Inconsistent travelTimeSeconds=" + edge.getTravelTimeSeconds()
                    + " vs arrival-departure=" + (edge.getArrivalSeconds() - edge.getDepartureSeconds())
                    + " on tripPk=" + edge.getTripPk());
        }
    }

    private static void validateTransferEdge(GraphEdge edge, GraphNode fromNode, GraphNode toNode,
                                             List<String> invalidEdges) {
        String level = edge.getVerificationLevel();
        if (level == null || !VALID_TRANSFER_CLASSIFICATIONS.contains(level)) {
            invalidEdges.add("Invalid transfer verificationLevel='" + level + "' on edge "
                    + edge.getFromStopPk() + " -> " + edge.getToStopPk());
        } else if (!classificationMatchesEdgeType(edge.getEdgeType(), level)) {
            invalidEdges.add("Transfer EdgeType " + edge.getEdgeType()
                    + " mismatches verificationLevel='" + level + "' on edge "
                    + edge.getFromStopPk() + " -> " + edge.getToStopPk());
        }

        if (edge.getMinimumTransferSeconds() < 0) {
            invalidEdges.add("Negative minimumTransferSeconds=" + edge.getMinimumTransferSeconds()
                    + " on transfer " + edge.getFromStopPk() + " -> " + edge.getToStopPk());
        }

        Integer transferType = edge.getTransferType();
        if (transferType != null) {
            if (transferType < 0 || transferType > 5) {
                invalidEdges.add("Unsupported GTFS transfer_type=" + transferType
                        + " on edge " + edge.getFromStopPk() + " -> " + edge.getToStopPk());
            } else if (transferType == 3) {
                invalidEdges.add("Forbidden GTFS transfer_type=3 present as navigable edge "
                        + edge.getFromStopPk() + " -> " + edge.getToStopPk());
            }
            // Official single-feed GTFS transfers must remain within one feed
            if (edge.getFeedId() != fromNode.getFeedId() || edge.getFeedId() != toNode.getFeedId()) {
                invalidEdges.add("Feed ID mismatch on official GTFS transfer (edgeFeed=" + edge.getFeedId()
                        + ", fromFeed=" + fromNode.getFeedId() + ", toFeed=" + toNode.getFeedId() + ")");
            }
        } else if (edge.getFeedId() != fromNode.getFeedId()) {
            invalidEdges.add("Feed ID mismatch on interchange edge (edgeFeed=" + edge.getFeedId()
                    + ", fromFeed=" + fromNode.getFeedId() + ")");
        }
    }

    private static boolean classificationMatchesEdgeType(EdgeType type, String level) {
        return switch (type) {
            case OFFICIAL_TRANSFER -> "OFFICIAL_GTFS".equals(level);
            case ESTIMATED_WALKING -> "ESTIMATED_WALKING".equals(level);
            case UNVERIFIED_POTENTIAL -> "UNVERIFIED_POTENTIAL".equals(level);
            default -> false;
        };
    }

    /**
     * Compact Disjoint-Set Union (Union-Find) with path compression and union by rank.
     */
    private static final class UnionFind {
        private final int[] parent;
        private final int[] rank;
        private int components;

        UnionFind(int size) {
            this.parent = new int[size];
            this.rank = new int[size];
            this.components = size;
            for (int i = 0; i < size; i++) {
                parent[i] = i;
            }
        }

        int find(int x) {
            while (parent[x] != x) {
                parent[x] = parent[parent[x]];
                x = parent[x];
            }
            return x;
        }

        void union(int a, int b) {
            int ra = find(a);
            int rb = find(b);
            if (ra == rb) {
                return;
            }
            if (rank[ra] < rank[rb]) {
                parent[ra] = rb;
            } else if (rank[ra] > rank[rb]) {
                parent[rb] = ra;
            } else {
                parent[rb] = ra;
                rank[ra]++;
            }
            components--;
        }

        int getComponentCount() {
            return components;
        }
    }

    public static final class ValidationReport {
        private final ValidationMode validationMode;
        private final boolean duplicateDetectionPerformed;
        private final int totalNodes;
        private final long totalRideEdges;
        private final long totalTransferEdges;
        private final List<String> invalidEdges;
        private final long duplicateEdges;
        private final int disconnectedComponents;
        private final List<String> missingOrInvalidMetadata;

        public ValidationReport(ValidationMode validationMode, boolean duplicateDetectionPerformed,
                                int totalNodes, long totalRideEdges, long totalTransferEdges,
                                List<String> invalidEdges, long duplicateEdges,
                                int disconnectedComponents, List<String> missingOrInvalidMetadata) {
            this.validationMode = validationMode;
            this.duplicateDetectionPerformed = duplicateDetectionPerformed;
            this.totalNodes = totalNodes;
            this.totalRideEdges = totalRideEdges;
            this.totalTransferEdges = totalTransferEdges;
            this.invalidEdges = Collections.unmodifiableList(new ArrayList<>(invalidEdges));
            this.duplicateEdges = duplicateEdges;
            this.disconnectedComponents = disconnectedComponents;
            this.missingOrInvalidMetadata = Collections.unmodifiableList(new ArrayList<>(missingOrInvalidMetadata));
        }

        public ValidationMode getValidationMode() {
            return validationMode;
        }

        public boolean isDuplicateDetectionPerformed() {
            return duplicateDetectionPerformed;
        }

        public int getTotalNodes() {
            return totalNodes;
        }

        public long getTotalRideEdges() {
            return totalRideEdges;
        }

        public long getTotalTransferEdges() {
            return totalTransferEdges;
        }

        public List<String> getInvalidEdges() {
            return invalidEdges;
        }

        public long getDuplicateEdges() {
            return duplicateEdges;
        }

        public int getDisconnectedComponents() {
            return disconnectedComponents;
        }

        public List<String> getMissingOrInvalidMetadata() {
            return missingOrInvalidMetadata;
        }

        public boolean isValid() {
            return invalidEdges.isEmpty() && missingOrInvalidMetadata.isEmpty();
        }
    }
}
