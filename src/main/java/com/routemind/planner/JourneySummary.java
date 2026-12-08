package com.routemind.planner;

import com.routemind.model.TransportMode;

import java.util.Collections;
import java.util.Set;

/**
 * Aggregate metrics for a planned {@link JourneyOption}.
 *
 * <p>Never fabricates fare values when verified fare integration is absent.</p>
 */
public final class JourneySummary {

    private final long departureSeconds;
    private final long arrivalSeconds;
    private final long totalJourneySeconds;
    private final long totalTravelSeconds;
    private final long totalWaitingSeconds;
    private final long totalWalkingSeconds;
    private final int totalTransfers;
    private final Set<TransportMode> transportModesUsed;
    private final Double estimatedDistanceMeters;
    private final String fareStatusNote;

    public JourneySummary(long departureSeconds, long arrivalSeconds, long totalJourneySeconds,
                          long totalTravelSeconds, long totalWaitingSeconds, long totalWalkingSeconds,
                          int totalTransfers, Set<TransportMode> transportModesUsed,
                          Double estimatedDistanceMeters, String fareStatusNote) {
        this.departureSeconds = departureSeconds;
        this.arrivalSeconds = arrivalSeconds;
        this.totalJourneySeconds = totalJourneySeconds;
        this.totalTravelSeconds = totalTravelSeconds;
        this.totalWaitingSeconds = totalWaitingSeconds;
        this.totalWalkingSeconds = totalWalkingSeconds;
        this.totalTransfers = totalTransfers;
        this.transportModesUsed = Collections.unmodifiableSet(transportModesUsed);
        this.estimatedDistanceMeters = estimatedDistanceMeters;
        this.fareStatusNote = fareStatusNote;
    }

    public long getDepartureSeconds() {
        return departureSeconds;
    }

    public long getArrivalSeconds() {
        return arrivalSeconds;
    }

    public long getTotalJourneySeconds() {
        return totalJourneySeconds;
    }

    public long getTotalTravelSeconds() {
        return totalTravelSeconds;
    }

    public long getTotalWaitingSeconds() {
        return totalWaitingSeconds;
    }

    public long getTotalWalkingSeconds() {
        return totalWalkingSeconds;
    }

    public int getTotalTransfers() {
        return totalTransfers;
    }

    public Set<TransportMode> getTransportModesUsed() {
        return transportModesUsed;
    }

    public int getTransportModeCount() {
        return transportModesUsed.size();
    }

    /**
     * Returns estimated journey distance in meters if finite distance data exists
     * across all legs, or {@code null} if insufficient distance data exists.
     */
    public Double getEstimatedDistanceMeters() {
        return estimatedDistanceMeters;
    }

    public String getFareStatusNote() {
        return fareStatusNote;
    }
}
