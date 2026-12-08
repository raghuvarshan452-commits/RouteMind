package com.routemind.planner.exception;

/**
 * Domain exception thrown when a journey planning request is invalid or cannot
 * be executed due to missing stops or invalid configuration.
 */
public class JourneyPlanningException extends RuntimeException {

    public JourneyPlanningException(String message) {
        super(message);
    }

    public JourneyPlanningException(String message, Throwable cause) {
        super(message, cause);
    }
}
