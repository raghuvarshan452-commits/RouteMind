package com.routemind.algorithm.exception;

/**
 * Domain exception thrown when schedule-aware routing encounters invalid input,
 * inconsistent schedule metadata, or an unrecoverable routing failure.
 */
public class RoutingException extends RuntimeException {

    public RoutingException(String message) {
        super(message);
    }

    public RoutingException(String message, Throwable cause) {
        super(message, cause);
    }
}
