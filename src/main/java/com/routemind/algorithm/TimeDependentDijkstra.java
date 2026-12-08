package com.routemind.algorithm;

import com.routemind.graph.EdgeType;
import com.routemind.graph.GraphEdge;
import com.routemind.graph.TransportGraph;
import com.routemind.model.Frequency;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.PriorityQueue;

/**
 * Schedule-aware, time-dependent Dijkstra shortest-path engine operating over
 * the in-memory {@link TransportGraph} and immutable {@link ScheduleContext}.
 *
 * <p>Supports:</p>
 * <ul>
 *   <li>Scheduled GTFS {@code stop_times} and extended times ({@code >= 24:00:00})</li>
 *   <li>Previous service-day lookup for post-midnight queries (e.g., 00:30 matching
 *       yesterday's 24:35 trip while checking yesterday's calendar/exceptions)</li>
 *   <li>Frequency-based services ({@code exact_times = 1} exact headways and
 *       {@code exact_times = 0} documented {@code headway / 2} wait strictly bounded
 *       by the frequency window end)</li>
 *   <li>GTFS transfer rules including forbidden ({@code 3}), timed ({@code 1}),
 *       minimum-time ({@code 2}), and in-seat continuation ({@code 4}) transfers</li>
 *   <li>Consistent walking-distance limits across all non-in-seat transfer tiers</li>
 * </ul>
 */
public class TimeDependentDijkstra {

    private static final int GTFS_TRANSFER_FORBIDDEN = 3;
    private static final int GTFS_TRANSFER_IN_SEAT = 4;
    private static final long SECONDS_PER_DAY = 86_400L;
    /** Look back to previous calendar day's post-midnight (24:00+) trips for queries before 06:00. */
    private static final long PREV_DAY_LOOKBACK_SECONDS = 6L * 3600L;

    private final TransportGraph graph;
    private final ScheduleContext scheduleContext;
    private final AlgorithmValidator validator = new AlgorithmValidator();

    public TimeDependentDijkstra(TransportGraph graph, ScheduleContext scheduleContext) {
        this.graph = Objects.requireNonNull(graph, "TransportGraph must not be null");
        this.scheduleContext = (scheduleContext != null) ? scheduleContext : ScheduleContext.empty();
    }

    /**
     * Computes the earliest-arrival schedule-aware path from {@code sourceStopPk}
     * to {@code destinationStopPk} departing at or after {@code departureSeconds}
     * on {@code serviceDate}.
     */
    public AlgorithmResult findEarliestArrival(long sourceStopPk, long destinationStopPk,
                                               LocalDate serviceDate, long departureSeconds,
                                               AlgorithmConfig config) {
        long startNanos = System.nanoTime();
        validator.validateQuery(graph, sourceStopPk, destinationStopPk, serviceDate, departureSeconds, config);

        if (sourceStopPk == destinationStopPk) {
            long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
            return AlgorithmResult.success(
                    serviceDate, departureSeconds, departureSeconds,
                    0L, 0L, 0L, 0.0, 0, 1, elapsedMs, List.of());
        }

        PriorityQueue<JourneyLabel> pq = new PriorityQueue<>();
        Map<StateKey, Long> bestScore = new HashMap<>();

        JourneyState initialState = new JourneyState(
                sourceStopPk, departureSeconds, null, null,
                0, 0L, 0L, 0L, 0.0, 0.0, departureSeconds);
        JourneyLabel initialLabel = new JourneyLabel(
                initialState, null, null, departureSeconds, departureSeconds, 0L, false);

        pq.add(initialLabel);
        bestScore.put(new StateKey(sourceStopPk, 0, false, false), departureSeconds);

        int exploredStates = 0;
        long maxArrivalAllowed = departureSeconds + config.getMaxSearchDurationSeconds();
        LocalDate previousServiceDate = serviceDate.minusDays(1);

        while (!pq.isEmpty()) {
            JourneyLabel currentLabel = pq.poll();
            JourneyState curr = currentLabel.getState();

            boolean onVehicle = (curr.getActiveTripPk() != null);
            boolean pendingInSeat = currentLabel.getEdgeUsed() != null
                    && currentLabel.getEdgeUsed().isTransferEdge()
                    && Integer.valueOf(GTFS_TRANSFER_IN_SEAT).equals(currentLabel.getEdgeUsed().getTransferType());
            StateKey currKey = new StateKey(curr.getStopPk(), curr.getTransfersUsed(), onVehicle, pendingInSeat);
            Long recordedBest = bestScore.get(currKey);
            if (recordedBest != null && curr.getPriorityScoreSeconds() > recordedBest) {
                continue;
            }

            exploredStates++;
            if (exploredStates > config.getMaxExploredStates()) {
                long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
                return AlgorithmResult.notFound(serviceDate, departureSeconds, exploredStates, elapsedMs,
                        "Exceeded maximum explored states limit (" + config.getMaxExploredStates() + ").");
            }

            if (curr.getStopPk() == destinationStopPk) {
                List<AlgorithmResult.RouteSegment> segments = reconstructSegments(currentLabel);
                long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
                return AlgorithmResult.success(
                        serviceDate, departureSeconds, curr.getArrivalSeconds(),
                        curr.getTotalWaitingSeconds(), curr.getTotalInVehicleSeconds(),
                        curr.getTotalWalkingSeconds(), curr.getTotalDistanceMeters(),
                        curr.getTransfersUsed(), exploredStates, elapsedMs, segments);
            }

            GraphEdge prevEdge = currentLabel.getEdgeUsed();
            boolean prevWasTransfer = (prevEdge != null && prevEdge.isTransferEdge());
            boolean prevWasInSeatTransfer = prevWasTransfer
                    && Integer.valueOf(GTFS_TRANSFER_IN_SEAT).equals(prevEdge.getTransferType());
            Long requiredNextRoute = prevWasTransfer ? prevEdge.getToRoutePk() : null;
            Long requiredNextTrip = prevWasTransfer ? prevEdge.getToTripPk() : null;

            List<GraphEdge> outgoing = graph.getOutgoingEdges(curr.getStopPk());
            for (GraphEdge edge : outgoing) {
                if (edge.isRideEdge()) {
                    relaxRideEdge(edge, currentLabel, curr, serviceDate, previousServiceDate,
                            config, maxArrivalAllowed, prevWasInSeatTransfer,
                            requiredNextRoute, requiredNextTrip, bestScore, pq);
                } else if (!prevWasTransfer) {
                    relaxTransferEdge(edge, currentLabel, curr, config, maxArrivalAllowed, bestScore, pq);
                }
            }
        }

        long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
        return AlgorithmResult.notFound(serviceDate, departureSeconds, exploredStates, elapsedMs,
                "No valid scheduled multimodal journey found within search constraints.");
    }

    private void relaxRideEdge(GraphEdge edge, JourneyLabel currentLabel, JourneyState curr,
                               LocalDate serviceDate, LocalDate previousServiceDate,
                               AlgorithmConfig config, long maxArrivalAllowed,
                               boolean prevWasInSeatTransfer,
                               Long requiredNextRoute, Long requiredNextTrip,
                               Map<StateKey, Long> bestScore, PriorityQueue<JourneyLabel> pq) {
        if (edge.getTransportMode() == null || !config.getAllowedModes().contains(edge.getTransportMode())) {
            return;
        }
        Long tripPk = edge.getTripPk();
        Long routePk = edge.getRoutePk();
        if (tripPk == null || routePk == null) {
            return;
        }

        // Enforce optional to_route_id / to_trip_id restriction from preceding transfer
        if (requiredNextRoute != null && !requiredNextRoute.equals(routePk)) {
            return;
        }
        if (requiredNextTrip != null && !requiredNextTrip.equals(tripPk)) {
            return;
        }

        boolean sameTripContinuation = Objects.equals(curr.getActiveTripPk(), tripPk);
        // In-seat transfer (transfer_type = 4) preserves vehicle continuation and is NOT a passenger transfer
        boolean vehicleContinuation = sameTripContinuation || prevWasInSeatTransfer;
        boolean hadPriorVehicle = (curr.getTotalInVehicleSeconds() > 0 || curr.getActiveTripPk() != null);
        int nextTransfers = (!vehicleContinuation && hadPriorVehicle)
                ? curr.getTransfersUsed() + 1
                : curr.getTransfersUsed();

        if (nextTransfers > config.getMaxTransfers()) {
            return;
        }

        // Evaluate candidate boarding on current serviceDate and (near midnight) previousServiceDate
        BoardingOutcome outcome = findBestBoardingAcrossServiceDays(
                edge, curr.getArrivalSeconds(), vehicleContinuation, serviceDate, previousServiceDate);
        if (outcome == null || outcome.alightingSecs > maxArrivalAllowed) {
            return;
        }

        long waitSecs = outcome.boardingSecs - curr.getArrivalSeconds();
        long rideSecs = outcome.alightingSecs - outcome.boardingSecs;
        long nextWaitTotal = curr.getTotalWaitingSeconds() + waitSecs;
        long nextRideTotal = curr.getTotalInVehicleSeconds() + rideSecs;
        double nextDistTotal = curr.getTotalDistanceMeters() + Math.max(0.0, edge.getDistanceMeters());

        long transferPenalty = (nextTransfers > curr.getTransfersUsed()) ? config.getTransferPenaltySeconds() : 0L;
        long nextPriority = curr.getPriorityScoreSeconds() + waitSecs + rideSecs + transferPenalty;

        StateKey nextKey = new StateKey(edge.getToStopPk(), nextTransfers, true, false);
        Long existingBest = bestScore.get(nextKey);
        if (existingBest != null && nextPriority >= existingBest) {
            return;
        }
        bestScore.put(nextKey, nextPriority);

        JourneyState nextState = new JourneyState(
                edge.getToStopPk(), outcome.alightingSecs, tripPk, routePk,
                nextTransfers, nextWaitTotal, nextRideTotal,
                curr.getTotalWalkingSeconds(), curr.getTotalWalkingDistanceMeters(),
                nextDistTotal, nextPriority);

        pq.add(new JourneyLabel(nextState, currentLabel, edge,
                outcome.boardingSecs, outcome.alightingSecs, waitSecs, outcome.frequencyBased));
    }

    private void relaxTransferEdge(GraphEdge edge, JourneyLabel currentLabel, JourneyState curr,
                                   AlgorithmConfig config, long maxArrivalAllowed,
                                   Map<StateKey, Long> bestScore, PriorityQueue<JourneyLabel> pq) {
        if (edge.getTransferType() != null && edge.getTransferType() == GTFS_TRANSFER_FORBIDDEN) {
            return;
        }
        if (edge.getEdgeType() == EdgeType.ESTIMATED_WALKING && !config.isAllowEstimatedWalking()) {
            return;
        }
        if (edge.getEdgeType() == EdgeType.UNVERIFIED_POTENTIAL && !config.isAllowUnverifiedConnections()) {
            return;
        }

        boolean isInSeat = (edge.getTransferType() != null && edge.getTransferType() == GTFS_TRANSFER_IN_SEAT);

        if (isInSeat) {
            // In-seat transfers require the passenger to already be on a vehicle and
            // require GTFS transfer metadata specifying trip/route continuation
            if (curr.getActiveTripPk() == null) {
                return;
            }
            if (edge.getFromTripPk() == null && edge.getToTripPk() == null
                    && edge.getFromRoutePk() == null && edge.getToRoutePk() == null) {
                return;
            }
        }

        // Enforce optional from_route_id / from_trip_id restrictions
        if (edge.getFromRoutePk() != null && !edge.getFromRoutePk().equals(curr.getActiveRoutePk())) {
            return;
        }
        if (edge.getFromTripPk() != null && !edge.getFromTripPk().equals(curr.getActiveTripPk())) {
            return;
        }

        long transferSecs = isInSeat
                ? Math.max(0L, edge.getMinimumTransferSeconds())
                : Math.max(edge.getMinimumTransferSeconds(), edge.getTravelTimeSeconds());
        if (transferSecs < 0) {
            return;
        }

        long nextArrival = curr.getArrivalSeconds() + transferSecs;
        if (nextArrival > maxArrivalAllowed) {
            return;
        }

        // Consistent walking-distance enforcement across ALL non-in-seat transfer tiers
        double edgeWalkDist = 0.0;
        if (!isInSeat) {
            double rawDist = edge.getDistanceMeters();
            if (!Double.isFinite(rawDist) || rawDist < 0.0) {
                return; // Reject invalid/non-finite distances so limits can never be bypassed
            }
            edgeWalkDist = rawDist;
            double nextWalkDist = curr.getTotalWalkingDistanceMeters() + edgeWalkDist;
            if (nextWalkDist > config.getMaxWalkingDistanceMeters()) {
                return;
            }
        }

        long walkTimeAdded = isInSeat ? 0L : transferSecs;
        long nextWalkSecs = curr.getTotalWalkingSeconds() + walkTimeAdded;
        double nextWalkDistTotal = curr.getTotalWalkingDistanceMeters() + edgeWalkDist;
        double nextTotalDist = curr.getTotalDistanceMeters() + edgeWalkDist;

        long weightedTransferCost = isInSeat
                ? transferSecs
                : Math.round(transferSecs * config.getWalkingWeightMultiplier());
        long nextPriority = curr.getPriorityScoreSeconds() + weightedTransferCost;

        // Preserve vehicle context and in-seat continuation flag so dominance remains distinct
        StateKey nextKey = new StateKey(edge.getToStopPk(), curr.getTransfersUsed(), isInSeat, isInSeat);
        Long existingBest = bestScore.get(nextKey);
        if (existingBest != null && nextPriority >= existingBest) {
            return;
        }
        bestScore.put(nextKey, nextPriority);

        JourneyState nextState = new JourneyState(
                edge.getToStopPk(), nextArrival,
                isInSeat ? curr.getActiveTripPk() : null,
                isInSeat ? curr.getActiveRoutePk() : null,
                curr.getTransfersUsed(), curr.getTotalWaitingSeconds(), curr.getTotalInVehicleSeconds(),
                nextWalkSecs, nextWalkDistTotal, nextTotalDist, nextPriority);

        pq.add(new JourneyLabel(nextState, currentLabel, edge,
                curr.getArrivalSeconds(), nextArrival, 0L, false));
    }

    /**
     * Evaluates eligible departures on {@code serviceDate} and—for near-midnight
     * queries ({@code readyTime < 06:00:00})—on {@code previousServiceDate} for
     * trips extending beyond {@code 24:00:00}, avoiding duplicate evaluations.
     */
    private BoardingOutcome findBestBoardingAcrossServiceDays(GraphEdge edge, long readyTime,
                                                              boolean vehicleContinuation,
                                                              LocalDate serviceDate,
                                                              LocalDate previousServiceDate) {
        Long tripPk = edge.getTripPk();
        BoardingOutcome best = null;

        // 1. Current service day
        if (scheduleContext.isTripOperatingOnDate(tripPk, serviceDate)) {
            best = computeEarliestBoarding(edge, readyTime, vehicleContinuation, 0L);
        }

        // 2. Previous service day (only for early-morning queries + trips extending past 24:00:00)
        if (readyTime < PREV_DAY_LOOKBACK_SECONDS && canExtendPastMidnight(edge)) {
            if (scheduleContext.isTripOperatingOnDate(tripPk, previousServiceDate)) {
                BoardingOutcome prevDayOutcome = computeEarliestBoarding(
                        edge, readyTime + SECONDS_PER_DAY, vehicleContinuation, -SECONDS_PER_DAY);
                if (prevDayOutcome != null && (best == null || prevDayOutcome.alightingSecs < best.alightingSecs)) {
                    best = prevDayOutcome;
                }
            }
        }

        return best;
    }

    private boolean canExtendPastMidnight(GraphEdge edge) {
        if (edge.getDepartureSeconds() >= SECONDS_PER_DAY) {
            return true;
        }
        for (Frequency f : scheduleContext.getFrequencies(edge.getTripPk())) {
            if (f.getEndSecs() >= SECONDS_PER_DAY) {
                return true;
            }
        }
        return false;
    }

    /**
     * Resolves the earliest valid boarding and alighting times for a {@code RIDE} edge,
     * supporting explicit {@code stop_times} and GTFS {@code frequencies.txt}
     * ({@code exact_times = 1} exact headways and {@code exact_times = 0} expected-wait
     * approximation strictly validated against the frequency window end).
     *
     * @param timeShiftToQueryDay {@code 0L} for current service day, or {@code -86400L}
     *                            when projecting a previous-day {@code 24:00+} trip onto today
     */
    private BoardingOutcome computeEarliestBoarding(GraphEdge edge, long readyTimeInTripDay,
                                                    boolean vehicleContinuation, long timeShiftToQueryDay) {
        List<Frequency> frequencies = scheduleContext.getFrequencies(edge.getTripPk());
        if (frequencies.isEmpty()) {
            if (edge.getDepartureSeconds() < readyTimeInTripDay) {
                return null;
            }
            long boarding = edge.getDepartureSeconds() + timeShiftToQueryDay;
            long alighting = edge.getArrivalSeconds() + timeShiftToQueryDay;
            return new BoardingOutcome(boarding, alighting, false);
        }

        long tripStart = scheduleContext.getTripFirstDepartureSeconds(edge.getTripPk());
        long edgeOffset = Math.max(0L, edge.getDepartureSeconds() - tripStart);
        long rideDuration = Math.max(0L, edge.getTravelTimeSeconds());

        BoardingOutcome best = null;
        for (Frequency freq : frequencies) {
            long winStart = freq.getStartSecs() + edgeOffset;
            long winEnd = freq.getEndSecs() + edgeOffset;
            long headway = freq.getHeadwaySecs();
            if (headway <= 0 || readyTimeInTripDay > winEnd) {
                continue;
            }

            long boardingInTripDay;
            boolean isNonExactFreq;
            if (freq.getExactTimes() == 1) {
                isNonExactFreq = false;
                if (readyTimeInTripDay <= winStart) {
                    boardingInTripDay = winStart;
                } else {
                    long k = (readyTimeInTripDay - winStart + headway - 1L) / headway;
                    boardingInTripDay = winStart + (k * headway);
                }
                if (boardingInTripDay > winEnd) {
                    continue;
                }
            } else {
                // exact_times = 0: frequency-based service (NOT an exact scheduled departure).
                // Expected average wait = headway / 2 for new boardings; 0 for same-trip continuation.
                // Strictly reject if calculated boarding exceeds the valid frequency window end.
                isNonExactFreq = true;
                long expectedWait = vehicleContinuation ? 0L : (headway / 2L);
                long base = Math.max(readyTimeInTripDay, winStart);
                boardingInTripDay = base + expectedWait;
                if (boardingInTripDay > winEnd) {
                    continue;
                }
            }

            long boarding = boardingInTripDay + timeShiftToQueryDay;
            long alighting = boarding + rideDuration;
            if (best == null || alighting < best.alightingSecs) {
                best = new BoardingOutcome(boarding, alighting, isNonExactFreq);
            }
        }
        return best;
    }

    private static List<AlgorithmResult.RouteSegment> reconstructSegments(JourneyLabel destinationLabel) {
        List<AlgorithmResult.RouteSegment> reversed = new ArrayList<>();
        JourneyLabel cursor = destinationLabel;
        while (cursor != null && cursor.getEdgeUsed() != null) {
            GraphEdge e = cursor.getEdgeUsed();
            reversed.add(new AlgorithmResult.RouteSegment(
                    e.getFromStopPk(),
                    e.getToStopPk(),
                    e.getEdgeType(),
                    e.getTripPk(),
                    e.getRoutePk(),
                    e.getFeedId(),
                    e.getTransportMode(),
                    cursor.getBoardingSeconds(),
                    cursor.getAlightingSeconds(),
                    cursor.getWaitingSeconds(),
                    e.getDistanceMeters(),
                    e.getVerificationLevel(),
                    e.getTransferType(),
                    cursor.isFrequencyBased()
            ));
            cursor = cursor.getPrevious();
        }
        Collections.reverse(reversed);
        return reversed;
    }

    private record StateKey(long stopPk, int transfersUsed, boolean onVehicle, boolean pendingInSeatTransfer) {
    }

    private record BoardingOutcome(long boardingSecs, long alightingSecs, boolean frequencyBased) {
    }
}
