package org.eletromonitor.identity;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class IdentityService {
    static final Duration SESSION_LIFETIME = Duration.ofDays(7);
    private final IdentityStore store;
    private final PasswordEncoder passwords;
    private final JwtEncoder encoder;
    private final AuthMailer mailer;
    private final AuditLog audit;
    private final String dummyHash;

    IdentityService(IdentityStore store, PasswordEncoder passwords, JwtEncoder encoder, AuthMailer mailer, AuditLog audit) {
        this.store = store;
        this.passwords = passwords;
        this.encoder = encoder;
        this.mailer = mailer;
        this.audit = audit;
        this.dummyHash = passwords.encode(Tokens.random());
    }

    record Credentials(String accessToken, String refreshToken, UUID userId) {}

    @Transactional
    void sendChallenge(String email, boolean registration) {
        mailer.requireDelivery();
        String normalized = normalize(email);
        if (store.byEmail(normalized).isPresent() == registration) return;
        String token = Tokens.random();
        if (store.issueChallenge(normalized, registration ? "REGISTER" : "RESET", Tokens.digest(token))) {
            mailer.send(normalized, registration, token);
        }
    }

    @Transactional
    void confirm(String token, String displayName, String password) {
        String email = consume(token, "REGISTER");
        UUID id = UUID.randomUUID();
        if (!store.create(new IdentityStore.User(id, email, displayName.strip(), false), passwords.encode(password))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Conta já confirmada");
        }
        audit.record(id, null, "ACCOUNT_CREATED", id);
    }

    @Transactional
    void resetPassword(String token, String password) {
        String email = consume(token, "RESET");
        UUID userId = store.changePassword(email, passwords.encode(password));
        store.revokeAll(userId);
        audit.record(userId, null, "PASSWORD_RESET", userId);
    }

    @Transactional
    Credentials login(String email, String password) {
        var login = store.lockLogin(normalize(email));
        boolean matches = passwords.matches(password, login.map(IdentityStore.Login::passwordHash).orElse(dummyHash));
        if (!matches || login.isEmpty()) throw unauthorized();

        UUID userId = login.get().user().id();
        var session = new IdentityStore.Session(UUID.randomUUID(), userId);
        String refresh = Tokens.random();
        store.createSession(session, Tokens.digest(refresh), SESSION_LIFETIME);
        audit.record(userId, null, "LOGIN", session.id());
        return credentials(session, refresh);
    }

    @Transactional
    Credentials refresh(String previous) {
        if (!validToken(previous)) throw unauthorized();
        String next = Tokens.random();
        var session = store.rotateSession(Tokens.digest(previous), Tokens.digest(next)).orElseThrow(IdentityService::unauthorized);
        return credentials(session, next);
    }

    @Transactional
    void logout(String refresh) {
        if (validToken(refresh)) {
            store.revokeSession(Tokens.digest(refresh)).ifPresent(user -> audit.record(user, null, "LOGOUT", user));
        }
    }

    IdentityStore.User profile(UUID id) {
        return store.byId(id);
    }

    @Transactional
    void bootstrap(String email, String password) {
        store.lockBootstrap();
        if (store.superAdminExists()) return;
        UUID id = UUID.randomUUID();
        if (!store.create(new IdentityStore.User(id, normalize(email), "Administração da plataforma", true), passwords.encode(password))) {
            throw new IllegalStateException("O e-mail de bootstrap já pertence a uma conta existente");
        }
        audit.record(id, null, "SUPER_ADMIN_CREATED", id);
    }

    private String consume(String token, String purpose) {
        return store.consumeChallenge(purpose, Tokens.digest(token)).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.BAD_REQUEST, "Link inválido ou expirado"));
    }

    private Credentials credentials(IdentityStore.Session session, String refresh) {
        Instant now = Instant.now();
        var claims = JwtClaimsSet.builder()
            .issuer(SecurityConfiguration.ISSUER).audience(List.of(SecurityConfiguration.AUDIENCE))
            .issuedAt(now).expiresAt(now.plus(Duration.ofMinutes(5)))
            .subject(session.userId().toString()).claim("sid", session.id().toString()).build();
        return new Credentials(encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
            .getTokenValue(), refresh, session.userId());
    }

    private static boolean validToken(String token) {
        return token != null && token.length() == 43 && token.matches("[A-Za-z0-9_-]{43}");
    }

    private static ResponseStatusException unauthorized() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Credenciais inválidas ou sessão expirada");
    }

    private static String normalize(String email) {
        return email.toLowerCase(Locale.ROOT);
    }
}
