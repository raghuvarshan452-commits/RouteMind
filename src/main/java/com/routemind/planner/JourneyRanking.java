package com.routemind.planner;

import java.util.Comparator;

/**
 * Configurable journey ranking strategies for ordering alternative {@link JourneyOption}s.
 */
public enum JourneyRanking {

    /** Minimum arrival time first, then fewest transfers, then least walking. */
    FASTEST(Comparator
            .comparingLong((JourneyOption o) -> o.getSummary().getArrivalSeconds())
            .thenComparingInt(o -> o.getSummary().getTotalTransfers())
            .thenComparingLong(o -> o.getSummary().getTotalWalkingSeconds())),

    /** Minimum vehicle changes first, with earliest arrival as secondary criterion. */
    FEWEST_TRANSFERS(Comparator
            .comparingInt((JourneyOption o) -> o.getSummary().getTotalTransfers())
            .thenComparingLong(o -> o.getSummary().getArrivalSeconds())
            .thenComparingLong(o -> o.getSummary().getTotalWalkingSeconds())),

    /** Minimum walking duration first, with earliest arrival as secondary criterion. */
    LEAST_WALKING(Comparator
            .comparingLong((JourneyOption o) -> o.getSummary().getTotalWalkingSeconds())
            .thenComparingLong(o -> o.getSummary().getArrivalSeconds())
            .thenComparingInt(o -> o.getSummary().getTotalTransfers()));

    private final Comparator<JourneyOption> comparator;

    JourneyRanking(Comparator<JourneyOption> comparator) {
        this.comparator = comparator;
    }

    public Comparator<JourneyOption> getComparator() {
        return comparator;
    }
}
