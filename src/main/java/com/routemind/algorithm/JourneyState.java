package com.routemind.algorithm;

/**
 * Immutable search state at a graph vertex during time-dependent Dijkstra exploration.
 */
public final class JourneyState implements Comparable<JourneyState> {

    private final long stopPk;
    private final long arrivalSeconds;
    private final Long activeTripPk;
    private final Long activeRoutePk;
    private final int transfersUsed;
    private final long totalWaitingSeconds;
    private final long totalInVehicleSeconds;
    private final long totalWalkingSeconds;
    private final double totalWalkingDistanceMeters;
    private final double totalDistanceMeters;
    private final long priorityScoreSeconds;

    public JourneyState(long stopPk, long arrivalSeconds, Long activeTripPk, Long activeRoutePk,
                        int transfersUsed, long totalWaitingSeconds, long totalInVehicleSeconds,
                        long totalWalkingSeconds, double totalWalkingDistanceMeters,
                        double totalDistanceMeters, long priorityScoreSeconds) {
        this.stopPk = stopPk;
        this.arrivalSeconds = arrivalSeconds;
        this.activeTripPk = activeTripPk;
        this.activeRoutePk = activeRoutePk;
        this.transfersUsed = transfersUsed;
        this.totalWaitingSeconds = totalWaitingSeconds;
        this.totalInVehicleSeconds = totalInVehicleSeconds;
        this.totalWalkingSeconds = totalWalkingSeconds;
        this.totalWalkingDistanceMeters = totalWalkingDistanceMeters;
        this.totalDistanceMeters = totalDistanceMeters;
        this.priorityScoreSeconds = priorityScoreSeconds;
    }

    public long getStopPk() {
        return stopPk;
    }

    public long getArrivalSeconds() {
        return arrivalSeconds;
    }

    public Long getActiveTripPk() {
        return activeTripPk;
    }

    public Long getActiveRoutePk() {
        return activeRoutePk;
    }

    public int getTransfersUsed() {
        return transfersUsed;
    }

    public long getTotalWaitingSeconds() {
        return totalWaitingSeconds;
    }

    public long getTotalInVehicleSeconds() {
        return totalInVehicleSeconds;
    }

    public long getTotalWalkingSeconds() {
        return totalWalkingSeconds;
    }

    public double getTotalWalkingDistanceMeters() {
        return totalWalkingDistanceMeters;
    }

    public double getTotalDistanceMeters() {
        return totalDistanceMeters;
    }

    public long getPriorityScoreSeconds() {
        return priorityScoreSeconds;
    }

    @Override
    public int compareTo(JourneyState other) {
        int cmp = Long.compare(this.priorityScoreSeconds, other.priorityScoreSeconds);
        if (cmp != 0) {
            return cmp;
        }
        cmp = Long.compare(this.arrivalSeconds, other.arrivalSeconds);
        if (cmp != 0) {
            return cmp;
        }
        return Integer.compare(this.transfersUsed, other.transfersUsed);
    }
}
