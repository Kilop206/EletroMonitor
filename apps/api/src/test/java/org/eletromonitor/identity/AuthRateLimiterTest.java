package org.eletromonitor.identity;

import java.net.URI;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AuthRateLimiterTest {
    @Test
    void appliesTheLimitPerAddressAndDoesNotTrustAnUnconfiguredProxy() {
        var limiter = new AuthRateLimiter(new AuthSettings(null, URI.create("http://127.0.0.1"), false, "", "", "", false));
        for (int attempt = 0; attempt < 20; attempt++) {
            limiter.check(request("192.0.2.1", "192.0.2." + (attempt + 10)));
        }
        var blocked = assertThrows(ResponseStatusException.class, () -> limiter.check(request("192.0.2.1", "192.0.2.100")));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, blocked.getStatusCode());
        assertDoesNotThrow(() -> limiter.check(request("192.0.2.2", "192.0.2.100")));
    }

    private static MockHttpServletRequest request(String address, String forwarded) {
        var request = new MockHttpServletRequest();
        request.setRemoteAddr(address);
        request.addHeader("X-Real-IP", forwarded);
        return request;
    }
}
