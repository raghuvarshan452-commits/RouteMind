package com.routemind.algorithm;

import com.routemind.graph.EdgeType;
import com.routemind.model.TransportMode;

import java.time.LocalDate;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Immutable output produced by {@link TimeDependentDijkstra}, capturing exact
 * earliest arrival, duration breakdown, transfer count, reconstructed segments,
 * modes, routes, and search telemetry.
 */
public final class AlgorithmResult {

    private final boolean found;
    private final LocalDate serviceDate;
    private final long requestedDepartureSeconds;
    private final long earliestArrivalSeconds;
    private final long totalJourneyDurationSeconds;
    private final long totalWaitingSeconds;
    private final long totalInVehicleSeconds;
    private final long totalWalkingSeconds;
    private final double totalDistanceMeters;
    private final int transferCount;
    private final int exploredStates;
    private final long executionTimeMs;
    private final List<RouteSegment> segments;
    private final Set<TransportMode> modesUsed;
    private final Set<Long> routesUsed;
    private final String failureReason;

    private AlgorithmResult(boolean found, LocalDate serviceDate, long requestedDepartureSeconds,
                            long earliestArrivalSeconds, long totalJourneyDurationSeconds,
                            long totalWaitingSeconds, long totalInVehicleSeconds,
                            long totalWalkingSeconds, double totalDistanceMeters,
                            int transferCount, int exploredStates, long executionTimeMs,
                            List<RouteSegment> segments, String failureReason) {
        this.found = found;
        this.serviceDate = serviceDate;
        this.requestedDepartureSeconds = requestedDepartureSeconds;
        this.earliestArrivalSeconds = earliestArrivalSeconds;
        this.totalJourneyDurationSeconds = totalJourneyDurationSeconds;
        this.totalWaitingSeconds = totalWaitingSeconds;
        this.totalInVehicleSeconds = totalInVehicleSeconds;
        this.totalWalkingSeconds = totalWalkingSeconds;
        this.totalDistanceMeters = totalDistanceMeters;
        this.transferCount = transferCount;
        this.exploredStates = exploredStates;
        this.executionTimeMs = executionTimeMs;
        this.segments = Collections.unmodifiableList(segments);
        this.failureReason = failureReason;

        Set<TransportMode> modes = new LinkedHashSet<>();
        Set<Long> routes = new LinkedHashSet<>();
        for (RouteSegment seg : segments) {
            if (seg.transportMode() != null) {
                modes.add(seg.transportMode());
            }
            if (seg.routePk() != null) {
                routes.add(seg.routePk());
            }
        }
        this.modesUsed = Collections.unmodifiableSet(modes);
        this.routesUsed = Collections.unmodifiableSet(routes);
    }

    public static AlgorithmResult success(LocalDate serviceDate, long requestedDepartureSeconds,
                                          long earliestArrivalSeconds, long totalWaitingSeconds,
                                          long totalInVehicleSeconds, long totalWalkingSeconds,
                                          double totalDistanceMeters, int transferCount,
                                          int exploredStates, long executionTimeMs,
                                          List<RouteSegment> segments) {
        long totalDuration = Math.max(0L, earliestArrivalSeconds - requestedDepartureSeconds);
        return new AlgorithmResult(true, serviceDate, requestedDepartureSeconds,
                earliestArrivalSeconds, totalDuration, totalWaitingSeconds,
                totalInVehicleSeconds, totalWalkingSeconds, totalDistanceMeters,
                transferCount, exploredStates, executionTimeMs, segments, null);
    }

    public static AlgorithmResult notFound(LocalDate serviceDate, long requestedDepartureSeconds,
                                           int exploredStates, long executionTimeMs, String reason) {
        return new AlgorithmResult(false, serviceDate, requestedDepartureSeconds,
                -1L, -1L, 0L, 0L, 0L, 0.0, 0, exploredStates, executionTimeMs,
                List.of(), reason);
    }

    public boolean isFound() {
        return found;
    }

    public LocalDate getServiceDate() {
        return serviceDate;
    }

    public long getRequestedDepartureSeconds() {
        return requestedDepartureSeconds;
    }

    public long getEarliestArrivalSeconds() {
        return earliestArrivalSeconds;
    }

    public long getTotalJourneyDurationSeconds() {
        return totalJourneyDurationSeconds;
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

    public double getTotalDistanceMeters() {
        return totalDistanceMeters;
    }

    public int getTransferCount() {
        return transferCount;
    }

    public int getExploredStates() {
        return exploredStates;
    }

    public long getExecutionTimeMs() {
        return executionTimeMs;
    }

    public List<RouteSegment> getSegments() {
        return segments;
    }

    public Set<TransportMode> getModesUsed() {
        return modesUsed;
    }

    public Set<Long> getRoutesUsed() {
        return routesUsed;
    }

    public String getFailureReason() {
        return failureReason;
    }

    /**
     * Single reconstructed edge traversal (either a scheduled RIDE hop or a transfer/walking hop).
     */
    public record RouteSegment(
            long fromStopPk,
            long toStopPk,
            EdgeType edgeType,
            Long tripPk,
            Long routePk,
            long feedId,
            TransportMode transportMode,
            long departureSeconds,
            long arrivalSeconds,
            long waitingSeconds,
            double distanceMeters,
            String verificationLevel,
            Integer transferType,
            boolean frequencyBased
    ) {
        public boolean isRide() {
            return edgeType == EdgeType.RIDE;
        }
    }
}
