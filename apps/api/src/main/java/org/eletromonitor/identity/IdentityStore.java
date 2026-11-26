package org.eletromonitor.identity;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

@Repository
class IdentityStore {
    private final JdbcClient jdbc;

    IdentityStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    record User(UUID id, String email, String displayName, boolean superAdmin) {}
    record Login(User user, String passwordHash) {}
    record Session(UUID id, UUID userId) {}

    Optional<Login> lockLogin(String email) {
        return jdbc.sql("""
                SELECT id, email, display_name, super_admin, password_hash
                FROM app_users WHERE email = :email FOR UPDATE
                """).param("email", email)
            .query((rs, row) -> new Login(new User(rs.getObject("id", UUID.class), rs.getString("email"),
                rs.getString("display_name"), rs.getBoolean("super_admin")), rs.getString("password_hash")))
            .optional();
    }

    Optional<User> byEmail(String email) {
        return jdbc.sql("SELECT id, email, display_name, super_admin FROM app_users WHERE email = ?")
            .param(email).query(User.class).optional();
    }

    User byId(UUID id) {
        return jdbc.sql("SELECT id, email, display_name, super_admin FROM app_users WHERE id = ?")
            .param(id).query(User.class).single();
    }

    boolean create(User user, String passwordHash) {
        return jdbc.sql("""
                INSERT INTO app_users (id, email, display_name, password_hash, super_admin)
                VALUES (?, ?, ?, ?, ?) ON CONFLICT (email) DO NOTHING
                """).params(user.id(), user.email(), user.displayName(), passwordHash, user.superAdmin()).update() == 1;
    }

    boolean superAdminExists() {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM app_users WHERE super_admin)").query(Boolean.class).single();
    }

    void lockBootstrap() {
        jdbc.sql("SELECT pg_advisory_xact_lock(9140251701)").query((rs, row) -> true).single();
    }

    boolean issueChallenge(String email, String purpose, String digest) {
        return jdbc.sql("""
                INSERT INTO account_challenges (email, purpose, token_hash, issued_at, expires_at)
                VALUES (?, ?, ?, now(), now() + interval '30 minutes')
                ON CONFLICT (email, purpose) DO UPDATE
                SET token_hash = excluded.token_hash, issued_at = excluded.issued_at, expires_at = excluded.expires_at
                WHERE account_challenges.issued_at <= now() - interval '1 minute'
                """).params(email, purpose, digest).update() == 1;
    }

    Optional<String> consumeChallenge(String purpose, String digest) {
        return jdbc.sql("""
                DELETE FROM account_challenges WHERE purpose = ? AND token_hash = ? AND expires_at > now()
                RETURNING email
                """).params(purpose, digest).query(String.class).optional();
    }

    UUID changePassword(String email, String passwordHash) {
        return jdbc.sql("UPDATE app_users SET password_hash = ? WHERE email = ? RETURNING id")
            .params(passwordHash, email).query(UUID.class).single();
    }

    void createSession(Session session, String digest, Duration validity) {
        jdbc.sql("INSERT INTO auth_sessions VALUES (?, ?, ?, now() + make_interval(secs => ?))")
            .params(session.id(), session.userId(), digest, validity.toSeconds()).update();
    }

    Optional<Session> rotateSession(String previous, String next) {
        return jdbc.sql("""
                UPDATE auth_sessions SET refresh_hash = ? WHERE refresh_hash = ? AND expires_at > now()
                RETURNING id, user_id
                """).params(next, previous).query(Session.class).optional();
    }

    boolean activeSession(UUID sessionId, UUID userId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM auth_sessions WHERE id = ? AND user_id = ? AND expires_at > now())")
            .params(sessionId, userId).query(Boolean.class).single();
    }

    Optional<UUID> revokeSession(String digest) {
        return jdbc.sql("DELETE FROM auth_sessions WHERE refresh_hash = ? RETURNING user_id")
            .param(digest).query(UUID.class).optional();
    }

    void revokeAll(UUID userId) {
        jdbc.sql("DELETE FROM auth_sessions WHERE user_id = ?").param(userId).update();
    }

    void purgeExpiredCredentials() {
        jdbc.sql("DELETE FROM account_challenges WHERE expires_at <= now()").update();
        jdbc.sql("DELETE FROM auth_sessions WHERE expires_at <= now()").update();
    }
}
