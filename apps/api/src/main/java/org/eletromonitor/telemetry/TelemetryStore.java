package org.eletromonitor.telemetry;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.eletromonitor.organizations.OrganizationService;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Service
@EnableConfigurationProperties(TelemetrySettings.class)
class TelemetryStore {
    private static final Set<String> CHANNELS = Set.of("telemetry", "status", "events", "heartbeat");
    private final JdbcClient jdbc;
    private final OrganizationService organizations;
    private final TelemetrySettings settings;
    private final JsonMapper json;

    TelemetryStore(JdbcClient jdbc, OrganizationService organizations, TelemetrySettings settings, JsonMapper json) {
        this.jdbc = jdbc;
        this.organizations = organizations;
        this.settings = settings;
        this.json = json;
    }

    record DeviceRef(String deviceId, UUID installationId, String credentialState) {}
    record Sample(UUID messageId, OffsetDateTime eventAt, OffsetDateTime receivedAt, UUID installationId,
                  boolean simulated, JsonNode payload) {}
    record Page(List<Sample> items, String nextCursor) {}
    record PresenceRow(boolean online, OffsetDateTime stateReceivedAt, OffsetDateTime lastContactAt,
                       OffsetDateTime lastContactEventAt) {}
    record Presence(String state, boolean simulated, OffsetDateTime stateReceivedAt, OffsetDateTime lastContactAt,
                    OffsetDateTime lastContactEventAt) {}
    record Cursor(OffsetDateTime eventAt, UUID messageId) {
        String encoded() {
            return Base64.getUrlEncoder().withoutPadding()
                .encodeToString((eventAt + "|" + messageId).getBytes(StandardCharsets.US_ASCII));
        }
    }

    @Transactional
    public void store(TelemetryContract.Message message) {
        jdbc.sql("SET LOCAL lock_timeout = '1500ms'").update();
        var device = jdbc.sql("""
                SELECT device_id, installation_id, credential_state FROM iot_devices
                WHERE organization_id = ? AND device_id = ? AND credential_state = 'ACTIVE'
                FOR SHARE
                """).params(message.organization(), message.deviceId()).query(DeviceRef.class).optional();
        if (device.isEmpty()) return;

        int inserted = jdbc.sql("""
                INSERT INTO mqtt_receipts (organization_id, device_id, message_id, received_at)
                VALUES (?, ?, ?, ?) ON CONFLICT DO NOTHING
                """).params(message.organization(), message.deviceId(), message.messageId(), message.receivedAt()).update();
        if (inserted == 0) return;

        jdbc.sql("""
                INSERT INTO device_messages
                    (organization_id, device_id, message_id, channel, event_at, received_at, installation_id, simulated, payload)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb))
                """).params(message.organization(), message.deviceId(), message.messageId(), message.channel(),
                    message.eventAt(), message.receivedAt(), device.get().installationId(), message.simulated(),
                    json.writeValueAsString(message.payload())).update();
        observePresence(message);
    }

    private void observePresence(TelemetryContract.Message message) {
        boolean will = message.hasStatus("CONNECTION_LOST");
        if (!will && (message.eventAt().isBefore(message.receivedAt().minusMinutes(2))
                || message.eventAt().isAfter(message.receivedAt().plusSeconds(15)))) return;
        if (will || message.hasStatus("SHUTDOWN")) {
            jdbc.sql("""
                    INSERT INTO device_presence (organization_id, device_id, simulated, online, state_received_at)
                    VALUES (:org, :device, :simulated, false, :received)
                    ON CONFLICT (organization_id, device_id, simulated) DO UPDATE
                    SET online = false, state_received_at = EXCLUDED.state_received_at
                    WHERE device_presence.state_received_at <= EXCLUDED.state_received_at
                        AND (:will OR device_presence.last_contact_event_at IS NULL OR device_presence.last_contact_event_at <= :event)
                    """).param("org", message.organization()).param("device", message.deviceId())
                .param("simulated", message.simulated()).param("received", message.receivedAt())
                .param("will", will).param("event", message.eventAt()).update();
            return;
        }
        jdbc.sql("""
                INSERT INTO device_presence (organization_id, device_id, simulated, online, state_received_at,
                    last_contact_at, last_contact_event_at)
                VALUES (:org, :device, :simulated, true, :received, :received, :event)
                ON CONFLICT (organization_id, device_id, simulated) DO UPDATE
                SET online = true,
                    state_received_at = CASE WHEN device_presence.online THEN device_presence.state_received_at
                        ELSE EXCLUDED.state_received_at END,
                    last_contact_at = EXCLUDED.last_contact_at, last_contact_event_at = EXCLUDED.last_contact_event_at
                WHERE (device_presence.last_contact_event_at IS NULL OR device_presence.last_contact_event_at < :event)
                    AND (device_presence.online OR :connected OR device_presence.state_received_at <= :event)
                    AND device_presence.state_received_at <= :received
                """).param("org", message.organization()).param("device", message.deviceId())
            .param("simulated", message.simulated()).param("received", message.receivedAt())
            .param("event", message.eventAt()).param("connected", message.hasStatus("CONNECTED")).update();
    }

    Page history(UUID actor, UUID organization, UUID id, String channel, OffsetDateTime from, OffsetDateTime to,
                 String before, int limit) {
        DeviceRef device = requireDevice(actor, organization, id);
        if (!CHANNELS.contains(channel) || !from.isBefore(to) || Duration.between(from, to).compareTo(Duration.ofDays(31)) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Canal inválido ou intervalo superior a 31 dias");
        }
        Cursor cursor = parseCursor(before, from, to);
        String pageFilter = cursor == null ? "" : " AND (event_at, message_id) < (:cursorAt, :cursorId)";
        var query = jdbc.sql("""
                SELECT message_id, event_at, received_at, installation_id, simulated, payload
                FROM device_messages WHERE organization_id = :org AND device_id = :device AND simulated = :simulated
                    AND channel = :channel AND event_at >= :from AND event_at < :to
                """ + pageFilter + " ORDER BY event_at DESC, message_id DESC LIMIT :limit")
            .param("org", organization).param("device", device.deviceId()).param("simulated", settings.simulated())
            .param("channel", channel).param("from", from).param("to", to).param("limit", limit + 1);
        if (cursor != null) query.param("cursorAt", cursor.eventAt()).param("cursorId", cursor.messageId());
        var rows = query.query((rs, row) -> new Sample(rs.getObject("message_id", UUID.class),
            rs.getObject("event_at", OffsetDateTime.class), rs.getObject("received_at", OffsetDateTime.class),
            rs.getObject("installation_id", UUID.class), rs.getBoolean("simulated"), json.readTree(rs.getString("payload")))).list();
        if (rows.size() <= limit) return new Page(rows, null);
        Sample last = rows.get(limit - 1);
        return new Page(rows.subList(0, limit), new Cursor(last.eventAt(), last.messageId()).encoded());
    }

    Presence presence(UUID actor, UUID organization, UUID id) {
        DeviceRef device = requireDevice(actor, organization, id);
        boolean simulated = settings.simulated();
        var row = jdbc.sql("""
                SELECT online, state_received_at, last_contact_at, last_contact_event_at FROM device_presence
                WHERE organization_id = ? AND device_id = ? AND simulated = ?
                """).params(organization, device.deviceId(), simulated).query(PresenceRow.class).optional();
        if (row.isEmpty()) return new Presence(device.credentialState().equals("REVOKED") ? "OFFLINE" : "UNKNOWN", simulated, null, null, null);
        PresenceRow observed = row.get();
        String state = switch (device.credentialState()) {
            case "ACTIVE" -> observed.online() && observed.lastContactAt() != null
                    && observed.lastContactAt().isAfter(OffsetDateTime.now(ZoneOffset.UTC).minus(DashboardPresence.OFFLINE_AFTER)) ? "ONLINE" : "OFFLINE";
            case "REVOKED" -> "OFFLINE";
            default -> "UNKNOWN";
        };
        return new Presence(state, simulated, observed.stateReceivedAt(), observed.lastContactAt(), observed.lastContactEventAt());
    }

    @Scheduled(fixedDelay = 60000, initialDelay = 60000)
    public void expire() {
        OffsetDateTime cutoff = OffsetDateTime.now(ZoneOffset.UTC).minusDays(settings.retentionDays());
        jdbc.sql("""
                DELETE FROM device_messages WHERE ctid IN (
                    SELECT ctid FROM device_messages WHERE received_at < ? ORDER BY received_at LIMIT 10000
                )
                """).param(cutoff).update();
        jdbc.sql("""
                DELETE FROM mqtt_receipts WHERE ctid IN (
                    SELECT r.ctid FROM mqtt_receipts r WHERE r.received_at < ?
                        AND NOT EXISTS (SELECT 1 FROM device_messages m WHERE (m.organization_id, m.device_id, m.message_id)
                            = (r.organization_id, r.device_id, r.message_id))
                    ORDER BY r.received_at LIMIT 10000
                )
                """).param(cutoff.minusDays(7)).update();
    }

    private DeviceRef requireDevice(UUID actor, UUID organization, UUID id) {
        organizations.requireMembership(actor, organization);
        return jdbc.sql("""
                SELECT device_id, installation_id, credential_state FROM iot_devices WHERE organization_id = ? AND id = ?
                """).params(organization, id).query(DeviceRef.class).optional()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Dispositivo não encontrado"));
    }

    private static Cursor parseCursor(String encoded, OffsetDateTime from, OffsetDateTime to) {
        if (encoded == null) return null;
        try {
            String[] parts = new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.US_ASCII).split("\\|", -1);
            if (parts.length == 2) {
                Cursor cursor = new Cursor(OffsetDateTime.parse(parts[0]), UUID.fromString(parts[1]));
                if (cursor.encoded().equals(encoded) && !cursor.eventAt().isBefore(from) && cursor.eventAt().isBefore(to)) return cursor;
            }
        } catch (IllegalArgumentException | DateTimeParseException invalid) {
            // Invalid cursors receive the same response as cursors outside the requested window.
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cursor inválido");
    }
}
