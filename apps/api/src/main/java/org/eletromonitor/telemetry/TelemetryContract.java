package org.eletromonitor.telemetry;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import com.networknt.schema.Schema;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SchemaRegistryConfig;
import com.networknt.schema.SpecificationVersion;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadConstraints;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.core.json.JsonFactory;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
class TelemetryContract {
    private static final String SCHEMA_ROOT = "urn:eletromonitor:mqtt:v1:";
    private static final Pattern TOPIC = Pattern.compile(
        "eletromonitor/v1/([0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12})/([A-Z0-9][A-Z0-9_-]{0,47})/(telemetry|status|events|heartbeat)");
    private static final JsonMapper JSON = JsonMapper.builder(JsonFactory.builder()
        .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
        .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(8).maxNumberLength(128).build())
        .build()).enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
    private final Map<String, Schema> schemas = new HashMap<>();

    TelemetryContract() throws IOException {
        Map<String, String> files = new HashMap<>();
        for (String name : new String[] {"envelope", "telemetry", "status", "heartbeat", "events"}) {
            try (var input = new ClassPathResource("mqtt-contracts/v1/" + name + ".schema.json").getInputStream()) {
                files.put(SCHEMA_ROOT + name, new String(input.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        var registry = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12,
            builder -> builder.schemas(files).schemaRegistryConfig(SchemaRegistryConfig.builder()
                .formatAssertionsEnabled(true).failFast(true).build()));
        for (String name : new String[] {"telemetry", "status", "heartbeat", "events"}) {
            Schema schema = registry.getSchema(SchemaLocation.of(SCHEMA_ROOT + name));
            schema.initializeValidators();
            schemas.put(name, schema);
        }
    }

    record Message(UUID organization, String deviceId, UUID messageId, String channel, OffsetDateTime eventAt,
                   OffsetDateTime receivedAt, boolean simulated, JsonNode payload) {
        boolean hasStatus(String value) { return channel.equals("status") && value.equals(payload.path("reason").asString()); }
    }

    Optional<Message> parse(String topic, byte[] payload, OffsetDateTime receivedAt, boolean simulated) {
        var match = TOPIC.matcher(topic);
        if (payload.length > 16384 || !match.matches()) return Optional.empty();
        String deviceId = match.group(2);
        String channel = match.group(3);
        try {
            String utf8 = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(payload)).toString();
            JsonNode data = JSON.readTree(utf8);
            if (data == null || !validNumbers(data) || !schemas.get(channel).validate(data).isEmpty()
                    || !deviceId.equals(data.path("deviceId").asString()) || data.path("simulated").asBoolean() != simulated) {
                return Optional.empty();
            }
            OffsetDateTime eventAt = OffsetDateTime.parse(data.path("timestamp").asString()).withOffsetSameInstant(ZoneOffset.UTC);
            boolean will = channel.equals("status") && data.path("reason").asString().equals("CONNECTION_LOST");
            if (eventAt.isAfter(receivedAt.plusMinutes(2)) || (!will && eventAt.isBefore(receivedAt.minusDays(7)))) {
                return Optional.empty();
            }
            return Optional.of(new Message(UUID.fromString(match.group(1)), deviceId, UUID.fromString(data.path("messageId").asString()),
                channel, eventAt, receivedAt, simulated, data));
        } catch (IOException | JacksonException | DateTimeParseException | IllegalArgumentException invalid) {
            return Optional.empty();
        }
    }

    private static boolean validNumbers(JsonNode node) {
        if (node.isNumber()) return Double.isFinite(node.doubleValue());
        for (JsonNode child : node) {
            if (!validNumbers(child)) return false;
        }
        return true;
    }
}
