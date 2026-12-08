package com.routemind.algorithm;

import com.routemind.algorithm.exception.RoutingException;
import com.routemind.graph.TransportGraph;

import java.time.LocalDate;
import java.util.List;

/**
 * Validates routing inputs and reconstructed {@link AlgorithmResult} schedules.
 */
public class AlgorithmValidator {

    public void validateQuery(TransportGraph graph, long sourceStopPk, long destinationStopPk,
                              LocalDate serviceDate, long departureSeconds, AlgorithmConfig config) {
        if (graph == null) {
            throw new RoutingException("TransportGraph must not be null.");
        }
        if (graph.getNodeCount() == 0) {
            throw new RoutingException("Cannot route on an empty TransportGraph.");
        }
        if (!graph.containsNode(sourceStopPk)) {
            throw new RoutingException("Source stopPk " + sourceStopPk + " does not exist in TransportGraph.");
        }
        if (!graph.containsNode(destinationStopPk)) {
            throw new RoutingException("Destination stopPk " + destinationStopPk + " does not exist in TransportGraph.");
        }
        if (serviceDate == null) {
            throw new RoutingException("Requested serviceDate must not be null.");
        }
        if (departureSeconds < 0) {
            throw new RoutingException("Requested departureSeconds must be non-negative: " + departureSeconds);
        }
        if (config == null) {
            throw new RoutingException("AlgorithmConfig must not be null.");
        }
    }

    /**
     * Verifies chronological consistency and connectivity of a found {@link AlgorithmResult}.
     */
    public boolean isChronologicallyValid(AlgorithmResult result) {
        if (result == null || !result.isFound()) {
            return true;
        }
        List<AlgorithmResult.RouteSegment> segs = result.getSegments();
        long prevTime = result.getRequestedDepartureSeconds();
        Long prevStop = null;

        for (AlgorithmResult.RouteSegment seg : segs) {
            if (seg.departureSeconds() < prevTime) {
                return false;
            }
            if (seg.arrivalSeconds() < seg.departureSeconds()) {
                return false;
            }
            if (prevStop != null && seg.fromStopPk() != prevStop) {
                return false;
            }
            if (seg.transferType() != null && seg.transferType() == 3) {
                return false;
            }
            prevTime = seg.arrivalSeconds();
            prevStop = seg.toStopPk();
        }
        return true;
    }
}
