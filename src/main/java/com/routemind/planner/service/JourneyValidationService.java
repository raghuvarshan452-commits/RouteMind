package com.routemind.planner.service;

import com.routemind.algorithm.ScheduleContext;
import com.routemind.graph.EdgeType;
import com.routemind.graph.GraphEdge;
import com.routemind.graph.TransportGraph;
import com.routemind.model.Frequency;
import com.routemind.model.TransportMode;
import com.routemind.planner.JourneyLeg;
import com.routemind.planner.JourneyOption;
import com.routemind.planner.JourneyRequest;
import com.routemind.planner.JourneySummary;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Validates every constructed {@link JourneyOption} before returning it to callers:
 * checks valid consecutive trip stop sequences and route consistency in
 * {@link TransportGraph}, service calendar validity, boarding/arrival chronology,
 * leg connectivity, mode filter compliance, transfer compatibility, consistent
 * walking distance limits across all non-in-seat transfers, absence of forbidden
 * transfers, accurate {@code frequencyBased} tagging, and summary-vs-legs agreement.
 */
public class JourneyValidationService {

    private static final int GTFS_TRANSFER_IN_SEAT = 4;
    private static final long POST_MIDNIGHT_LOOKBACK_LIMIT_SECS = 6L * 3600L;

    private final TransportGraph graph;
    private final TransferPlanningService transferService;
    private final ScheduleContext scheduleContext;

    public JourneyValidationService(TransportGraph graph, TransferPlanningService transferService) {
        this(graph, transferService, ScheduleContext.empty());
    }

    public JourneyValidationService(TransportGraph graph, TransferPlanningService transferService,
                                    ScheduleContext scheduleContext) {
        this.graph = Objects.requireNonNull(graph, "TransportGraph must not be null");
        this.transferService = Objects.requireNonNull(transferService, "TransferPlanningService must not be null");
        this.scheduleContext = (scheduleContext != null) ? scheduleContext : ScheduleContext.empty();
    }

    /**
     * Validates {@code option} against {@code request} and returns a list of violation
     * messages (empty list indicates a valid journey).
     */
    public List<String> validate(JourneyOption option, JourneyRequest request) {
        List<String> violations = new ArrayList<>();
        if (option == null || request == null) {
            violations.add("JourneyOption and JourneyRequest must not be null.");
            return violations;
        }

        List<JourneyLeg> legs = option.getLegs();
        if (request.getSourceStopPk() == request.getDestinationStopPk()) {
            return violations;
        }
        if (legs.isEmpty()) {
            violations.add("JourneyOption has no legs for distinct origin and destination.");
            return violations;
        }

        if (legs.get(0).getBoardingStopPk() != request.getSourceStopPk()) {
            violations.add("First leg does not start at requested source stop.");
        }
        if (legs.get(legs.size() - 1).getAlightingStopPk() != request.getDestinationStopPk()) {
            violations.add("Last leg does not end at requested destination stop.");
        }

        long previousArrival = request.getDepartureTimeSeconds();
        Long previousAlightingStop = null;
        double walkingDistTotal = 0.0;
        long totalVehicleSpanSeconds = 0L;
        long totalTransferDurationSeconds = 0L;
        Set<TransportMode> observedModes = new LinkedHashSet<>();

        for (JourneyLeg leg : legs) {
            if (!graph.containsNode(leg.getBoardingStopPk()) || !graph.containsNode(leg.getAlightingStopPk())) {
                violations.add("Leg " + leg.getSequenceNumber() + " references unknown stop.");
            }
            if (previousAlightingStop != null && leg.getBoardingStopPk() != previousAlightingStop) {
                violations.add("Discontinuous legs before leg " + leg.getSequenceNumber());
            }
            if (leg.getDepartureSeconds() < previousArrival) {
                violations.add("Chronology violation at leg " + leg.getSequenceNumber()
                        + ": departure " + leg.getDepartureSeconds() + " < previous arrival " + previousArrival);
            }
            if (leg.getArrivalSeconds() < leg.getDepartureSeconds()) {
                violations.add("Invalid leg timing at leg " + leg.getSequenceNumber());
            }

            if (leg.isVehicleLeg()) {
                validateVehicleLeg(leg, request, violations);
                totalVehicleSpanSeconds += leg.getTravelDurationSeconds();
                if (leg.getTransportMode() != null) {
                    observedModes.add(leg.getTransportMode());
                }
            } else {
                walkingDistTotal = validateTransferLeg(leg, request, walkingDistTotal, violations);
                totalTransferDurationSeconds += leg.getTravelDurationSeconds();
            }

            previousArrival = leg.getArrivalSeconds();
            previousAlightingStop = leg.getAlightingStopPk();
        }

        if (walkingDistTotal > request.getMaxWalkingDistanceMeters() + 1e-6) {
            violations.add("Walking distance " + walkingDistTotal + "m exceeds request limit "
                    + request.getMaxWalkingDistanceMeters() + "m.");
        }
        validateSummaryConsistency(option.getSummary(), legs, request,
                totalVehicleSpanSeconds, totalTransferDurationSeconds, observedModes, violations);

        return violations;
    }

    private void validateSummaryConsistency(JourneySummary summary, List<JourneyLeg> legs,
                                            JourneyRequest request, long totalVehicleSpanSeconds,
                                            long totalTransferDurationSeconds,
                                            Set<TransportMode> observedModes,
                                            List<String> violations) {
        if (summary == null) {
            violations.add("JourneyOption is missing JourneySummary.");
            return;
        }
        if (summary.getTotalTransfers() < 0) {
            violations.add("Summary totalTransfers cannot be negative: " + summary.getTotalTransfers());
        }
        if (summary.getTotalTransfers() > request.getMaxTransfers()) {
            violations.add("Transfer count " + summary.getTotalTransfers()
                    + " exceeds maxTransfers " + request.getMaxTransfers());
        }
        JourneyLeg lastLeg = legs.get(legs.size() - 1);
        if (summary.getArrivalSeconds() != lastLeg.getArrivalSeconds()) {
            violations.add("Summary arrivalSeconds (" + summary.getArrivalSeconds()
                    + ") does not match last leg arrival (" + lastLeg.getArrivalSeconds() + ").");
        }
        long expectedTotalDuration = summary.getArrivalSeconds() - summary.getDepartureSeconds();
        if (summary.getTotalJourneySeconds() != expectedTotalDuration) {
            violations.add("Summary totalJourneySeconds (" + summary.getTotalJourneySeconds()
                    + ") does not match arrival - departure (" + expectedTotalDuration + ").");
        }
        if (summary.getTotalTravelSeconds() < 0 || summary.getTotalTravelSeconds() > totalVehicleSpanSeconds) {
            violations.add("Summary totalTravelSeconds (" + summary.getTotalTravelSeconds()
                    + ") is inconsistent with vehicle leg span (" + totalVehicleSpanSeconds + ").");
        }
        if (summary.getTotalWalkingSeconds() != totalTransferDurationSeconds) {
            violations.add("Summary totalWalkingSeconds (" + summary.getTotalWalkingSeconds()
                    + ") does not match transfer leg durations (" + totalTransferDurationSeconds + ").");
        }
        if (!summary.getTransportModesUsed().equals(observedModes)) {
            violations.add("Summary transportModesUsed " + summary.getTransportModesUsed()
                    + " does not match vehicle leg modes " + observedModes + ".");
        }
    }

    private void validateVehicleLeg(JourneyLeg leg, JourneyRequest request, List<String> violations) {
        if (leg.getTripPk() == null || leg.getTripPk() <= 0) {
            violations.add("Vehicle leg " + leg.getSequenceNumber() + " missing valid tripPk.");
            return;
        }
        if (leg.getTransportMode() == null || !request.getAllowedModes().contains(leg.getTransportMode())) {
            violations.add("Vehicle leg " + leg.getSequenceNumber()
                    + " violates allowed transport mode filter: " + leg.getTransportMode());
        }

        // Verify service calendar validity on requested travelDate (or previous service day for <06:00 carryover)
        boolean operatesToday = scheduleContext.isTripOperatingOnDate(leg.getTripPk(), request.getTravelDate());
        boolean operatesPrevDay = leg.getDepartureSeconds() < POST_MIDNIGHT_LOOKBACK_LIMIT_SECS
                && scheduleContext.isTripOperatingOnDate(leg.getTripPk(), request.getTravelDate().minusDays(1));
        if (!operatesToday && !operatesPrevDay) {
            violations.add("Vehicle leg " + leg.getSequenceNumber()
                    + " uses tripPk=" + leg.getTripPk()
                    + " which does not operate on " + request.getTravelDate() + ".");
        }

        // Verify consecutive trip stop sequence and route consistency in TransportGraph
        if (!hasValidConsecutiveTripPath(leg.getBoardingStopPk(), leg.getAlightingStopPk(),
                leg.getTripPk(), leg.getRoutePk(), leg.getStopCount())) {
            violations.add("Vehicle leg " + leg.getSequenceNumber()
                    + " does not follow a valid consecutive stop sequence (or route mismatch) for tripPk=" + leg.getTripPk());
        }

        // Verify frequency-based estimate identification
        List<Frequency> freqs = scheduleContext.getFrequencies(leg.getTripPk());
        if (!freqs.isEmpty()) {
            boolean allNonExact = freqs.stream().allMatch(f -> f.getExactTimes() == 0);
            boolean allExact = freqs.stream().allMatch(f -> f.getExactTimes() == 1);
            if (allNonExact && !leg.isFrequencyBased()) {
                violations.add("Vehicle leg " + leg.getSequenceNumber()
                        + " uses exact_times=0 frequency tripPk=" + leg.getTripPk()
                        + " but is not flagged as frequencyBased.");
            }
            if (allExact && leg.isFrequencyBased()) {
                violations.add("Vehicle leg " + leg.getSequenceNumber()
                        + " uses exact_times=1 scheduled frequency tripPk=" + leg.getTripPk()
                        + " but is incorrectly flagged as non-exact frequencyBased.");
            }
        }
    }

    private double validateTransferLeg(JourneyLeg leg, JourneyRequest request,
                                       double walkingDistTotal, List<String> violations) {
        if (transferService.isForbiddenTransfer(leg.getTransferType())) {
            violations.add("Forbidden transfer_type=3 used at leg " + leg.getSequenceNumber());
        }
        if (leg.getEdgeType() == EdgeType.ESTIMATED_WALKING && !request.isEstimatedWalkingEnabled()) {
            violations.add("Estimated walking leg used when disabled by request.");
        }
        if (leg.getEdgeType() == EdgeType.UNVERIFIED_POTENTIAL && !request.isUnverifiedConnectionsEnabled()) {
            violations.add("Unverified potential connection used when disabled by request.");
        }

        boolean isInSeat = (leg.getTransferType() != null && leg.getTransferType() == GTFS_TRANSFER_IN_SEAT);
        if (!isInSeat) {
            double dist = leg.getDistanceMeters();
            if (!Double.isFinite(dist) || dist < 0.0) {
                violations.add("Invalid or non-finite walking distance " + dist
                        + " at transfer leg " + leg.getSequenceNumber());
                return walkingDistTotal;
            }
            return walkingDistTotal + dist;
        }
        return walkingDistTotal;
    }

    /**
     * Walks consecutive {@code RIDE} edges of {@code tripPk} in {@link TransportGraph}
     * to verify that {@code fromStopPk -> ... -> toStopPk} exists in {@code expectedHops}
     * steps and matches {@code expectedRoutePk} when supplied.
     */
    private boolean hasValidConsecutiveTripPath(long fromStopPk, long toStopPk, long tripPk,
                                                Long expectedRoutePk, int expectedHops) {
        if (expectedHops <= 0) {
            return false;
        }
        long current = fromStopPk;
        for (int step = 0; step < expectedHops; step++) {
            Long nextStop = null;
            for (GraphEdge e : graph.getOutgoingEdges(current)) {
                if (e.isRideEdge() && Long.valueOf(tripPk).equals(e.getTripPk())) {
                    if (expectedRoutePk != null && e.getRoutePk() != null
                            && !expectedRoutePk.equals(e.getRoutePk())) {
                        return false;
                    }
                    nextStop = e.getToStopPk();
                    break;
                }
            }
            if (nextStop == null) {
                return false;
            }
            current = nextStop;
        }
        return current == toStopPk;
    }

    public boolean isValid(JourneyOption option, JourneyRequest request) {
        return validate(option, request).isEmpty();
    }
}
