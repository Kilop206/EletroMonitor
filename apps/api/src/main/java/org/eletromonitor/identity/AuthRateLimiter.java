package org.eletromonitor.identity;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class AuthRateLimiter {
    private static final long WINDOW = Duration.ofMinutes(1).toNanos();
    private static final int MAX_CLIENTS = 4096;
    private static final int MAX_REQUESTS = 20;

    private final AuthSettings settings;
    private final Map<String, Integer> requests = new HashMap<>();
    private long startedAt = System.nanoTime();

    AuthRateLimiter(AuthSettings settings) {
        this.settings = settings;
    }

    synchronized void check(HttpServletRequest request) {
        check(request, "account", MAX_REQUESTS);
    }

    synchronized void checkRenewal(HttpServletRequest request) {
        check(request, "renewal", 120);
    }

    private void check(HttpServletRequest request, String action, int limit) {
        long now = System.nanoTime();
        if (now - startedAt >= WINDOW) {
            startedAt = now;
            requests.clear();
        }
        String address = request.getRemoteAddr();
        String forwarded = request.getHeader("X-Real-IP");
        if (settings.trustedProxy() && forwarded != null && forwarded.matches("[a-fA-F0-9:.]{1,45}")) {
            address = forwarded;
        }
        String key = action + ':' + address;
        if ((!requests.containsKey(key) && requests.size() >= MAX_CLIENTS)
                || requests.getOrDefault(key, 0) >= limit) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Tente novamente em um minuto");
        }
        requests.merge(key, 1, Integer::sum);
    }
}
