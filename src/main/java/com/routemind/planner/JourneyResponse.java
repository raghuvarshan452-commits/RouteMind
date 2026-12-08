package com.routemind.planner;

import java.util.Collections;
import java.util.List;

/**
 * Response returned by {@link com.routemind.planner.service.JourneyPlanningService},
 * containing up to the requested number of distinct, validated, ranked journey options.
 */
public final class JourneyResponse {

    private final JourneyRequest request;
    private final List<JourneyOption> options;
    private final boolean found;
    private final String statusMessage;
    private final long planningDurationMs;

    public JourneyResponse(JourneyRequest request, List<JourneyOption> options,
                           boolean found, String statusMessage, long planningDurationMs) {
        this.request = request;
        this.options = Collections.unmodifiableList(options);
        this.found = found;
        this.statusMessage = statusMessage;
        this.planningDurationMs = planningDurationMs;
    }

    public JourneyRequest getRequest() {
        return request;
    }

    public List<JourneyOption> getOptions() {
        return options;
    }

    public boolean isFound() {
        return found;
    }

    public String getStatusMessage() {
        return statusMessage;
    }

    public long getPlanningDurationMs() {
        return planningDurationMs;
    }
}
