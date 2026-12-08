package com.routemind.graph.exception;

/**
 * Unchecked or checked domain exception thrown when multimodal transport graph
 * construction encounters an unrecoverable database or structural failure.
 */
public class GraphBuildException extends RuntimeException {

    public GraphBuildException(String message) {
        super(message);
    }

    public GraphBuildException(String message, Throwable cause) {
        super(message, cause);
    }
}
