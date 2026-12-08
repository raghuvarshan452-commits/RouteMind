package com.routemind.visualization;

import com.routemind.graph.EdgeType;
import com.routemind.graph.GraphEdge;
import com.routemind.graph.TransportGraph;
import com.routemind.model.TransportMode;
import com.routemind.planner.JourneyLeg;
import com.routemind.planner.JourneyOption;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Resolves an actual selected {@link JourneyOption} (and its {@link JourneyLeg}s)
 * strictly against existing edges in {@link TransportGraph}.
 *
 * <p>Never fabricates a direct boarding-to-alighting edge when underlying graph
 * edges are missing or incomplete; instead records explicit inconsistency messages
 * and preserves exact transfer classifications ({@link EdgeType#OFFICIAL_TRANSFER},
 * {@link EdgeType#ESTIMATED_WALKING}, {@link EdgeType#UNVERIFIED_POTENTIAL}).</p>
 */
public class RouteHighlighter {

    private JourneyOption activeJourney;
    private final Map<Long, Integer> stopSequenceNumbers = new LinkedHashMap<>();
    private final List<HighlightedSegment> highlightedSegments = new ArrayList<>();
    private final Set<String> highlightedEdgePairs = new HashSet<>();
    private final List<String> inconsistencies = new ArrayList<>();

    public void highlightJourney(JourneyOption option, TransportGraph graph) {
        clear();
        if (option == null || option.getLegs().isEmpty()) {
            return;
        }
        if (graph == null) {
            inconsistencies.add("Cannot highlight journey: TransportGraph is null.");
            return;
        }

        this.activeJourney = option;
        int seq = 1;

        for (JourneyLeg leg : option.getLegs()) {
            if (leg.isVehicleLeg()) {
                seq = traceRealRideLeg(leg, graph, seq);
            } else {
                seq = traceRealTransferLeg(leg, graph, seq);
            }
        }
    }

    private int traceRealRideLeg(JourneyLeg leg, TransportGraph graph, int seq) {
        if (leg.getTripPk() == null) {
            inconsistencies.add("Leg " + leg.getSequenceNumber() + " missing tripPk; cannot verify ride edges.");
            return seq;
        }

        long current = leg.getBoardingStopPk();
        long target = leg.getAlightingStopPk();
        int maxSteps = Math.max(1, leg.getStopCount());
        List<HighlightedSegment> candidateSegments = new ArrayList<>();
        List<Long> candidateStops = new ArrayList<>();
        candidateStops.add(current);

        boolean reachedTarget = false;
        for (int hop = 0; hop < maxSteps; hop++) {
            GraphEdge nextEdge = findMatchingRideEdge(graph, current, leg.getTripPk());
            if (nextEdge == null) {
                inconsistencies.add("Missing RIDE edge for tripPk=" + leg.getTripPk()
                        + " from stopPk=" + current + " while tracing leg " + leg.getSequenceNumber()
                        + " (expected alighting stopPk=" + target + ").");
                break;
            }
            candidateSegments.add(new HighlightedSegment(
                    nextEdge.getFromStopPk(),
                    nextEdge.getToStopPk(),
                    EdgeType.RIDE,
                    nextEdge.getTransportMode(),
                    nextEdge.getVerificationLevel(),
                    leg.getSequenceNumber()));
            current = nextEdge.getToStopPk();
            candidateStops.add(current);
            if (current == target) {
                reachedTarget = true;
                break;
            }
        }

        if (!reachedTarget) {
            inconsistencies.add("Incomplete trip sequence for tripPk=" + leg.getTripPk()
                    + " on leg " + leg.getSequenceNumber()
                    + ": did not reach expected alighting stopPk=" + target + " (ended at stopPk=" + current + ").");
            // Never fabricate a direct connection across missing edges.
            return seq;
        }

        for (Long stopPk : candidateStops) {
            if (!stopSequenceNumbers.containsKey(stopPk)) {
                stopSequenceNumbers.put(stopPk, seq++);
            }
        }
        for (HighlightedSegment seg : candidateSegments) {
            highlightedSegments.add(seg);
            highlightedEdgePairs.add(seg.fromStopPk() + "->" + seg.toStopPk());
        }
        return seq;
    }

    private int traceRealTransferLeg(JourneyLeg leg, TransportGraph graph, int seq) {
        GraphEdge match = findMatchingTransferEdge(graph, leg.getBoardingStopPk(), leg.getAlightingStopPk(),
                leg.getEdgeType(), leg.getVerificationLevel());
        if (match == null) {
            inconsistencies.add("Missing transfer edge (" + leg.getEdgeType() + "/" + leg.getVerificationLevel()
                    + ") from stopPk=" + leg.getBoardingStopPk() + " to stopPk=" + leg.getAlightingStopPk()
                    + " on leg " + leg.getSequenceNumber() + ".");
            return seq;
        }

        if (!stopSequenceNumbers.containsKey(match.getFromStopPk())) {
            stopSequenceNumbers.put(match.getFromStopPk(), seq++);
        }
        if (!stopSequenceNumbers.containsKey(match.getToStopPk())) {
            stopSequenceNumbers.put(match.getToStopPk(), seq++);
        }

        HighlightedSegment seg = new HighlightedSegment(
                match.getFromStopPk(),
                match.getToStopPk(),
                match.getEdgeType(),
                null,
                match.getVerificationLevel(),
                leg.getSequenceNumber());
        highlightedSegments.add(seg);
        highlightedEdgePairs.add(seg.fromStopPk() + "->" + seg.toStopPk());
        return seq;
    }

    private static GraphEdge findMatchingRideEdge(TransportGraph graph, long fromStopPk, long tripPk) {
        for (GraphEdge e : graph.getOutgoingEdges(fromStopPk)) {
            if (e.isRideEdge() && Long.valueOf(tripPk).equals(e.getTripPk())) {
                return e;
            }
        }
        return null;
    }

    private static GraphEdge findMatchingTransferEdge(TransportGraph graph, long fromStopPk, long toStopPk,
                                                      EdgeType expectedType, String expectedVerification) {
        for (GraphEdge e : graph.getOutgoingEdges(fromStopPk)) {
            if (e.isTransferEdge()
                    && e.getToStopPk() == toStopPk
                    && e.getEdgeType() == expectedType
                    && (expectedVerification == null || Objects.equals(expectedVerification, e.getVerificationLevel()))) {
                return e;
            }
        }
        return null;
    }

    public void clear() {
        this.activeJourney = null;
        this.stopSequenceNumbers.clear();
        this.highlightedSegments.clear();
        this.highlightedEdgePairs.clear();
        this.inconsistencies.clear();
    }

    public boolean hasActiveHighlight() {
        return activeJourney != null && !highlightedSegments.isEmpty();
    }

    public boolean hasInconsistencies() {
        return !inconsistencies.isEmpty();
    }

    public List<String> getInconsistencies() {
        return Collections.unmodifiableList(inconsistencies);
    }

    public JourneyOption getActiveJourney() {
        return activeJourney;
    }

    public Map<Long, Integer> getStopSequenceNumbers() {
        return Collections.unmodifiableMap(stopSequenceNumbers);
    }

    public List<HighlightedSegment> getHighlightedSegments() {
        return Collections.unmodifiableList(highlightedSegments);
    }

    public boolean isStopHighlighted(long stopPk) {
        return stopSequenceNumbers.containsKey(stopPk);
    }

    public boolean isEdgeHighlighted(long fromStopPk, long toStopPk) {
        return highlightedEdgePairs.contains(fromStopPk + "->" + toStopPk);
    }

    public record HighlightedSegment(
            long fromStopPk,
            long toStopPk,
            EdgeType edgeType,
            TransportMode transportMode,
            String verificationLevel,
            int legSequence
    ) {
        public boolean isTransfer() {
            return edgeType != EdgeType.RIDE;
        }
    }
}
