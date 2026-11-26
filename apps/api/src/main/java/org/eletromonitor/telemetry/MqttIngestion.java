package org.eletromonitor.telemetry;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;

import jakarta.annotation.PreDestroy;
import org.eclipse.paho.mqttv5.client.IMqttToken;
import org.eclipse.paho.mqttv5.client.MqttAsyncClient;
import org.eclipse.paho.mqttv5.client.MqttCallback;
import org.eclipse.paho.mqttv5.client.MqttDisconnectResponse;
import org.eclipse.paho.mqttv5.client.persist.MemoryPersistence;
import org.eclipse.paho.mqttv5.common.MqttException;
import org.eclipse.paho.mqttv5.common.MqttMessage;
import org.eclipse.paho.mqttv5.common.MqttSubscription;
import org.eclipse.paho.mqttv5.common.packet.MqttProperties;
import org.eletromonitor.devices.MqttBroker;
import org.eletromonitor.mqtt.MqttSettings;
import org.eletromonitor.mqtt.MqttTls;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "eletromonitor.mqtt", name = "enabled", havingValue = "true")
class MqttIngestion {
    private static final Logger LOG = LoggerFactory.getLogger(MqttIngestion.class);
    private static final String IDENTITY = "eletromonitor-ingestion-v1";
    private static final List<String> FILTERS = List.of("telemetry", "status", "events", "heartbeat").stream()
        .map(channel -> "eletromonitor/v1/+/+/" + channel).toList();
    private final MqttSettings mqtt;
    private final MqttBroker broker;
    private final TelemetrySettings settings;
    private final TelemetryContract contract;
    private final TelemetryStore store;
    private Link link;

    MqttIngestion(MqttSettings mqtt, MqttBroker broker, TelemetrySettings settings, TelemetryContract contract, TelemetryStore store) {
        this.mqtt = mqtt;
        this.broker = broker;
        this.settings = settings;
        this.contract = contract;
        this.store = store;
    }

    @Scheduled(fixedDelay = 3000)
    synchronized void connect() {
        if (link != null && !link.retry && link.client.isConnected()) return;
        close();
        try {
            String password = MqttTls.password(mqtt.ingestionPasswordFile());
            broker.provisionReader(IDENTITY, password, FILTERS);
            var options = MqttTls.options(mqtt, IDENTITY, password);
            options.setCleanStart(false);
            // A durable QoS 1 session allows the broker to redeliver a message whose transaction failed.
            options.setSessionExpiryInterval(86400L);
            options.setReceiveMaximum(1);
            var client = new MqttAsyncClient(mqtt.brokerUri(), IDENTITY, new MemoryPersistence());
            link = new Link(client);
            client.setCallback(link);
            client.setManualAcks(true);
            client.connect(options).waitForCompletion(4000);
            var subscriptions = FILTERS.stream().map(filter -> {
                var subscription = new MqttSubscription(filter, 1);
                subscription.setRetainHandling(2);
                return subscription;
            }).toArray(MqttSubscription[]::new);
            var subscribed = client.subscribe(subscriptions);
            subscribed.waitForCompletion(4000);
            if (subscribed.getReasonCodes().length != FILTERS.size() || Arrays.stream(subscribed.getReasonCodes()).anyMatch(code -> code != 1)) {
                throw new IllegalStateException("O broker não autorizou todos os tópicos de ingestão com QoS 1");
            }
            LOG.info("Sessão de ingestão MQTT ativa no modo {}", settings.mode());
        } catch (IOException | GeneralSecurityException | MqttException | RuntimeException error) {
            LOG.warn("Sessão de ingestão MQTT indisponível ({})", error.getClass().getSimpleName());
            close();
        }
    }

    @PreDestroy
    synchronized void close() {
        if (link == null) return;
        var closing = link;
        link = null;
        try {
            if (closing.client.isConnected()) closing.client.disconnectForcibly(0, 500, false);
            closing.client.close(true);
        } catch (MqttException error) {
            LOG.debug("Encerramento da sessão de ingestão incompleto");
        }
    }

    private final class Link implements MqttCallback {
        private final MqttAsyncClient client;
        private volatile boolean retry;

        private Link(MqttAsyncClient client) { this.client = client; }

        @Override
        public void messageArrived(String topic, MqttMessage message) {
            if (retry || message.getQos() != 1) return;
            try {
                contract.parse(topic, message.getPayload(), OffsetDateTime.now(ZoneOffset.UTC), settings.simulated()).ifPresent(store::store);
                client.messageArrivedComplete(message.getId(), message.getQos());
            } catch (RuntimeException | MqttException error) {
                retry = true;
                LOG.warn("Entrega MQTT será reprocessada sem confirmação ({})", error.getClass().getSimpleName());
            }
        }

        @Override public void disconnected(MqttDisconnectResponse response) { retry = true; }
        @Override public void mqttErrorOccurred(MqttException error) { retry = true; }
        @Override public void deliveryComplete(IMqttToken token) {}
        @Override public void connectComplete(boolean reconnect, String serverUri) {}
        @Override public void authPacketArrived(int reasonCode, MqttProperties properties) {}
    }
}
