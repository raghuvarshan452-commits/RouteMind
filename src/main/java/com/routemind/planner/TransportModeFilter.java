package com.routemind.planner;

import com.routemind.model.TransportMode;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Predefined multimodal transport mode filters for journey planning.
 */
public enum TransportModeFilter {

    BUS_ONLY(EnumSet.of(TransportMode.MTC_BUS)),
    METRO_ONLY(EnumSet.of(TransportMode.CHENNAI_METRO)),
    SUBURBAN_ONLY(EnumSet.of(TransportMode.SUBURBAN_RAIL)),
    MRTS_ONLY(EnumSet.of(TransportMode.MRTS)),
    BUS_METRO(EnumSet.of(TransportMode.MTC_BUS, TransportMode.CHENNAI_METRO)),
    BUS_RAIL(EnumSet.of(TransportMode.MTC_BUS, TransportMode.SUBURBAN_RAIL, TransportMode.MRTS)),
    METRO_RAIL(EnumSet.of(TransportMode.CHENNAI_METRO, TransportMode.SUBURBAN_RAIL, TransportMode.MRTS)),
    ALL_MODES(EnumSet.allOf(TransportMode.class));

    private final Set<TransportMode> allowedModes;

    TransportModeFilter(Set<TransportMode> allowedModes) {
        this.allowedModes = Collections.unmodifiableSet(allowedModes);
    }

    public Set<TransportMode> getAllowedModes() {
        return allowedModes;
    }
}
