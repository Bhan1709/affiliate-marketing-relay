package com.relay.click;

import com.github.f4b6a3.ulid.UlidCreator;
import com.relay.shared.Hashing;

import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;

@Service
public class ClickIdService {
    private static final int ULID_LENGTH = 26;
    private static final int SIGNATURE_LENGTH = 6;

    private final byte[] secret;

    public ClickIdService(ClickProperties properties) {
        this.secret = properties.secret().getBytes(StandardCharsets.UTF_8);
    }

    private String sign(String ulid) {
        byte[] hash = Hashing.hmacSha256(secret, ulid);
        String encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
        return encoded.substring(0, SIGNATURE_LENGTH);
    }

    /** Makes a new click ID: a sortable ULID, a dot, and a signature. */
    public String mint() {
        String ulid = UlidCreator.getUlid().toString();
        return ulid + "." + sign(ulid);
    }

    /** True only if this looks like a click ID that we created. */
    public boolean verify(String clickId) {
        if (clickId == null) {
            return false;
        }
        int dot = clickId.indexOf('.');
        if (dot != ULID_LENGTH || clickId.length() != ULID_LENGTH + 1 + SIGNATURE_LENGTH) {
            return false;
        }
        String ulid = clickId.substring(0, dot);
        String givenSignature = clickId.substring(dot + 1);
        String expectedSignature = sign(ulid);

        return MessageDigest.isEqual(
                givenSignature.getBytes(StandardCharsets.UTF_8),
                expectedSignature.getBytes(StandardCharsets.UTF_8));
    }
}
