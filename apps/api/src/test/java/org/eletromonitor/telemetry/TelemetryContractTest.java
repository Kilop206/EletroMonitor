package org.eletromonitor.telemetry;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TelemetryContractTest {
    private static final UUID ORGANIZATION = UUID.fromString("00000000-0000-4000-8000-000000000001");
    private static final String PREFIX = "eletromonitor/v1/" + ORGANIZATION + "/ESP32-001/";
    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-11-26T12:00:00Z");
    private static final String SAMPLE = """
        {"schemaVersion":1,"messageId":"0192f132-72b8-7000-8000-000000000001","deviceId":"ESP32-001",
         "timestamp":"2026-11-26T08:59:00-03:00","activePower":451.25,"measurementMode":"MEASURED","simulated":false}
        """;
    private final TelemetryContract contract = new TelemetryContract();

    TelemetryContractTest() throws IOException {}

    @Test
    void validatesSharedSchemaAndKeepsUtcEventTime() {
        var sample = contract.parse(PREFIX + "telemetry", bytes(SAMPLE), NOW, false).orElseThrow();
        assertEquals(ORGANIZATION, sample.organization());
        assertEquals(NOW.minusMinutes(1), sample.eventAt());
        assertEquals(NOW, sample.receivedAt());
        assertEquals(451.25, sample.payload().path("activePower").doubleValue());
    }

    @Test
    void rejectsIncompleteEstimatedReadingsAndForeignPayloadIdentity() {
        assertFalse(accepts(SAMPLE.replace("MEASURED", "ESTIMATED")));
        assertTrue(accepts(SAMPLE.replace("\"measurementMode\":\"MEASURED\"",
            "\"measurementMode\":\"ESTIMATED\", \"assumptions\":{\"nominalVoltage\":220,\"assumedPowerFactor\":0.9}")));
        assertFalse(accepts(SAMPLE.replace("ESP32-001", "OTHER-001")));
        assertFalse(accepts(SAMPLE.replace("\"activePower\":451.25", "\"powerFactor\":1.5")));
        assertFalse(accepts(SAMPLE.replace("\"activePower\":451.25", "\"unknown\":1")));
    }

    @Test
    void rejectsMalformedPayloadsAndInvalidClock() {
        assertFalse(accepts(SAMPLE.replace("451.25", "1e999")));
        assertFalse(accepts(SAMPLE.replace("451.25", "1,\"activePower\":2")));
        assertFalse(accepts(SAMPLE + "{}"));
        assertFalse(accepts(SAMPLE + " ".repeat(16384)));
        assertFalse(accepts(SAMPLE.replace("2026-11-26T08:59:00-03:00", "2026-11-26T12:03:00Z")));
        assertFalse(accepts(SAMPLE.replace("2026-11-26T08:59:00-03:00", "2026-11-18T12:00:00Z")));
        assertTrue(contract.parse(PREFIX + "telemetry", new byte[] {(byte) 0xff}, NOW, false).isEmpty());
    }

    @Test
    void requiresExplicitOriginAndAllowsAWillFromALongLivedSession() {
        String demo = SAMPLE.replace("false", "true");
        assertFalse(accepts(demo));
        assertTrue(contract.parse(PREFIX + "telemetry", bytes(demo), NOW, true).isPresent());
        assertTrue(contract.parse(PREFIX + "telemetry", bytes(SAMPLE), NOW, true).isEmpty());
        String offline = SAMPLE.replace("2026-11-26T08:59:00-03:00", "2026-11-01T12:00:00Z")
            .replace("\"activePower\":451.25,\"measurementMode\":\"MEASURED\"", "\"state\":\"OFFLINE\",\"reason\":\"CONNECTION_LOST\"");
        assertTrue(contract.parse(PREFIX + "status", bytes(offline), NOW, false).isPresent());
        assertTrue(contract.parse(PREFIX + "status", bytes(offline.replace("CONNECTION_LOST", "SHUTDOWN")), NOW, false).isEmpty());
    }

    private boolean accepts(String value) { return contract.parse(PREFIX + "telemetry", bytes(value), NOW, false).isPresent(); }
    private static byte[] bytes(String value) { return value.getBytes(StandardCharsets.UTF_8); }
}
