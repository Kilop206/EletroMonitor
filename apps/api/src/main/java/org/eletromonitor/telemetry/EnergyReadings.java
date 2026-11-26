package org.eletromonitor.telemetry;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.function.Consumer;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Streams the electrical projection and meter restarts from committed telemetry. */
@Component
public class EnergyReadings {
    private final JdbcTemplate jdbc;
    private final TelemetrySettings settings;

    EnergyReadings(JdbcTemplate jdbc, TelemetrySettings settings) {
        this.jdbc = jdbc;
        this.settings = settings;
    }

    public record Reading(Instant at, UUID installationId, boolean restart, boolean estimated,
                          BigDecimal voltage, BigDecimal current, BigDecimal powerFactor, BigDecimal activePower,
                          BigDecimal apparentPower, BigDecimal reactivePower, BigDecimal counterKwh,
                          BigDecimal nominalVoltage, BigDecimal assumedPowerFactor) {}

    public boolean simulated() { return settings.simulated(); }

    public void read(UUID organization, String device, Instant from, Instant to, int limit, Consumer<Reading> consumer) {
        jdbc.query(connection -> {
            var statement = connection.prepareStatement("""
                    SELECT event_at, installation_id, channel = 'events' AS restart,
                        payload ->> 'measurementMode' = 'ESTIMATED' AS estimated,
                        payload ->> 'voltage' AS voltage, payload ->> 'current' AS current,
                        payload ->> 'powerFactor' AS power_factor, payload ->> 'activePower' AS active_power,
                        payload ->> 'apparentPower' AS apparent_power, payload ->> 'reactivePower' AS reactive_power,
                        payload ->> 'energyTotalKwh' AS counter_kwh,
                        payload #>> '{assumptions,nominalVoltage}' AS nominal_voltage,
                        payload #>> '{assumptions,assumedPowerFactor}' AS assumed_power_factor
                    FROM device_messages WHERE organization_id = ? AND device_id = ? AND simulated = ?
                        AND event_at BETWEEN ? AND ?
                        AND (channel = 'telemetry' OR (channel = 'events' AND payload ->> 'event' = 'BOOT'))
                    ORDER BY event_at, channel, received_at DESC, message_id DESC LIMIT ?
                    """);
            statement.setFetchSize(512);
            statement.setObject(1, organization);
            statement.setString(2, device);
            statement.setBoolean(3, simulated());
            statement.setObject(4, from.atOffset(ZoneOffset.UTC));
            statement.setObject(5, to.atOffset(ZoneOffset.UTC));
            statement.setInt(6, limit);
            return statement;
        }, row -> {
            consumer.accept(new Reading(row.getObject("event_at", OffsetDateTime.class).toInstant(),
                row.getObject("installation_id", UUID.class), row.getBoolean("restart"), row.getBoolean("estimated"),
                row.getBigDecimal("voltage"), row.getBigDecimal("current"), row.getBigDecimal("power_factor"),
                row.getBigDecimal("active_power"), row.getBigDecimal("apparent_power"), row.getBigDecimal("reactive_power"),
                row.getBigDecimal("counter_kwh"), row.getBigDecimal("nominal_voltage"), row.getBigDecimal("assumed_power_factor")));
        });
    }
}
