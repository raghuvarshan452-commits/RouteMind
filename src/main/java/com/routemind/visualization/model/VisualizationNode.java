package com.routemind.visualization.model;

import com.routemind.graph.GraphNode;

import java.util.Objects;

/**
 * Immutable cached layout position for a {@link GraphNode} in world canvas coordinates.
 */
public final class VisualizationNode {

    private final GraphNode graphNode;
    private final double x;
    private final double y;
    private final boolean geographicProjection;

    public VisualizationNode(GraphNode graphNode, double x, double y, boolean geographicProjection) {
        this.graphNode = Objects.requireNonNull(graphNode, "graphNode must not be null");
        this.x = x;
        this.y = y;
        this.geographicProjection = geographicProjection;
    }

    public GraphNode getGraphNode() {
        return graphNode;
    }

    public long getStopPk() {
        return graphNode.getStopPk();
    }

    public double getX() {
        return x;
    }

    public double getY() {
        return y;
    }

    public boolean isGeographicProjection() {
        return geographicProjection;
    }
}
