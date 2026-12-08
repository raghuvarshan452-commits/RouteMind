package com.routemind.graph;

import com.routemind.model.TransportMode;

import java.util.Objects;

/**
 * Immutable graph vertex representing a single database stop ({@code stops.stop_pk}).
 *
 * <p>Nodes are uniquely identified strictly by {@code stopPk}. Two stops in different
 * feeds are never merged simply because their names or coordinates match.</p>
 */
public final class GraphNode {

    private final long stopPk;
    private final long feedId;
    private final String gtfsStopId;
    private final String stopName;
    private final double latitude;
    private final double longitude;
    private final TransportMode transportMode;
    private final int locationType;
    private final String parentStationGtfsId;

    public GraphNode(long stopPk, long feedId, String gtfsStopId, String stopName,
                     double latitude, double longitude, TransportMode transportMode) {
        this(stopPk, feedId, gtfsStopId, stopName, latitude, longitude, transportMode, 0, null);
    }

    public GraphNode(long stopPk, long feedId, String gtfsStopId, String stopName,
                     double latitude, double longitude, TransportMode transportMode,
                     int locationType, String parentStationGtfsId) {
        if (stopPk <= 0) {
            throw new IllegalArgumentException("stopPk must be positive: " + stopPk);
        }
        this.stopPk = stopPk;
        this.feedId = feedId;
        this.gtfsStopId = Objects.requireNonNull(gtfsStopId, "gtfsStopId must not be null");
        this.stopName = Objects.requireNonNull(stopName, "stopName must not be null");
        this.latitude = latitude;
        this.longitude = longitude;
        this.transportMode = transportMode;
        this.locationType = locationType;
        this.parentStationGtfsId = parentStationGtfsId;
    }

    public long getStopPk() {
        return stopPk;
    }

    public long getFeedId() {
        return feedId;
    }

    public String getGtfsStopId() {
        return gtfsStopId;
    }

    public String getStopName() {
        return stopName;
    }

    public double getLatitude() {
        return latitude;
    }

    public double getLongitude() {
        return longitude;
    }

    /**
     * Returns the associated {@link TransportMode} if determinable from the stop's
     * transit network, or {@code null} if unknown/undetermined.
     */
    public TransportMode getTransportMode() {
        return transportMode;
    }

    public int getLocationType() {
        return locationType;
    }

    public String getParentStationGtfsId() {
        return parentStationGtfsId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof GraphNode other)) {
            return false;
        }
        return this.stopPk == other.stopPk;
    }

    @Override
    public int hashCode() {
        return Long.hashCode(stopPk);
    }

    @Override
    public String toString() {
        return "GraphNode{stopPk=" + stopPk + ", feedId=" + feedId
                + ", gtfsStopId='" + gtfsStopId + "', stopName='" + stopName
                + "', mode=" + transportMode + "}";
    }
}
