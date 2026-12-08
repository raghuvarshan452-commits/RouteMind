package com.routemind.planner.service;

import com.routemind.algorithm.AlgorithmConfig;
import com.routemind.algorithm.AlgorithmResult;
import com.routemind.algorithm.ScheduleContext;
import com.routemind.algorithm.TimeDependentDijkstra;
import com.routemind.graph.GraphNode;
import com.routemind.graph.TransportGraph;
import com.routemind.model.TransportMode;
import com.routemind.planner.JourneyLeg;
import com.routemind.planner.JourneyOption;
import com.routemind.planner.JourneyRequest;
import com.routemind.planner.JourneyResponse;
import com.routemind.planner.JourneySummary;
import com.routemind.planner.exception.JourneyPlanningException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Core Stage 6 multimodal journey planning service.
 *
 * <p>Validates requests, delegates schedule-aware routing to {@link TimeDependentDijkstra},
 * consolidates consecutive same-trip hops into passenger-facing {@link JourneyLeg}s,
 * generates up to 3 meaningfully distinct alternatives (Fastest, Fewest Transfers,
 * Least Walking), validates every option, eliminates duplicate alternatives, and ranks
 * results using {@link JourneyRequest#getRanking()}.</p>
 */
public class JourneyPlanningService {

    private static final String FARE_NOTE =
            "Fare not calculated in Stage 6 (verified GTFS fare integration scheduled for later stage)";

    private final TransportGraph graph;
    private final ScheduleContext scheduleContext;
    private final TimeDependentDijkstra router;
    private final TransferPlanningService transferService;
    private final JourneyValidationService validationService;

    public JourneyPlanningService(TransportGraph graph, ScheduleContext scheduleContext) {
        this.graph = Objects.requireNonNull(graph, "TransportGraph must not be null");
        this.scheduleContext = (scheduleContext != null) ? scheduleContext : ScheduleContext.empty();
        this.router = new TimeDependentDijkstra(this.graph, this.scheduleContext);
        this.transferService = new TransferPlanningService();
        this.validationService = new JourneyValidationService(this.graph, this.transferService, this.scheduleContext);
    }

    /**
     * Plans up to {@code request.getRequestedAlternatives()} distinct, validated,
     * ranked multimodal journey options.
     */
    public JourneyResponse planJourney(JourneyRequest request) {
        long startNanos = System.nanoTime();
        Objects.requireNonNull(request, "JourneyRequest must not be null");

        if (graph.getNodeCount() == 0) {
            throw new JourneyPlanningException("TransportGraph is empty; cannot plan journeys.");
        }
        if (!graph.containsNode(request.getSourceStopPk())) {
            throw new JourneyPlanningException("Source stopPk " + request.getSourceStopPk() + " does not exist.");
        }
        if (!graph.containsNode(request.getDestinationStopPk())) {
            throw new JourneyPlanningException("Destination stopPk " + request.getDestinationStopPk() + " does not exist.");
        }

        // Candidate strategies: exact Earliest Arrival + two explicitly labeled heuristic alternatives
        List<CandidateSpec> candidates = List.of(
                new CandidateSpec("Fastest (Earliest Arrival)", buildConfig(request, 0L, 1.0)),
                new CandidateSpec("Fewer Transfers (Heuristic)", buildConfig(request, 1200L, 1.0)),
                new CandidateSpec("Less Walking (Heuristic)", buildConfig(request, 0L, 4.0))
        );

        Map<String, JourneyOption> uniqueOptionsBySignature = new LinkedHashMap<>();

        for (CandidateSpec candidate : candidates) {
            if (uniqueOptionsBySignature.size() >= request.getRequestedAlternatives()) {
                break;
            }
            AlgorithmResult algResult = router.findEarliestArrival(
                    request.getSourceStopPk(),
                    request.getDestinationStopPk(),
                    request.getTravelDate(),
                    request.getDepartureTimeSeconds(),
                    candidate.config());

            if (!algResult.isFound()) {
                continue;
            }

            JourneyOption option = buildJourneyOption(candidate.label(), algResult);
            if (!validationService.isValid(option, request)) {
                continue;
            }
            uniqueOptionsBySignature.putIfAbsent(option.getRouteSignature(), option);
        }

        List<JourneyOption> ranked = new ArrayList<>(uniqueOptionsBySignature.values());
        ranked.sort(request.getRanking().getComparator());
        if (ranked.size() > request.getRequestedAlternatives()) {
            ranked = new ArrayList<>(ranked.subList(0, request.getRequestedAlternatives()));
        }

        long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
        if (ranked.isEmpty()) {
            return new JourneyResponse(request, List.of(), false,
                    "No valid journey available matching the requested schedule, modes, and transfer constraints.",
                    elapsedMs);
        }

        return new JourneyResponse(request, ranked, true,
                "Found " + ranked.size() + " valid multimodal journey option(s).", elapsedMs);
    }

    private static AlgorithmConfig buildConfig(JourneyRequest request,
                                               long transferPenaltySeconds,
                                               double walkingWeightMultiplier) {
        return AlgorithmConfig.builder()
                .allowedModes(request.getAllowedModes())
                .maxTransfers(request.getMaxTransfers())
                .maxWalkingDistanceMeters(request.getMaxWalkingDistanceMeters())
                .allowEstimatedWalking(request.isEstimatedWalkingEnabled())
                .allowUnverifiedConnections(request.isUnverifiedConnectionsEnabled())
                .transferPenaltySeconds(transferPenaltySeconds)
                .walkingWeightMultiplier(walkingWeightMultiplier)
                .build();
    }

    /**
     * Consolidates consecutive {@code RIDE} segments on the same {@code tripPk} into
     * a single passenger-facing vehicle leg while keeping walking/transfer legs separate.
     */
    private JourneyOption buildJourneyOption(String label, AlgorithmResult algResult) {
        List<AlgorithmResult.RouteSegment> segs = algResult.getSegments();
        List<JourneyLeg> legs = new ArrayList<>();
        Set<TransportMode> modesUsed = new LinkedHashSet<>();

        int seq = 1;
        int i = 0;
        boolean allDistancesFinite = true;
        double totalDistance = 0.0;

        while (i < segs.size()) {
            AlgorithmResult.RouteSegment first = segs.get(i);
            if (first.isRide()) {
                int j = i;
                double legDist = 0.0;
                long legWait = first.waitingSeconds();
                boolean freqBased = first.frequencyBased();

                while (j < segs.size()
                        && segs.get(j).isRide()
                        && Objects.equals(segs.get(j).tripPk(), first.tripPk())) {
                    double d = segs.get(j).distanceMeters();
                    if (!Double.isFinite(d) || d < 0) {
                        allDistancesFinite = false;
                    } else {
                        legDist += d;
                    }
                    freqBased = freqBased || segs.get(j).frequencyBased();
                    j++;
                }

                AlgorithmResult.RouteSegment last = segs.get(j - 1);
                int hopCount = j - i;
                totalDistance += legDist;
                if (first.transportMode() != null) {
                    modesUsed.add(first.transportMode());
                }

                ScheduleContext.RouteInfo routeInfo = (first.routePk() != null)
                        ? scheduleContext.getRouteInfo(first.routePk())
                        : null;
                String shortName = (routeInfo != null && routeInfo.shortName() != null)
                        ? routeInfo.shortName()
                        : ("Route-" + first.routePk());
                String longName = (routeInfo != null && routeInfo.longName() != null)
                        ? routeInfo.longName()
                        : shortName;
                String tripIdStr = (first.tripPk() != null)
                        ? scheduleContext.getGtfsTripId(first.tripPk())
                        : null;

                legs.add(new JourneyLeg(
                        seq++, first.edgeType(), first.transportMode(),
                        first.routePk(), shortName, longName,
                        first.tripPk(), tripIdStr,
                        first.fromStopPk(), resolveStopName(first.fromStopPk()),
                        last.toStopPk(), resolveStopName(last.toStopPk()),
                        hopCount,
                        first.departureSeconds(), last.arrivalSeconds(),
                        legWait, last.arrivalSeconds() - first.departureSeconds(),
                        legDist,
                        null, first.verificationLevel(), null, freqBased
                ));
                i = j;
            } else {
                double d = first.distanceMeters();
                if (!Double.isFinite(d) || d < 0) {
                    allDistancesFinite = false;
                } else {
                    totalDistance += d;
                }

                legs.add(new JourneyLeg(
                        seq++, first.edgeType(), null,
                        null, null, null,
                        null, null,
                        first.fromStopPk(), resolveStopName(first.fromStopPk()),
                        first.toStopPk(), resolveStopName(first.toStopPk()),
                        1,
                        first.departureSeconds(), first.arrivalSeconds(),
                        0L, first.arrivalSeconds() - first.departureSeconds(),
                        d,
                        transferService.describeTransfer(first),
                        first.verificationLevel(),
                        first.transferType(),
                        false
                ));
                i++;
            }
        }

        JourneySummary summary = new JourneySummary(
                algResult.getRequestedDepartureSeconds(),
                algResult.getEarliestArrivalSeconds(),
                algResult.getTotalJourneyDurationSeconds(),
                algResult.getTotalInVehicleSeconds(),
                algResult.getTotalWaitingSeconds(),
                algResult.getTotalWalkingSeconds(),
                algResult.getTransferCount(),
                modesUsed,
                allDistancesFinite ? totalDistance : null,
                FARE_NOTE
        );

        String signature = computeRouteSignature(legs);
        return new JourneyOption(label, legs, summary, signature);
    }

    private String resolveStopName(long stopPk) {
        return graph.getNode(stopPk).map(GraphNode::getStopName).orElse("Stop#" + stopPk);
    }

    /**
     * Canonical signature identifying distinct multimodal itineraries so minor
     * variations of the same route/transfer sequence are never duplicated.
     */
    private static String computeRouteSignature(List<JourneyLeg> legs) {
        StringBuilder sb = new StringBuilder();
        for (JourneyLeg leg : legs) {
            if (leg.isVehicleLeg()) {
                sb.append("R:").append(leg.getTransportMode()).append(':')
                        .append(leg.getRoutePk()).append(':')
                        .append(leg.getBoardingStopPk()).append("->").append(leg.getAlightingStopPk()).append(';');
            } else {
                sb.append("T:").append(leg.getEdgeType()).append(':')
                        .append(leg.getBoardingStopPk()).append("->").append(leg.getAlightingStopPk()).append(';');
            }
        }
        return sb.toString();
    }

    private record CandidateSpec(String label, AlgorithmConfig config) {
    }
}
