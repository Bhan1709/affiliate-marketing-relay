package com.relay.identity;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Locale;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;

@RestController
public class AuthController {

    private final IdentityService identity;
    private final IdentityProperties properties;

    public AuthController(IdentityService identity, IdentityProperties properties) {
        this.identity = identity;
        this.properties = properties;
    }

    @PostMapping("/api/v1/auth/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        IdentityService.LoginResult result = identity.login(request.email(), request.password());
        return new LoginResponse(
                result.token(),
                toInstant(result.expiresAt()),
                UserView.from(result.user()));
    }

    @PostMapping("/api/v1/auth/logout")
    public ResponseEntity<Void> logout(
            @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        if (authorization != null && authorization.regionMatches(true, 0, "Bearer ", 0, 7)) {
            identity.logout(authorization.substring(7).trim());
        }
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/api/v1/auth/me")
    public UserView me(@AuthenticationPrincipal AuthenticatedUser user) {
        return UserView.from(user);
    }

    @PostMapping("/api/v1/auth/stream-token")
    public StreamTokenResponse streamToken(@AuthenticationPrincipal AuthenticatedUser user) {
        IdentityService.IssuedToken issued = identity.issueStreamToken(user);
        return new StreamTokenResponse(
                issued.token(),
                toInstant(issued.expiresAt()),
                properties.streamTtl().toSeconds());
    }

    private static Instant toInstant(java.time.LocalDateTime utc) {
        return utc.toInstant(ZoneOffset.UTC);
    }

    public record LoginResponse(String token, Instant expiresAt, UserView user) {
    }

    public record UserView(long id, String email, String displayName, String role) {
        static UserView from(AuthenticatedUser user) {
            return new UserView(
                    user.id(),
                    user.email(),
                    user.displayName(),
                    user.role().name().toLowerCase(Locale.ROOT));
        }
    }

    public record StreamTokenResponse(String token, Instant expiresAt, long expiresInSeconds) {
    }
}
