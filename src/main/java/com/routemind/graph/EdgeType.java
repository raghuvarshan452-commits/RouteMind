package com.routemind.graph;

/**
 * Classification of directed edges in the multimodal {@link TransportGraph}.
 */
public enum EdgeType {
    /** Scheduled in-vehicle transit segment between consecutive stops of a trip. */
    RIDE,

    /** Officially verified GTFS transfer (from {@code transfers} or {@code OFFICIAL_GTFS} interchange). */
    OFFICIAL_TRANSFER,

    /** Geographically estimated walking transfer between nearby stops (not an official interchange). */
    ESTIMATED_WALKING,

    /** Unverified potential interchange requiring explicit verification before unrestricted routing. */
    UNVERIFIED_POTENTIAL
}
