package org.eletromonitor.mqtt;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import org.eclipse.paho.mqttv5.client.MqttConnectionOptions;

public final class MqttTls {
    private MqttTls() {}

    public static String password(Path file) throws IOException {
        String password = Files.readString(file).strip();
        if (password.length() < 32) throw new IOException("Credencial MQTT inválida");
        return password;
    }

    public static MqttConnectionOptions options(MqttSettings settings, String username, String password)
            throws IOException, GeneralSecurityException {
        if (!settings.brokerUri().startsWith("ssl://")) throw new GeneralSecurityException("MQTT TLS obrigatório");
        var trust = KeyStore.getInstance(KeyStore.getDefaultType());
        trust.load(null, null);
        try (var stream = Files.newInputStream(settings.caFile())) {
            var certificates = CertificateFactory.getInstance("X.509").generateCertificates(stream);
            if (certificates.isEmpty()) throw new GeneralSecurityException("CA MQTT ausente");
            int index = 0;
            for (var certificate : certificates) trust.setCertificateEntry("ca-" + index++, certificate);
        }
        var manager = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        manager.init(trust);
        var context = SSLContext.getInstance("TLS");
        context.init(null, manager.getTrustManagers(), null);

        var options = new MqttConnectionOptions();
        options.setUserName(username);
        options.setPassword(password.getBytes(StandardCharsets.UTF_8));
        options.setConnectionTimeout(3);
        options.setKeepAliveInterval(20);
        options.setSocketFactory(context.getSocketFactory());
        options.setHttpsHostnameVerificationEnabled(true);
        return options;
    }
}
