package org.eletromonitor.telemetry;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
public class DashboardPresence {
    static final Duration OFFLINE_AFTER = Duration.ofMinutes(5);
    private final JdbcClient jdbc;
    private final TelemetrySettings settings;

    DashboardPresence(JdbcClient jdbc, TelemetrySettings settings) {
        this.jdbc = jdbc;
        this.settings = settings;
    }

    public record Snapshot(int online, int offline, int unknown, OffsetDateTime checkedAt) {}

    public Snapshot read(UUID organization, UUID installation, UUID device) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        String restriction = "";
        if (installation != null) restriction = " AND d.installation_id IN (SELECT id FROM scope)";
        if (device != null) restriction = " AND d.id = :device";
        String hierarchy = installation == null ? "" : """
            WITH RECURSIVE scope AS (
                SELECT id FROM installation_nodes WHERE organization_id = :org AND id = :installation
                UNION ALL
                SELECT child.id FROM installation_nodes child JOIN scope ON child.parent_id = scope.id
                WHERE child.organization_id = :org AND child.archived_at IS NULL
            )
            """;
        var query = jdbc.sql(hierarchy + """
                SELECT count(*) FILTER (WHERE state = 'ONLINE') AS online,
                    count(*) FILTER (WHERE state = 'OFFLINE') AS offline,
                    count(*) FILTER (WHERE state = 'UNKNOWN') AS unknown
                FROM (
                    SELECT CASE
                        WHEN d.credential_state = 'REVOKED' THEN 'OFFLINE'
                        WHEN d.credential_state <> 'ACTIVE' OR p.state_received_at IS NULL THEN 'UNKNOWN'
                        WHEN p.online AND p.last_contact_at > :freshAfter THEN 'ONLINE'
                        ELSE 'OFFLINE'
                    END AS state
                    FROM iot_devices d LEFT JOIN device_presence p
                        ON p.organization_id = d.organization_id AND p.device_id = d.device_id AND p.simulated = :simulated
                    WHERE d.organization_id = :org
                """ + restriction + ") states")
            .param("org", organization).param("simulated", settings.simulated()).param("freshAfter", now.minus(OFFLINE_AFTER));
        if (installation != null) query.param("installation", installation);
        if (device != null) query.param("device", device);
        return query.query((rs, row) -> new Snapshot(rs.getInt("online"), rs.getInt("offline"), rs.getInt("unknown"), now)).single();
    }
}
