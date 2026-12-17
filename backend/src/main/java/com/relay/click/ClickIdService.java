package com.relay.click;

import com.github.f4b6a3.ulid.UlidCreator;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;

@Service
public class ClickIdService {
    private static final String ALGORITHM = "HmacSHA256";
    private static final int ULID_LENGTH = 26;
    private static final int SIGNATURE_LENGTH = 6;

    private final byte[] secret;

    public ClickIdService(ClickProperties properties) {
        this.secret = properties.secret().getBytes(StandardCharsets.UTF_8);
    }

    private String sign(String ulid) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(secret, ALGORITHM));
            byte[] hash = mac.doFinal(ulid.getBytes(StandardCharsets.UTF_8));
            String encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
            return encoded.substring(0, SIGNATURE_LENGTH);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 is not available", e);
        }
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
