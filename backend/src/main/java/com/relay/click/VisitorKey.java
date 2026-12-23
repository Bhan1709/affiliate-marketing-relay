package com.relay.click;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.relay.shared.Hashing;

@Component
public class VisitorKey {
     private final byte[] secret;

     public VisitorKey(ClickProperties properties) {
        this.secret = properties.secret().getBytes(StandardCharsets.UTF_8);
    }

    /**
     * A stable, non-reversible fingerprint of a visitor.
     * A profile ID from our {@code relay_pid} cookie is preferred; otherwise
     * the address and browser are used.
     */
    public String from(String profileId, String ipAddress, String userAgent) {
        if (notBlank(profileId)) {
            return hash("cookie|" + profileId);
        }
        if (notBlank(ipAddress) || notBlank(userAgent)) {
            return hash("request|" + orEmpty(ipAddress) + "|" + orEmpty(userAgent));
        }
        // Nothing at all to go on. Use a one-off value rather than merging strangers.
        return hash("random|" + UUID.randomUUID());
    }

    private String hash(String value) {
        return Hashing.hex(Hashing.hmacSha256(secret, value));
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static String orEmpty(String value) {
        return value == null ? "" : value;
    }
}
