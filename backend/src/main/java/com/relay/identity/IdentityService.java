package com.relay.identity;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Locale;
import java.util.Optional;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * Issues and checks operator tokens. Tokens are random strings; only their
 * SHA-256 hashes are stored, so a leaked database cannot be replayed as logins.
 */
@Service
public class IdentityService {

    // A real BCrypt hash so a missing email costs roughly as much as a wrong password.
    private static final String DUMMY_HASH =
            "$2a$10$ZYjjbReSagWyE6/Wg4EnZuSjYyQMnYJnKZ77UVnWF0t1jyNbRGc3W";
    private static final int TOKEN_BYTES = 32;

    private final IdentityRepository repository;
    private final PasswordEncoder passwordEncoder;
    private final IdentityProperties properties;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public IdentityService(IdentityRepository repository, PasswordEncoder passwordEncoder,
                           IdentityProperties properties, Clock clock) {
        this.repository = repository;
        this.passwordEncoder = passwordEncoder;
        this.properties = properties;
        this.clock = clock;
    }

    public LoginResult login(String email, String password) {
        String normalized = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        IdentityRepository.StoredUser user = repository.findByEmail(normalized).orElse(null);
        String hash = user == null ? DUMMY_HASH : user.passwordHash();
        boolean passwordMatches = passwordEncoder.matches(password == null ? "" : password, hash);
        if (user == null || !user.active() || !passwordMatches) {
            throw new InvalidCredentialsException("Email or password is incorrect");
        }
        AuthenticatedUser principal = new AuthenticatedUser(
                user.id(), user.email(), user.displayName(), user.role());
        IssuedToken session = issue(principal.id(), TokenKind.SESSION, properties.sessionTtl());
        return new LoginResult(session.token(), session.expiresAt(), principal);
    }

    public IssuedToken issueStreamToken(AuthenticatedUser user) {
        return issue(user.id(), TokenKind.STREAM, properties.streamTtl());
    }

    private IssuedToken issue(long userId, TokenKind kind, Duration ttl) {
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        LocalDateTime now = nowUtc();
        LocalDateTime expiresAt = now.plus(ttl);
        repository.deleteOldTokens(now.minusDays(1));
        repository.insertToken(userId, hash(raw), kind, expiresAt);
        return new IssuedToken(raw, expiresAt);
    }

    public Optional<AuthenticatedUser> authenticateSession(String rawToken) {
        return authenticate(rawToken, TokenKind.SESSION);
    }

    public Optional<AuthenticatedUser> authenticateStream(String rawToken) {
        return authenticate(rawToken, TokenKind.STREAM);
    }

    private Optional<AuthenticatedUser> authenticate(String rawToken, TokenKind kind) {
        if (rawToken == null || rawToken.isBlank()) {
            return Optional.empty();
        }
        return repository.findActiveUserByToken(hash(rawToken.trim()), kind, nowUtc());
    }

    public void logout(String rawToken) {
        if (rawToken != null && !rawToken.isBlank()) {
            repository.revokeToken(hash(rawToken.trim()), nowUtc());
        }
    }

    private LocalDateTime nowUtc() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    private static String hash(String rawToken) {
        return TokenHash.of(rawToken);
    }

    public record IssuedToken(String token, LocalDateTime expiresAt) {
    }

    public record LoginResult(String token, LocalDateTime expiresAt, AuthenticatedUser user) {
    }
}
