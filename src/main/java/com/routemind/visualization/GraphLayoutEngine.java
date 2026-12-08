package com.routemind.visualization;

import com.routemind.graph.EdgeType;
import com.routemind.graph.GraphNode;
import com.routemind.graph.TransportGraph;
import com.routemind.model.TransportMode;
import com.routemind.utils.GeoUtils;
import com.routemind.visualization.model.VisualizationConfig;
import com.routemind.visualization.model.VisualizationEdge;
import com.routemind.visualization.model.VisualizationNode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Deterministic layout engine for {@link TransportGraph}.
 *
 * <p>Uses latitude/longitude geographic-style equirectangular projection for all
 * nodes with valid non-zero WGS84 coordinates (preserving aspect ratio), and a
 * deterministic circular/grid fallback layout ordered by {@code stopPk} for nodes
 * lacking valid coordinates. Also deduplicates visual edges for fast Java2D rendering.</p>
 *
 * <p>Note: This produces a geographic-style network visualization, not a street map.</p>
 */
public class GraphLayoutEngine {

    private static final double WORLD_SIZE = VisualizationConfig.DEFAULT_WORLD_SIZE;
    private static final double MARGIN = 50.0;

    public LayoutResult computeLayout(TransportGraph graph) {
        if (graph == null || graph.getNodeCount() == 0) {
            return new LayoutResult(Map.of(), List.of());
        }

        // Deterministic node ordering by stopPk
        List<GraphNode> sortedNodes = new ArrayList<>(graph.getAllNodes());
        sortedNodes.sort(Comparator.comparingLong(GraphNode::getStopPk));

        List<GraphNode> geoNodes = new ArrayList<>();
        List<GraphNode> fallbackNodes = new ArrayList<>();

        double minLat = Double.POSITIVE_INFINITY, maxLat = Double.NEGATIVE_INFINITY;
        double minLon = Double.POSITIVE_INFINITY, maxLon = Double.NEGATIVE_INFINITY;

        for (GraphNode node : sortedNodes) {
            boolean hasGeo = GeoUtils.isValidCoordinate(node.getLatitude(), node.getLongitude())
                    && !(node.getLatitude() == 0.0 && node.getLongitude() == 0.0);
            if (hasGeo) {
                geoNodes.add(node);
                minLat = Math.min(minLat, node.getLatitude());
                maxLat = Math.max(maxLat, node.getLatitude());
                minLon = Math.min(minLon, node.getLongitude());
                maxLon = Math.max(maxLon, node.getLongitude());
            } else {
                fallbackNodes.add(node);
            }
        }

        Map<Long, VisualizationNode> positioned = new LinkedHashMap<>(sortedNodes.size() * 2);
        double usable = WORLD_SIZE - (2.0 * MARGIN);

        if (!geoNodes.isEmpty()) {
            double midLatRad = Math.toRadians((minLat + maxLat) / 2.0);
            double cosLat = Math.max(0.1, Math.cos(midLatRad));
            double spanLon = Math.max(1e-6, (maxLon - minLon) * cosLat);
            double spanLat = Math.max(1e-6, maxLat - minLat);
            double scale = usable / Math.max(spanLon, spanLat);

            double xOffset = MARGIN + (usable - spanLon * scale) / 2.0;
            double yOffset = MARGIN + (usable - spanLat * scale) / 2.0;

            for (GraphNode node : geoNodes) {
                double x = xOffset + ((node.getLongitude() - minLon) * cosLat) * scale;
                // Invert Y so north is up in screen coordinates
                double y = yOffset + (maxLat - node.getLatitude()) * scale;
                positioned.put(node.getStopPk(), new VisualizationNode(node, x, y, true));
            }
        }

        // Deterministic circular/grid fallback for nodes with missing/invalid coordinates
        if (!fallbackNodes.isEmpty()) {
            int n = fallbackNodes.size();
            double cx = WORLD_SIZE / 2.0;
            double cy = WORLD_SIZE / 2.0;
            double radius = usable * 0.42;
            for (int i = 0; i < n; i++) {
                GraphNode node = fallbackNodes.get(i);
                double angle = (2.0 * Math.PI * i) / Math.max(1, n);
                double x = cx + radius * Math.cos(angle);
                double y = cy + radius * Math.sin(angle);
                positioned.put(node.getStopPk(), new VisualizationNode(node, x, y, false));
            }
        }

        // Deduplicate visual edges while preserving edgeType, transportMode, AND verificationLevel
        Map<String, EdgeAccumulator> edgeMap = new HashMap<>();
        graph.forEachEdge(edge -> {
            String key = edge.getFromStopPk() + "|" + edge.getToStopPk()
                    + "|" + edge.getEdgeType() + "|" + edge.getTransportMode()
                    + "|" + edge.getVerificationLevel();
            EdgeAccumulator acc = edgeMap.get(key);
            if (acc == null) {
                edgeMap.put(key, new EdgeAccumulator(
                        edge.getFromStopPk(), edge.getToStopPk(),
                        edge.getEdgeType(), edge.getTransportMode(), edge.getVerificationLevel()));
            } else {
                acc.count++;
            }
        });

        List<VisualizationEdge> visEdges = new ArrayList<>(edgeMap.size());
        for (EdgeAccumulator acc : edgeMap.values()) {
            visEdges.add(new VisualizationEdge(
                    acc.fromStopPk, acc.toStopPk, acc.edgeType,
                    acc.mode, acc.verificationLevel, acc.count));
        }

        return new LayoutResult(positioned, visEdges);
    }

    private static final class EdgeAccumulator {
        final long fromStopPk;
        final long toStopPk;
        final EdgeType edgeType;
        final TransportMode mode;
        final String verificationLevel;
        int count = 1;

        EdgeAccumulator(long fromStopPk, long toStopPk, EdgeType edgeType,
                        TransportMode mode, String verificationLevel) {
            this.fromStopPk = fromStopPk;
            this.toStopPk = toStopPk;
            this.edgeType = edgeType;
            this.mode = mode;
            this.verificationLevel = verificationLevel;
        }
    }

    public static final class LayoutResult {
        private final Map<Long, VisualizationNode> nodesByStopPk;
        private final List<VisualizationEdge> edges;

        public LayoutResult(Map<Long, VisualizationNode> nodesByStopPk, List<VisualizationEdge> edges) {
            this.nodesByStopPk = Collections.unmodifiableMap(nodesByStopPk);
            this.edges = Collections.unmodifiableList(edges);
        }

        public Map<Long, VisualizationNode> getNodesByStopPk() {
            return nodesByStopPk;
        }

        public List<VisualizationEdge> getEdges() {
            return edges;
        }
    }
}
