package com.routemind.visualization;

import com.routemind.visualization.model.VisualizationConfig;
import com.routemind.visualization.model.VisualizationNode;

import java.awt.geom.Point2D;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Manages viewport zoom, pan offsets, world/screen coordinate transforms,
 * spatial-grid-accelerated node hit testing, hover state, and selection state
 * for {@link TransportGraphPanel}.
 */
public class GraphInteractionHandler {

    private static final double SPATIAL_CELL_SIZE = 25.0;

    private double zoom = 1.0;
    private double panX = 0.0;
    private double panY = 0.0;
    private Long hoveredStopPk;
    private Long selectedStopPk;

    /** Uniform 2D spatial grid built off-EDT/on-layout-load for O(1) average hit testing. */
    private Map<Long, List<VisualizationNode>> spatialGrid = Map.of();

    public double getZoom() {
        return zoom;
    }

    public double getPanX() {
        return panX;
    }

    public double getPanY() {
        return panY;
    }

    public Long getHoveredStopPk() {
        return hoveredStopPk;
    }

    public void setHoveredStopPk(Long hoveredStopPk) {
        this.hoveredStopPk = hoveredStopPk;
    }

    public Long getSelectedStopPk() {
        return selectedStopPk;
    }

    public void setSelectedStopPk(Long selectedStopPk) {
        this.selectedStopPk = selectedStopPk;
    }

    /**
     * Rebuilds the uniform 2D spatial grid index for fast hit testing (called once
     * after layout calculation, never inside {@code paintComponent()}).
     */
    public void indexNodes(Collection<VisualizationNode> nodes) {
        if (nodes == null || nodes.isEmpty()) {
            this.spatialGrid = Map.of();
            return;
        }
        Map<Long, List<VisualizationNode>> grid = new HashMap<>(nodes.size());
        for (VisualizationNode node : nodes) {
            long cellKey = packCellKey(cellCoord(node.getX()), cellCoord(node.getY()));
            grid.computeIfAbsent(cellKey, k -> new ArrayList<>(4)).add(node);
        }
        this.spatialGrid = grid;
    }

    public Point2D worldToScreen(double worldX, double worldY) {
        return new Point2D.Double(worldX * zoom + panX, worldY * zoom + panY);
    }

    public Point2D screenToWorld(double screenX, double screenY) {
        return new Point2D.Double((screenX - panX) / zoom, (screenY - panY) / zoom);
    }

    public void zoomAt(double factor, double anchorScreenX, double anchorScreenY) {
        double oldZoom = this.zoom;
        double newZoom = Math.max(VisualizationConfig.MIN_ZOOM,
                Math.min(VisualizationConfig.MAX_ZOOM, oldZoom * factor));
        if (Math.abs(newZoom - oldZoom) < 1e-9) {
            return;
        }
        double worldX = (anchorScreenX - panX) / oldZoom;
        double worldY = (anchorScreenY - panY) / oldZoom;
        this.zoom = newZoom;
        this.panX = anchorScreenX - (worldX * newZoom);
        this.panY = anchorScreenY - (worldY * newZoom);
    }

    public void panBy(double deltaScreenX, double deltaScreenY) {
        this.panX += deltaScreenX;
        this.panY += deltaScreenY;
    }

    public void resetView() {
        this.zoom = 1.0;
        this.panX = 0.0;
        this.panY = 0.0;
    }

    public void fitToViewport(Collection<VisualizationNode> nodes, int viewportWidth, int viewportHeight) {
        if (nodes == null || nodes.isEmpty() || viewportWidth <= 0 || viewportHeight <= 0) {
            resetView();
            return;
        }
        double minX = Double.POSITIVE_INFINITY, maxX = Double.NEGATIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;
        for (VisualizationNode n : nodes) {
            minX = Math.min(minX, n.getX());
            maxX = Math.max(maxX, n.getX());
            minY = Math.min(minY, n.getY());
            maxY = Math.max(maxY, n.getY());
        }
        double pad = 32.0;
        double spanX = Math.max(1.0, maxX - minX);
        double spanY = Math.max(1.0, maxY - minY);
        double fitZoom = Math.min((viewportWidth - 2 * pad) / spanX, (viewportHeight - 2 * pad) / spanY);
        this.zoom = Math.max(VisualizationConfig.MIN_ZOOM, Math.min(VisualizationConfig.MAX_ZOOM, fitZoom));
        double contentW = spanX * this.zoom;
        double contentH = spanY * this.zoom;
        this.panX = (viewportWidth - contentW) / 2.0 - (minX * this.zoom);
        this.panY = (viewportHeight - contentH) / 2.0 - (minY * this.zoom);
    }

    /**
     * Finds the closest visible {@link VisualizationNode} within {@code hitRadiusPixels}
     * of a screen coordinate using the spatial grid when indexed, or linear fallback otherwise.
     */
    public VisualizationNode findNodeAt(Collection<VisualizationNode> nodes,
                                        VisualizationConfig config,
                                        double screenX, double screenY,
                                        double hitRadiusPixels) {
        if (nodes == null || nodes.isEmpty()) {
            return null;
        }
        double bestDistSq = hitRadiusPixels * hitRadiusPixels;
        VisualizationNode best = null;

        if (!spatialGrid.isEmpty()) {
            Point2D worldPt = screenToWorld(screenX, screenY);
            double worldRadius = hitRadiusPixels / Math.max(1e-6, zoom);
            int minCx = cellCoord(worldPt.getX() - worldRadius);
            int maxCx = cellCoord(worldPt.getX() + worldRadius);
            int minCy = cellCoord(worldPt.getY() - worldRadius);
            int maxCy = cellCoord(worldPt.getY() + worldRadius);

            for (int cx = minCx; cx <= maxCx; cx++) {
                for (int cy = minCy; cy <= maxCy; cy++) {
                    List<VisualizationNode> bucket = spatialGrid.get(packCellKey(cx, cy));
                    if (bucket == null) {
                        continue;
                    }
                    for (VisualizationNode n : bucket) {
                        if (config != null && !config.isModeVisible(n.getGraphNode().getTransportMode())) {
                            continue;
                        }
                        Point2D p = worldToScreen(n.getX(), n.getY());
                        double dx = p.getX() - screenX;
                        double dy = p.getY() - screenY;
                        double d2 = dx * dx + dy * dy;
                        if (d2 <= bestDistSq) {
                            bestDistSq = d2;
                            best = n;
                        }
                    }
                }
            }
            return best;
        }

        // Linear fallback when indexNodes() was not called
        for (VisualizationNode n : nodes) {
            if (config != null && !config.isModeVisible(n.getGraphNode().getTransportMode())) {
                continue;
            }
            Point2D p = worldToScreen(n.getX(), n.getY());
            double dx = p.getX() - screenX;
            double dy = p.getY() - screenY;
            double d2 = dx * dx + dy * dy;
            if (d2 <= bestDistSq) {
                bestDistSq = d2;
                best = n;
            }
        }
        return best;
    }

    private static int cellCoord(double worldCoord) {
        return (int) Math.floor(worldCoord / SPATIAL_CELL_SIZE);
    }

    private static long packCellKey(int cx, int cy) {
        return (((long) cx) << 32) | (cy & 0xFFFFFFFFL);
    }
}
