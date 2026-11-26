package org.eletromonitor.identity;

import java.net.URI;
import java.util.Base64;
import java.util.Objects;
import java.util.Set;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("eletromonitor.auth")
record AuthSettings(String signingKey, URI publicUrl, boolean secureCookies, String mailFrom,
                    String bootstrapEmail, String bootstrapPassword, boolean trustedProxy) {
    AuthSettings {
        Objects.requireNonNull(publicUrl, "PUBLIC_URL deve identificar a origem da interface");
        String host = publicUrl.getHost();
        boolean loopback = host != null && Set.of("localhost", "127.0.0.1", "[::1]").contains(host);
        if (host == null || publicUrl.getUserInfo() != null || publicUrl.getRawQuery() != null
                || publicUrl.getRawFragment() != null || !Set.of("", "/").contains(publicUrl.getPath())
                || !("https".equals(publicUrl.getScheme()) || (loopback && "http".equals(publicUrl.getScheme())))
                || (!loopback && !secureCookies)) {
            throw new IllegalArgumentException("PUBLIC_URL deve ser uma origem HTTPS ou loopback local");
        }
    }

    SecretKey jwtKey() {
        byte[] key;
        try {
            key = Base64.getDecoder().decode(Objects.requireNonNull(signingKey));
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw new IllegalArgumentException("AUTH_SIGNING_KEY deve conter pelo menos 32 bytes aleatórios em Base64");
        }
        if (key.length < 32) {
            throw new IllegalArgumentException("AUTH_SIGNING_KEY deve conter pelo menos 32 bytes aleatórios em Base64");
        }
        return new SecretKeySpec(key, "HmacSHA256");
    }
}
