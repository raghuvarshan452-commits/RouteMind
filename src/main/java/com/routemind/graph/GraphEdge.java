package com.routemind.graph;

import com.routemind.model.TransportMode;

import java.util.Objects;

/**
 * Immutable directed edge in the multimodal {@link TransportGraph}.
 *
 * <p>Supports both scheduled {@link EdgeType#RIDE} edges (preserving trip, route,
 * transport mode, and extended GTFS departure/arrival seconds) and transfer edges
 * ({@link EdgeType#OFFICIAL_TRANSFER}, {@link EdgeType#ESTIMATED_WALKING},
 * {@link EdgeType#UNVERIFIED_POTENTIAL}) with optional GTFS transfer restrictions.</p>
 */
public final class GraphEdge {

    private final long fromStopPk;
    private final long toStopPk;
    private final EdgeType edgeType;
    private final Long tripPk;
    private final Long routePk;
    private final long feedId;
    private final TransportMode transportMode;
    private final long departureSeconds;
    private final long arrivalSeconds;
    private final long travelTimeSeconds;
    private final double distanceMeters;
    private final int minimumTransferSeconds;
    private final String verificationLevel;

    // Optional official GTFS transfer metadata & route/trip restrictions
    private final Integer transferType;
    private final Long fromRoutePk;
    private final Long toRoutePk;
    private final Long fromTripPk;
    private final Long toTripPk;

    private GraphEdge(Builder builder) {
        this.fromStopPk = builder.fromStopPk;
        this.toStopPk = builder.toStopPk;
        this.edgeType = Objects.requireNonNull(builder.edgeType, "edgeType must not be null");
        this.tripPk = builder.tripPk;
        this.routePk = builder.routePk;
        this.feedId = builder.feedId;
        this.transportMode = builder.transportMode;
        this.departureSeconds = builder.departureSeconds;
        this.arrivalSeconds = builder.arrivalSeconds;
        this.travelTimeSeconds = builder.travelTimeSeconds;
        this.distanceMeters = builder.distanceMeters;
        this.minimumTransferSeconds = builder.minimumTransferSeconds;
        this.verificationLevel = builder.verificationLevel;
        this.transferType = builder.transferType;
        this.fromRoutePk = builder.fromRoutePk;
        this.toRoutePk = builder.toRoutePk;
        this.fromTripPk = builder.fromTripPk;
        this.toTripPk = builder.toTripPk;
    }

    public static Builder builder(long fromStopPk, long toStopPk, EdgeType edgeType) {
        return new Builder(fromStopPk, toStopPk, edgeType);
    }

    public long getFromStopPk() {
        return fromStopPk;
    }

    public long getToStopPk() {
        return toStopPk;
    }

    public EdgeType getEdgeType() {
        return edgeType;
    }

    public Long getTripPk() {
        return tripPk;
    }

    public Long getRoutePk() {
        return routePk;
    }

    public long getFeedId() {
        return feedId;
    }

    public TransportMode getTransportMode() {
        return transportMode;
    }

    public long getDepartureSeconds() {
        return departureSeconds;
    }

    public long getArrivalSeconds() {
        return arrivalSeconds;
    }

    public long getTravelTimeSeconds() {
        return travelTimeSeconds;
    }

    public double getDistanceMeters() {
        return distanceMeters;
    }

    public int getMinimumTransferSeconds() {
        return minimumTransferSeconds;
    }

    public String getVerificationLevel() {
        return verificationLevel;
    }

    public Integer getTransferType() {
        return transferType;
    }

    public Long getFromRoutePk() {
        return fromRoutePk;
    }

    public Long getToRoutePk() {
        return toRoutePk;
    }

    public Long getFromTripPk() {
        return fromTripPk;
    }

    public Long getToTripPk() {
        return toTripPk;
    }

    public boolean isRideEdge() {
        return edgeType == EdgeType.RIDE;
    }

    public boolean isTransferEdge() {
        return edgeType != EdgeType.RIDE;
    }

    /**
     * Returns a structural deduplication key preserving distinct scheduled services
     * and all GTFS transfer metadata (feed ID, transfer type, minimum transfer time,
     * and optional route/trip restrictions) without collapsing distinct records.
     */
    public String structuralKey() {
        if (isRideEdge()) {
            return "RIDE|" + feedId + "|" + fromStopPk + "|" + toStopPk + "|" + routePk
                    + "|" + tripPk + "|" + departureSeconds + "|" + arrivalSeconds;
        }
        return edgeType.name() + "|" + feedId + "|" + fromStopPk + "|" + toStopPk
                + "|" + verificationLevel + "|" + transferType + "|" + minimumTransferSeconds
                + "|" + fromRoutePk + "|" + toRoutePk + "|" + fromTripPk + "|" + toTripPk;
    }

    public static final class Builder {
        private final long fromStopPk;
        private final long toStopPk;
        private final EdgeType edgeType;
        private Long tripPk;
        private Long routePk;
        private long feedId;
        private TransportMode transportMode;
        private long departureSeconds;
        private long arrivalSeconds;
        private long travelTimeSeconds;
        private double distanceMeters;
        private int minimumTransferSeconds;
        private String verificationLevel;
        private Integer transferType;
        private Long fromRoutePk;
        private Long toRoutePk;
        private Long fromTripPk;
        private Long toTripPk;

        private Builder(long fromStopPk, long toStopPk, EdgeType edgeType) {
            this.fromStopPk = fromStopPk;
            this.toStopPk = toStopPk;
            this.edgeType = edgeType;
        }

        public Builder tripPk(Long tripPk) {
            this.tripPk = tripPk;
            return this;
        }

        public Builder routePk(Long routePk) {
            this.routePk = routePk;
            return this;
        }

        public Builder feedId(long feedId) {
            this.feedId = feedId;
            return this;
        }

        public Builder transportMode(TransportMode transportMode) {
            this.transportMode = transportMode;
            return this;
        }

        public Builder departureSeconds(long departureSeconds) {
            this.departureSeconds = departureSeconds;
            return this;
        }

        public Builder arrivalSeconds(long arrivalSeconds) {
            this.arrivalSeconds = arrivalSeconds;
            return this;
        }

        public Builder travelTimeSeconds(long travelTimeSeconds) {
            this.travelTimeSeconds = travelTimeSeconds;
            return this;
        }

        public Builder distanceMeters(double distanceMeters) {
            this.distanceMeters = distanceMeters;
            return this;
        }

        public Builder minimumTransferSeconds(int minimumTransferSeconds) {
            this.minimumTransferSeconds = minimumTransferSeconds;
            return this;
        }

        public Builder verificationLevel(String verificationLevel) {
            this.verificationLevel = verificationLevel;
            return this;
        }

        public Builder transferType(Integer transferType) {
            this.transferType = transferType;
            return this;
        }

        public Builder fromRoutePk(Long fromRoutePk) {
            this.fromRoutePk = fromRoutePk;
            return this;
        }

        public Builder toRoutePk(Long toRoutePk) {
            this.toRoutePk = toRoutePk;
            return this;
        }

        public Builder fromTripPk(Long fromTripPk) {
            this.fromTripPk = fromTripPk;
            return this;
        }

        public Builder toTripPk(Long toTripPk) {
            this.toTripPk = toTripPk;
            return this;
        }

        public GraphEdge build() {
            return new GraphEdge(this);
        }
    }
}
