package org.eletromonitor.devices;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

import jakarta.annotation.PreDestroy;
import org.eclipse.paho.mqttv5.client.IMqttMessageListener;
import org.eclipse.paho.mqttv5.client.MqttAsyncClient;
import org.eclipse.paho.mqttv5.client.MqttConnectionOptions;
import org.eclipse.paho.mqttv5.client.persist.MemoryPersistence;
import org.eclipse.paho.mqttv5.common.MqttException;
import org.eclipse.paho.mqttv5.common.MqttMessage;
import org.eclipse.paho.mqttv5.common.MqttSubscription;
import org.eclipse.paho.mqttv5.common.packet.MqttProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
@EnableConfigurationProperties(MqttBroker.Settings.class)
class MqttBroker {
    private static final Logger LOG = LoggerFactory.getLogger(MqttBroker.class);
    private static final String CONTROL = "$CONTROL/dynamic-security/v1";
    private static final long WAIT_MS = 2500;
    private final Settings settings;
    private final JsonMapper json;
    private final ReentrantLock lane = new ReentrantLock();
    private MqttAsyncClient client;
    private volatile Request pending;

    @ConfigurationProperties("eletromonitor.mqtt")
    record Settings(boolean enabled, String brokerUri, String publicHost, int publicPort, Path caFile, Path adminPasswordFile) {}
    private record Request(String id, CompletableFuture<JsonNode> reply) {}

    MqttBroker(Settings settings, JsonMapper json) {
        this.settings = settings;
        this.json = json;
    }

    boolean enabled() { return settings.enabled(); }
    String host() { return settings.publicHost(); }
    int port() { return settings.publicPort(); }

    <T> T exclusive(Supplier<T> action) {
        if (!enabled()) throw unavailable("Broker MQTT desabilitado");
        if (!lane.tryLock()) throw unavailable("Broker MQTT ocupado. Tente novamente");
        try {
            return action.get();
        } finally {
            lane.unlock();
        }
    }

    void issue(String username, String prefix, String password) {
        connectIfNeeded();
        revoke(username);
        var access = new ArrayList<Map<String, Object>>();
        for (String channel : List.of("telemetry", "status", "events", "heartbeat")) {
            access.add(acl("publishClientSend", prefix + "/" + channel));
        }
        for (String action : List.of("subscribeLiteral", "unsubscribeLiteral", "publishClientReceive")) {
            access.add(acl(action, prefix + "/config"));
        }
        execute(List.of(Map.of("command", "createRole", "rolename", username, "allowwildcardsubs", false, "acls", access)), Map.of());
        execute(List.of(Map.of("command", "createClient", "username", username, "clientid", username,
            "password", password, "roles", List.of(Map.of("rolename", username, "priority", 0)))), Map.of());
    }

    void revoke(String username) {
        connectIfNeeded();
        execute(List.of(Map.of("command", "deleteClient", "username", username), Map.of("command", "deleteRole", "rolename", username)),
            Map.of("deleteClient", "Client not found", "deleteRole", "Role not found"));
    }

    String connection(String username) {
        connectIfNeeded();
        JsonNode reply = execute(List.of(Map.of("command", "getClient", "username", username)),
            Map.of("getClient", "Client not found")).get(0);
        if (reply.has("error")) return "UNKNOWN";
        JsonNode connections = reply.path("data").path("client").path("connections");
        return connections.isArray() ? (connections.isEmpty() ? "OFFLINE" : "ONLINE") : "UNKNOWN";
    }

    private static Map<String, Object> acl(String action, String topic) {
        return Map.of("acltype", action, "topic", topic, "allow", true, "priority", 0);
    }

    private void connectIfNeeded() {
        if (client != null && client.isConnected()) return;
        close();
        try {
            if (!settings.brokerUri().startsWith("ssl://")) throw new IllegalArgumentException("MQTT TLS obrigatório");
            String password = Files.readString(settings.adminPasswordFile()).strip();
            if (password.length() < 32) throw new IllegalArgumentException("Credencial administrativa MQTT inválida");
            var options = new MqttConnectionOptions();
            options.setUserName("admin");
            options.setPassword(password.getBytes(StandardCharsets.UTF_8));
            options.setCleanStart(true);
            options.setConnectionTimeout(3);
            options.setKeepAliveInterval(20);
            options.setSocketFactory(tls().getSocketFactory());
            options.setHttpsHostnameVerificationEnabled(true);
            client = new MqttAsyncClient(settings.brokerUri(), "eletromonitor-api-" + UUID.randomUUID(), new MemoryPersistence());
            client.connect(options).waitForCompletion(WAIT_MS);
            var subscription = new MqttSubscription[] {new MqttSubscription(CONTROL + "/response", 1)};
            IMqttMessageListener[] listeners = {(topic, message) -> receive(message)};
            var subscribed = client.subscribe(subscription, null, null, listeners, new MqttProperties());
            subscribed.waitForCompletion(WAIT_MS);
            if (subscribed.getReasonCodes().length != 1 || subscribed.getReasonCodes()[0] >= 128) {
                throw unavailable("Broker MQTT recusou a assinatura administrativa");
            }
            var defaults = List.of("publishClientSend", "publishClientReceive", "subscribe", "unsubscribe").stream()
                .map(action -> Map.of("acltype", action, "allow", false)).toList();
            execute(List.of(Map.of("command", "setDefaultACLAccess", "acls", defaults)), Map.of());
        } catch (ResponseStatusException error) {
            close();
            throw error;
        } catch (IOException | GeneralSecurityException | MqttException | RuntimeException error) {
            close();
            LOG.warn("Conexão administrativa MQTT indisponível ({})", error.getClass().getSimpleName());
            throw unavailable("Broker MQTT indisponível");
        }
    }

    private SSLContext tls() throws IOException, GeneralSecurityException {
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
        return context;
    }

    private JsonNode execute(List<Map<String, Object>> batch, Map<String, String> allowedErrors) {
        String id = UUID.randomUUID().toString();
        var commands = batch.stream().map(command -> {
            var properties = new HashMap<>(command);
            properties.put("correlationData", id);
            return properties;
        }).toList();
        var future = new CompletableFuture<JsonNode>();
        pending = new Request(id, future);
        try {
            var message = new MqttMessage(json.writeValueAsBytes(Map.of("commands", commands)));
            message.setQos(1);
            client.publish(CONTROL, message).waitForCompletion(WAIT_MS);
            JsonNode replies = future.get(WAIT_MS, TimeUnit.MILLISECONDS);
            if (replies.size() != batch.size()) throw unavailable("Resposta MQTT incompleta");
            for (int index = 0; index < batch.size(); index++) {
                JsonNode reply = replies.get(index);
                String command = (String) batch.get(index).get("command");
                if (!command.equals(reply.path("command").asString()) || (reply.has("error")
                        && !reply.path("error").asString().equals(allowedErrors.get(command)))) {
                    LOG.warn("O Mosquitto recusou a operação {}", command);
                    throw unavailable("Broker MQTT recusou a operação");
                }
            }
            return replies;
        } catch (MqttException | ExecutionException | TimeoutException error) {
            close();
            throw unavailable("Broker MQTT não confirmou a operação");
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            close();
            throw unavailable("Operação MQTT interrompida");
        } finally {
            pending = null;
        }
    }

    private void receive(MqttMessage message) {
        Request request = pending;
        if (request == null) return;
        try {
            JsonNode replies = json.readTree(message.getPayload()).path("responses");
            if (!replies.isArray() || replies.isEmpty()) return;
            for (JsonNode reply : replies) {
                if (!request.id().equals(reply.path("correlationData").asString())) return;
            }
            request.reply().complete(replies);
        } catch (JacksonException error) {
            LOG.warn("Resposta administrativa MQTT inválida");
        }
    }

    @PreDestroy
    void close() {
        if (client == null) return;
        try {
            if (client.isConnected()) client.disconnectForcibly(0, 500, true);
            client.close(true);
        } catch (MqttException error) {
            LOG.debug("Encerramento MQTT incompleto");
        } finally {
            client = null;
        }
    }

    private static ResponseStatusException unavailable(String reason) {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, reason);
    }
}
