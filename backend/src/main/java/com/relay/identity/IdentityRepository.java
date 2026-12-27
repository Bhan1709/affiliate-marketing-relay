package com.relay.identity;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class IdentityRepository {

    private static final String FIND_USER_BY_EMAIL = """
            SELECT id, email, display_name, password_hash, role, active
            FROM admin_user
            WHERE email = :email
            """;

    private static final String INSERT_TOKEN = """
            INSERT INTO auth_token (user_id, token_hash, kind, expires_at)
            VALUES (:userId, :tokenHash, :kind, :expiresAt)
            """;

    private static final String FIND_USER_BY_TOKEN = """
            SELECT u.id, u.email, u.display_name, u.role
            FROM auth_token t
            JOIN admin_user u ON u.id = t.user_id
            WHERE t.token_hash = :tokenHash
              AND t.kind = :kind
              AND t.revoked_at IS NULL
              AND t.expires_at > :now
              AND u.active = 1
            """;

    private static final String REVOKE_TOKEN = """
            UPDATE auth_token
            SET revoked_at = :now
            WHERE token_hash = :tokenHash AND revoked_at IS NULL
            """;

    private static final String DELETE_OLD_TOKENS = """
            DELETE FROM auth_token
            WHERE expires_at < :cutoff
               OR (revoked_at IS NOT NULL AND revoked_at < :cutoff)
            """;

    private final JdbcClient jdbc;

    public IdentityRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<StoredUser> findByEmail(String email) {
        return jdbc.sql(FIND_USER_BY_EMAIL)
                .param("email", email)
                .query((rs, rowNum) -> new StoredUser(
                        rs.getLong("id"),
                        rs.getString("email"),
                        rs.getString("display_name"),
                        rs.getString("password_hash"),
                        Role.valueOf(rs.getString("role")),
                        rs.getBoolean("active")))
                .optional();
    }

    public void insertToken(long userId, String tokenHash, TokenKind kind,
                            LocalDateTime expiresAtUtc) {
        jdbc.sql(INSERT_TOKEN)
                .param("userId", userId)
                .param("tokenHash", tokenHash)
                .param("kind", kind.name())
                .param("expiresAt", expiresAtUtc)
                .update();
    }

    public Optional<AuthenticatedUser> findActiveUserByToken(String tokenHash, TokenKind kind,
                                                             LocalDateTime nowUtc) {
        return jdbc.sql(FIND_USER_BY_TOKEN)
                .param("tokenHash", tokenHash)
                .param("kind", kind.name())
                .param("now", nowUtc)
                .query((rs, rowNum) -> new AuthenticatedUser(
                        rs.getLong("id"),
                        rs.getString("email"),
                        rs.getString("display_name"),
                        Role.valueOf(rs.getString("role"))))
                .optional();
    }

    public int revokeToken(String tokenHash, LocalDateTime nowUtc) {
        return jdbc.sql(REVOKE_TOKEN)
                .param("tokenHash", tokenHash)
                .param("now", nowUtc)
                .update();
    }

    public int deleteOldTokens(LocalDateTime cutoffUtc) {
        return jdbc.sql(DELETE_OLD_TOKENS)
                .param("cutoff", cutoffUtc)
                .update();
    }

    public record StoredUser(
            long id,
            String email,
            String displayName,
            String passwordHash,
            Role role,
            boolean active) {
    }
}
