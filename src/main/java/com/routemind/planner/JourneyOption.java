package com.routemind.planner;

import java.util.Collections;
import java.util.List;

/**
 * Single ranked multimodal journey alternative containing ordered legs,
 * summary statistics, and a canonical route signature for duplicate elimination.
 */
public final class JourneyOption {

    private final String optionLabel;
    private final List<JourneyLeg> legs;
    private final JourneySummary summary;
    private final String routeSignature;

    public JourneyOption(String optionLabel, List<JourneyLeg> legs,
                         JourneySummary summary, String routeSignature) {
        this.optionLabel = optionLabel;
        this.legs = Collections.unmodifiableList(legs);
        this.summary = summary;
        this.routeSignature = routeSignature;
    }

    public String getOptionLabel() {
        return optionLabel;
    }

    public List<JourneyLeg> getLegs() {
        return legs;
    }

    public JourneySummary getSummary() {
        return summary;
    }

    public String getRouteSignature() {
        return routeSignature;
    }
}
