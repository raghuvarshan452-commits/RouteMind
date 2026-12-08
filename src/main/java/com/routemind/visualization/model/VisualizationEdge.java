package com.routemind.visualization.model;

import com.routemind.graph.EdgeType;
import com.routemind.model.TransportMode;

import java.util.Objects;

/**
 * Deduplicated display edge for Java2D rendering.
 *
 * <p>Aggregates multiple scheduled trips operating between the same directed stop
 * pair, mode, and edge type into a single visual stroke with {@code serviceCount},
 * preventing redundant overdraw on dense networks (~1.44M MTC ride edges).</p>
 */
public final class VisualizationEdge {

    private final long fromStopPk;
    private final long toStopPk;
    private final EdgeType edgeType;
    private final TransportMode transportMode;
    private final String verificationLevel;
    private final int serviceCount;

    public VisualizationEdge(long fromStopPk, long toStopPk, EdgeType edgeType,
                             TransportMode transportMode, String verificationLevel, int serviceCount) {
        this.fromStopPk = fromStopPk;
        this.toStopPk = toStopPk;
        this.edgeType = Objects.requireNonNull(edgeType, "edgeType must not be null");
        this.transportMode = transportMode;
        this.verificationLevel = verificationLevel;
        this.serviceCount = Math.max(1, serviceCount);
    }

    public long getFromStopPk() {
        return fromStopPk;
    }

    public long getToStopPk() {
        return toStopPk;
    }

    public EdgeType getEdgeType() {
        return edgeType;
    }

    public TransportMode getTransportMode() {
        return transportMode;
    }

    public String getVerificationLevel() {
        return verificationLevel;
    }

    public int getServiceCount() {
        return serviceCount;
    }

    public boolean isRideEdge() {
        return edgeType == EdgeType.RIDE;
    }
}
