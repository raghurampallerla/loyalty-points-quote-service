package com.airline.rewardsquote.exception;


public class UpstreamCallException extends RuntimeException {
    public UpstreamCallException(String message, Throwable cause) {
        super(message, cause);
    }
}
