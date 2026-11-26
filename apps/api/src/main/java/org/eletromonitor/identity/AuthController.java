package org.eletromonitor.identity;

import java.time.Duration;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.mail.MailException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth")
class AuthController {
    private static final String REFRESH_COOKIE = "em_refresh";
    private static final String SESSION_HEADER = "X-EletroMonitor-Session";
    private static final String TOKEN_PATTERN = "[A-Za-z0-9_-]{43}";
    private static final Logger LOG = LoggerFactory.getLogger(AuthController.class);
    private final IdentityService users;
    private final AuthSettings settings;
    private final AuthRateLimiter limiter;

    AuthController(IdentityService users, AuthSettings settings, AuthRateLimiter limiter) {
        this.users = users;
        this.settings = settings;
        this.limiter = limiter;
    }

    record EmailInput(@NotBlank @Email @Size(max = 254) String email) {}
    record LoginInput(@NotBlank @Email @Size(max = 254) String email, @NotBlank @Size(max = 128) String password) {}
    record Confirmation(@NotBlank @Pattern(regexp = TOKEN_PATTERN) String token,
                        @NotBlank @Size(max = 120) String displayName,
                        @NotBlank @Size(min = 12, max = 128) String password) {}
    record Reset(@NotBlank @Pattern(regexp = TOKEN_PATTERN) String token,
                 @NotBlank @Size(min = 12, max = 128) String password) {}
    record AccessToken(String accessToken, UUID userId) {}

    @PostMapping(value = "/register", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Void> register(@Valid @RequestBody EmailInput input, HttpServletRequest request) {
        return sendChallenge(input.email(), true, request);
    }

    @PostMapping(value = "/confirm", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Void> confirm(@Valid @RequestBody Confirmation input, HttpServletRequest request) {
        limiter.check(request);
        users.confirm(input.token(), input.displayName(), input.password());
        return ResponseEntity.noContent().build();
    }

    @PostMapping(value = "/login", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<AccessToken> login(@Valid @RequestBody LoginInput input, HttpServletRequest request) {
        limiter.check(request);
        return respond(users.login(input.email(), input.password()));
    }

    @PostMapping(value = "/forgot-password", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Void> forgot(@Valid @RequestBody EmailInput input, HttpServletRequest request) {
        return sendChallenge(input.email(), false, request);
    }

    @PostMapping(value = "/reset-password", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Void> reset(@Valid @RequestBody Reset input, HttpServletRequest request) {
        limiter.check(request);
        users.resetPassword(input.token(), input.password());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/refresh")
    ResponseEntity<AccessToken> refresh(@RequestHeader(name = SESSION_HEADER, required = false) String header,
                                       @CookieValue(name = REFRESH_COOKIE, required = false) String refresh,
                                       HttpServletRequest request) {
        requireSessionHeader(header);
        if (refresh == null) return ResponseEntity.noContent().build();
        limiter.checkRenewal(request);
        return respond(users.refresh(refresh));
    }

    @PostMapping("/logout")
    ResponseEntity<Void> logout(@RequestHeader(name = SESSION_HEADER, required = false) String header,
                                @CookieValue(name = REFRESH_COOKIE, required = false) String refresh) {
        requireSessionHeader(header);
        users.logout(refresh);
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO)).build();
    }

    @GetMapping("/me")
    IdentityStore.User me(@AuthenticationPrincipal Jwt principal) {
        return users.profile(UUID.fromString(principal.getSubject()));
    }

    private ResponseEntity<Void> sendChallenge(String email, boolean registration, HttpServletRequest request) {
        limiter.check(request);
        try {
            users.sendChallenge(email, registration);
        } catch (MailException exception) {
            LOG.warn("O servidor SMTP recusou um e-mail de autenticação");
        }
        return ResponseEntity.accepted().build();
    }

    private ResponseEntity<AccessToken> respond(IdentityService.Credentials credentials) {
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE,
            cookie(credentials.refreshToken(), IdentityService.SESSION_LIFETIME))
            .body(new AccessToken(credentials.accessToken(), credentials.userId()));
    }

    private String cookie(String value, Duration maxAge) {
        return ResponseCookie.from(REFRESH_COOKIE, value).httpOnly(true).secure(settings.secureCookies())
            .sameSite("Strict").path("/api/auth").maxAge(maxAge).build().toString();
    }

    private static void requireSessionHeader(String header) {
        if (!"1".equals(header)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }
}
