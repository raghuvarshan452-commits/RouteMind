package com.routemind.algorithm;

import com.routemind.graph.GraphEdge;

/**
 * Predecessor-linked search label used by {@link TimeDependentDijkstra} to
 * maintain priority ordering and reconstruct exact scheduled journey segments.
 */
public final class JourneyLabel implements Comparable<JourneyLabel> {

    private final JourneyState state;
    private final JourneyLabel previous;
    private final GraphEdge edgeUsed;
    private final long boardingSeconds;
    private final long alightingSeconds;
    private final long waitingSeconds;
    private final boolean frequencyBased;

    public JourneyLabel(JourneyState state, JourneyLabel previous, GraphEdge edgeUsed,
                        long boardingSeconds, long alightingSeconds,
                        long waitingSeconds, boolean frequencyBased) {
        this.state = state;
        this.previous = previous;
        this.edgeUsed = edgeUsed;
        this.boardingSeconds = boardingSeconds;
        this.alightingSeconds = alightingSeconds;
        this.waitingSeconds = waitingSeconds;
        this.frequencyBased = frequencyBased;
    }

    public JourneyState getState() {
        return state;
    }

    public JourneyLabel getPrevious() {
        return previous;
    }

    public GraphEdge getEdgeUsed() {
        return edgeUsed;
    }

    public long getBoardingSeconds() {
        return boardingSeconds;
    }

    public long getAlightingSeconds() {
        return alightingSeconds;
    }

    public long getWaitingSeconds() {
        return waitingSeconds;
    }

    public boolean isFrequencyBased() {
        return frequencyBased;
    }

    @Override
    public int compareTo(JourneyLabel other) {
        return this.state.compareTo(other.state);
    }
}
