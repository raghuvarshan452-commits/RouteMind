package com.routemind.algorithm;

import com.routemind.model.TransportMode;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable configuration controlling search bounds, transport mode eligibility,
 * transfer limits, walking policy, and optional multi-criteria penalties for
 * {@link TimeDependentDijkstra}.
 */
public final class AlgorithmConfig {

    public static final long DEFAULT_MAX_SEARCH_DURATION_SECONDS = 6L * 3600L; // 6 hours
    public static final int DEFAULT_MAX_EXPLORED_STATES = 250_000;
    public static final int DEFAULT_MAX_TRANSFERS = 4;
    public static final double DEFAULT_MAX_WALKING_DISTANCE_METERS = 1500.0;

    private final long maxSearchDurationSeconds;
    private final int maxExploredStates;
    private final Set<TransportMode> allowedModes;
    private final int maxTransfers;
    private final boolean allowEstimatedWalking;
    private final boolean allowUnverifiedConnections;
    private final double maxWalkingDistanceMeters;
    private final long transferPenaltySeconds;
    private final double walkingWeightMultiplier;

    private AlgorithmConfig(Builder builder) {
        if (builder.maxSearchDurationSeconds <= 0) {
            throw new IllegalArgumentException("maxSearchDurationSeconds must be positive.");
        }
        if (builder.maxExploredStates <= 0) {
            throw new IllegalArgumentException("maxExploredStates must be positive.");
        }
        if (builder.maxTransfers < 0) {
            throw new IllegalArgumentException("maxTransfers must be non-negative.");
        }
        if (builder.maxWalkingDistanceMeters < 0 || !Double.isFinite(builder.maxWalkingDistanceMeters)) {
            throw new IllegalArgumentException("maxWalkingDistanceMeters must be finite and non-negative.");
        }
        if (builder.allowedModes == null || builder.allowedModes.isEmpty()) {
            throw new IllegalArgumentException("allowedModes must contain at least one TransportMode.");
        }
        if (builder.transferPenaltySeconds < 0) {
            throw new IllegalArgumentException("transferPenaltySeconds must be non-negative.");
        }
        if (builder.walkingWeightMultiplier < 1.0 || !Double.isFinite(builder.walkingWeightMultiplier)) {
            throw new IllegalArgumentException("walkingWeightMultiplier must be finite and >= 1.0.");
        }

        this.maxSearchDurationSeconds = builder.maxSearchDurationSeconds;
        this.maxExploredStates = builder.maxExploredStates;
        this.allowedModes = Collections.unmodifiableSet(EnumSet.copyOf(builder.allowedModes));
        this.maxTransfers = builder.maxTransfers;
        this.allowEstimatedWalking = builder.allowEstimatedWalking;
        this.allowUnverifiedConnections = builder.allowUnverifiedConnections;
        this.maxWalkingDistanceMeters = builder.maxWalkingDistanceMeters;
        this.transferPenaltySeconds = builder.transferPenaltySeconds;
        this.walkingWeightMultiplier = builder.walkingWeightMultiplier;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static AlgorithmConfig defaults() {
        return builder().build();
    }

    public long getMaxSearchDurationSeconds() {
        return maxSearchDurationSeconds;
    }

    public int getMaxExploredStates() {
        return maxExploredStates;
    }

    public Set<TransportMode> getAllowedModes() {
        return allowedModes;
    }

    public int getMaxTransfers() {
        return maxTransfers;
    }

    public boolean isAllowEstimatedWalking() {
        return allowEstimatedWalking;
    }

    public boolean isAllowUnverifiedConnections() {
        return allowUnverifiedConnections;
    }

    public double getMaxWalkingDistanceMeters() {
        return maxWalkingDistanceMeters;
    }

    public long getTransferPenaltySeconds() {
        return transferPenaltySeconds;
    }

    public double getWalkingWeightMultiplier() {
        return walkingWeightMultiplier;
    }

    public static final class Builder {
        private long maxSearchDurationSeconds = DEFAULT_MAX_SEARCH_DURATION_SECONDS;
        private int maxExploredStates = DEFAULT_MAX_EXPLORED_STATES;
        private Set<TransportMode> allowedModes = EnumSet.allOf(TransportMode.class);
        private int maxTransfers = DEFAULT_MAX_TRANSFERS;
        private boolean allowEstimatedWalking = true;
        private boolean allowUnverifiedConnections = false;
        private double maxWalkingDistanceMeters = DEFAULT_MAX_WALKING_DISTANCE_METERS;
        private long transferPenaltySeconds = 0L;
        private double walkingWeightMultiplier = 1.0;

        public Builder maxSearchDurationSeconds(long seconds) {
            this.maxSearchDurationSeconds = seconds;
            return this;
        }

        public Builder maxExploredStates(int states) {
            this.maxExploredStates = states;
            return this;
        }

        public Builder allowedModes(Set<TransportMode> modes) {
            this.allowedModes = Objects.requireNonNull(modes, "allowedModes must not be null");
            return this;
        }

        public Builder maxTransfers(int maxTransfers) {
            this.maxTransfers = maxTransfers;
            return this;
        }

        public Builder allowEstimatedWalking(boolean allow) {
            this.allowEstimatedWalking = allow;
            return this;
        }

        public Builder allowUnverifiedConnections(boolean allow) {
            this.allowUnverifiedConnections = allow;
            return this;
        }

        public Builder maxWalkingDistanceMeters(double meters) {
            this.maxWalkingDistanceMeters = meters;
            return this;
        }

        public Builder transferPenaltySeconds(long penaltySeconds) {
            this.transferPenaltySeconds = penaltySeconds;
            return this;
        }

        public Builder walkingWeightMultiplier(double multiplier) {
            this.walkingWeightMultiplier = multiplier;
            return this;
        }

        public AlgorithmConfig build() {
            return new AlgorithmConfig(this);
        }
    }
}
