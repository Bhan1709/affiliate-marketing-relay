package com.relay.identity;

/** The operator attached to a valid session token. */
public record AuthenticatedUser(long id, String email, String displayName, Role role) {
}
