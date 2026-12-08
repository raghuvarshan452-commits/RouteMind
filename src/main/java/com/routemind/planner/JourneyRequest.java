package com.routemind.planner;

import com.routemind.model.TransportMode;
import com.routemind.planner.exception.JourneyPlanningException;

import java.time.LocalDate;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Validated, immutable multimodal journey planning request.
 */
public final class JourneyRequest {

    private final long sourceStopPk;
    private final long destinationStopPk;
    private final LocalDate travelDate;
    private final long departureTimeSeconds;
    private final Set<TransportMode> allowedModes;
    private final int maxTransfers;
    private final double maxWalkingDistanceMeters;
    private final boolean estimatedWalkingEnabled;
    private final boolean unverifiedConnectionsEnabled;
    private final int requestedAlternatives;
    private final JourneyRanking ranking;

    private JourneyRequest(Builder b) {
        if (b.sourceStopPk <= 0) {
            throw new JourneyPlanningException("sourceStopPk must be positive: " + b.sourceStopPk);
        }
        if (b.destinationStopPk <= 0) {
            throw new JourneyPlanningException("destinationStopPk must be positive: " + b.destinationStopPk);
        }
        if (b.travelDate == null) {
            throw new JourneyPlanningException("travelDate must not be null.");
        }
        if (b.departureTimeSeconds < 0) {
            throw new JourneyPlanningException("departureTimeSeconds must be non-negative: " + b.departureTimeSeconds);
        }
        if (b.allowedModes == null || b.allowedModes.isEmpty()) {
            throw new JourneyPlanningException("At least one TransportMode must be allowed.");
        }
        if (b.maxTransfers < 0) {
            throw new JourneyPlanningException("maxTransfers must be non-negative: " + b.maxTransfers);
        }
        if (b.maxWalkingDistanceMeters < 0 || !Double.isFinite(b.maxWalkingDistanceMeters)) {
            throw new JourneyPlanningException("maxWalkingDistanceMeters must be finite and non-negative.");
        }
        if (b.requestedAlternatives < 1 || b.requestedAlternatives > 5) {
            throw new JourneyPlanningException("requestedAlternatives must be between 1 and 5.");
        }

        this.sourceStopPk = b.sourceStopPk;
        this.destinationStopPk = b.destinationStopPk;
        this.travelDate = b.travelDate;
        this.departureTimeSeconds = b.departureTimeSeconds;
        this.allowedModes = Collections.unmodifiableSet(EnumSet.copyOf(b.allowedModes));
        this.maxTransfers = b.maxTransfers;
        this.maxWalkingDistanceMeters = b.maxWalkingDistanceMeters;
        this.estimatedWalkingEnabled = b.estimatedWalkingEnabled;
        this.unverifiedConnectionsEnabled = b.unverifiedConnectionsEnabled;
        this.requestedAlternatives = b.requestedAlternatives;
        this.ranking = (b.ranking != null) ? b.ranking : JourneyRanking.FASTEST;
    }

    public static Builder builder(long sourceStopPk, long destinationStopPk,
                                  LocalDate travelDate, long departureTimeSeconds) {
        return new Builder(sourceStopPk, destinationStopPk, travelDate, departureTimeSeconds);
    }

    public long getSourceStopPk() {
        return sourceStopPk;
    }

    public long getDestinationStopPk() {
        return destinationStopPk;
    }

    public LocalDate getTravelDate() {
        return travelDate;
    }

    public long getDepartureTimeSeconds() {
        return departureTimeSeconds;
    }

    public Set<TransportMode> getAllowedModes() {
        return allowedModes;
    }

    public int getMaxTransfers() {
        return maxTransfers;
    }

    public double getMaxWalkingDistanceMeters() {
        return maxWalkingDistanceMeters;
    }

    public boolean isEstimatedWalkingEnabled() {
        return estimatedWalkingEnabled;
    }

    public boolean isUnverifiedConnectionsEnabled() {
        return unverifiedConnectionsEnabled;
    }

    public int getRequestedAlternatives() {
        return requestedAlternatives;
    }

    public JourneyRanking getRanking() {
        return ranking;
    }

    public static final class Builder {
        private final long sourceStopPk;
        private final long destinationStopPk;
        private final LocalDate travelDate;
        private final long departureTimeSeconds;
        private Set<TransportMode> allowedModes = TransportModeFilter.ALL_MODES.getAllowedModes();
        private int maxTransfers = 4;
        private double maxWalkingDistanceMeters = 1500.0;
        private boolean estimatedWalkingEnabled = true;
        private boolean unverifiedConnectionsEnabled = false;
        private int requestedAlternatives = 3;
        private JourneyRanking ranking = JourneyRanking.FASTEST;

        private Builder(long sourceStopPk, long destinationStopPk, LocalDate travelDate, long departureTimeSeconds) {
            this.sourceStopPk = sourceStopPk;
            this.destinationStopPk = destinationStopPk;
            this.travelDate = travelDate;
            this.departureTimeSeconds = departureTimeSeconds;
        }

        public Builder modeFilter(TransportModeFilter filter) {
            if (filter == null) {
                throw new JourneyPlanningException("TransportModeFilter must not be null.");
            }
            this.allowedModes = filter.getAllowedModes();
            return this;
        }

        public Builder allowedModes(Set<TransportMode> modes) {
            this.allowedModes = modes;
            return this;
        }

        public Builder maxTransfers(int maxTransfers) {
            this.maxTransfers = maxTransfers;
            return this;
        }

        public Builder maxWalkingDistanceMeters(double meters) {
            this.maxWalkingDistanceMeters = meters;
            return this;
        }

        public Builder estimatedWalkingEnabled(boolean enabled) {
            this.estimatedWalkingEnabled = enabled;
            return this;
        }

        public Builder unverifiedConnectionsEnabled(boolean enabled) {
            this.unverifiedConnectionsEnabled = enabled;
            return this;
        }

        public Builder requestedAlternatives(int count) {
            this.requestedAlternatives = count;
            return this;
        }

        public Builder ranking(JourneyRanking ranking) {
            this.ranking = ranking;
            return this;
        }

        public JourneyRequest build() {
            return new JourneyRequest(this);
        }
    }
}
