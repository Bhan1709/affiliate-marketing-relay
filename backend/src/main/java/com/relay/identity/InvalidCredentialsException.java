package com.relay.identity;

/** Raised when a login email/password pair does not match an active operator. */
public class InvalidCredentialsException extends RuntimeException {
    public InvalidCredentialsException(String message) {
        super(message);
    }
}
