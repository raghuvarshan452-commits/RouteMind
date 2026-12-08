package com.routemind.visualization.model;

import com.routemind.graph.EdgeType;
import com.routemind.model.TransportMode;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Mutable view configuration controlling zoom bounds, transport mode visibility,
 * transfer tier visibility, and Java2D rendering parameters.
 */
public class VisualizationConfig {

    public static final double DEFAULT_WORLD_SIZE = 1000.0;
    public static final double MIN_ZOOM = 0.2;
    public static final double MAX_ZOOM = 25.0;

    private final Set<TransportMode> visibleModes = EnumSet.allOf(TransportMode.class);
    private boolean showOfficialTransfers = true;
    private boolean showEstimatedWalking = true;
    private boolean showUnverifiedConnections = false;
    private boolean viewportCullingEnabled = true;
    private double nodeRadius = 4.5;

    public Set<TransportMode> getVisibleModes() {
        return Collections.unmodifiableSet(visibleModes);
    }

    public void setModeVisible(TransportMode mode, boolean visible) {
        if (mode == null) {
            return;
        }
        if (visible) {
            visibleModes.add(mode);
        } else {
            visibleModes.remove(mode);
        }
    }

    public boolean isModeVisible(TransportMode mode) {
        return mode == null || visibleModes.contains(mode);
    }

    public boolean isEdgeVisible(VisualizationEdge edge) {
        if (edge.isRideEdge()) {
            return isModeVisible(edge.getTransportMode());
        }
        EdgeType type = edge.getEdgeType();
        if (type == EdgeType.OFFICIAL_TRANSFER) {
            return showOfficialTransfers;
        }
        if (type == EdgeType.ESTIMATED_WALKING) {
            return showEstimatedWalking;
        }
        if (type == EdgeType.UNVERIFIED_POTENTIAL) {
            return showUnverifiedConnections;
        }
        return true;
    }

    public boolean isShowOfficialTransfers() {
        return showOfficialTransfers;
    }

    public void setShowOfficialTransfers(boolean showOfficialTransfers) {
        this.showOfficialTransfers = showOfficialTransfers;
    }

    public boolean isShowEstimatedWalking() {
        return showEstimatedWalking;
    }

    public void setShowEstimatedWalking(boolean showEstimatedWalking) {
        this.showEstimatedWalking = showEstimatedWalking;
    }

    public boolean isShowUnverifiedConnections() {
        return showUnverifiedConnections;
    }

    public void setShowUnverifiedConnections(boolean showUnverifiedConnections) {
        this.showUnverifiedConnections = showUnverifiedConnections;
    }

    public boolean isViewportCullingEnabled() {
        return viewportCullingEnabled;
    }

    public void setViewportCullingEnabled(boolean viewportCullingEnabled) {
        this.viewportCullingEnabled = viewportCullingEnabled;
    }

    public double getNodeRadius() {
        return nodeRadius;
    }

    public void setNodeRadius(double nodeRadius) {
        if (nodeRadius > 0) {
            this.nodeRadius = nodeRadius;
        }
    }
}
