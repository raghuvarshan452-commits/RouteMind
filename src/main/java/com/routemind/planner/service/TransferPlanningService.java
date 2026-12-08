package com.routemind.planner.service;

import com.routemind.algorithm.AlgorithmResult;
import com.routemind.graph.EdgeType;

/**
 * Formats and interprets multimodal transfer metadata (official GTFS transfer
 * types, estimated walking transfers, and unverified potential connections)
 * for passenger-facing {@link com.routemind.planner.JourneyLeg} objects.
 */
public class TransferPlanningService {

    public String describeTransfer(AlgorithmResult.RouteSegment segment) {
        if (segment.isRide()) {
            return null;
        }

        EdgeType type = segment.edgeType();
        if (type == EdgeType.OFFICIAL_TRANSFER) {
            Integer tType = segment.transferType();
            if (tType == null) {
                return "Official GTFS Interchange";
            }
            return switch (tType) {
                case 0 -> "Official GTFS Recommended Transfer";
                case 1 -> "Official GTFS Timed Transfer";
                case 2 -> "Official GTFS Minimum-Time Transfer";
                case 4 -> "Official GTFS In-Seat Transfer";
                case 5 -> "Official GTFS Alight-and-Reboard Transfer";
                default -> "Official GTFS Transfer (type=" + tType + ")";
            };
        }
        if (type == EdgeType.ESTIMATED_WALKING) {
            return String.format("Estimated Walking Connection (~%.0f m)", segment.distanceMeters());
        }
        if (type == EdgeType.UNVERIFIED_POTENTIAL) {
            return String.format("Unverified Potential Connection (~%.0f m, verification required)", segment.distanceMeters());
        }
        return "Transfer";
    }

    public boolean isForbiddenTransfer(Integer transferType) {
        return transferType != null && transferType == 3;
    }
}
