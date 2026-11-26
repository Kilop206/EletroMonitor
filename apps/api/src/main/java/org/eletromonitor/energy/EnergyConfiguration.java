package org.eletromonitor.energy;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Currency;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.eletromonitor.identity.AuditLog;
import org.eletromonitor.organizations.OrganizationService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class EnergyConfiguration {
    private static final Set<String> FINANCE = Set.of("SUPER_ADMIN", "ORGANIZATION_ADMIN", "ENERGY_MANAGER");
    private static final Set<String> METERS = Set.of("SUPER_ADMIN", "ORGANIZATION_ADMIN", "ENERGY_MANAGER", "TECHNICIAN");
    private final JdbcClient jdbc;
    private final OrganizationService organizations;
    private final AuditLog audit;

    EnergyConfiguration(JdbcClient jdbc, OrganizationService organizations, AuditLog audit) {
        this.jdbc = jdbc;
        this.organizations = organizations;
        this.audit = audit;
    }

    record TariffVersion(UUID id, OffsetDateTime effectiveAt, BigDecimal ratePerKwh, String currency, OffsetDateTime createdAt) {
        EnergyCalculation.Tariff forCalculation() {
            return new EnergyCalculation.Tariff(id, effectiveAt.toInstant(), ratePerKwh, currency);
        }
    }
    record Meter(UUID deviceId, String mqttId, UUID installationId, String name) {}
    record Reference(UUID installationId, UUID deviceId, String name, boolean attached) {}

    List<TariffVersion> tariffs(UUID actor, UUID organization, int offset, int limit) {
        organizations.requireMembership(actor, organization);
        return jdbc.sql("""
                SELECT id, effective_at, rate_per_kwh, currency, created_at
                FROM energy_tariffs WHERE organization_id = ? ORDER BY effective_at DESC OFFSET ? LIMIT ?
                """).params(organization, offset, limit).query(TariffVersion.class).list();
    }

    @Transactional
    public TariffVersion addTariff(UUID actor, UUID organization, OffsetDateTime effectiveAt, BigDecimal rate, String currency) {
        organizations.lockForChange(actor, organization, FINANCE);
        try {
            if (Currency.getInstance(currency).getDefaultFractionDigits() < 0) throw new IllegalArgumentException();
        } catch (IllegalArgumentException invalid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Moeda ISO 4217 inválida");
        }
        if (effectiveAt.getYear() < 1900 || effectiveAt.getYear() > 2200) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ano de vigência inválido");
        }
        var existing = jdbc.sql("SELECT currency FROM energy_tariffs WHERE organization_id = ? ORDER BY effective_at DESC LIMIT 1")
            .param(organization).query(String.class).optional();
        if (existing.isPresent() && !existing.get().equals(currency)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Use a moeda definida na primeira tarifa");
        }
        UUID id = UUID.randomUUID();
        var saved = jdbc.sql("""
                INSERT INTO energy_tariffs (id, organization_id, effective_at, rate_per_kwh, currency) VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (organization_id, effective_at) DO NOTHING
                RETURNING id, effective_at, rate_per_kwh, currency, created_at
                """).params(id, organization, effectiveAt, rate, currency).query(TariffVersion.class).optional()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Já existe tarifa com essa vigência"));
        audit.record(actor, organization, "ENERGY_TARIFF_CREATED", id);
        return saved;
    }

    List<EnergyCalculation.Tariff> applicableTariffs(UUID organization, OffsetDateTime from, OffsetDateTime to) {
        var rows = jdbc.sql("""
                SELECT id, effective_at, rate_per_kwh, currency, created_at FROM energy_tariffs
                WHERE organization_id = :org AND effective_at < :end
                    AND (effective_at > :start OR effective_at = (
                        SELECT max(effective_at) FROM energy_tariffs WHERE organization_id = :org AND effective_at <= :start
                    ))
                ORDER BY effective_at LIMIT 1001
                """).param("org", organization).param("start", from).param("end", to).query(TariffVersion.class).list();
        if (rows.size() > 1000) throw EnergyService.tooBroad();
        return rows.stream().map(TariffVersion::forCalculation).toList();
    }

    List<Reference> references(UUID actor, UUID organization, int offset, int limit) {
        organizations.requireMembership(actor, organization);
        return jdbc.sql("""
                SELECT r.installation_id, d.id AS device_id, d.name,
                    COALESCE(d.installation_id = r.installation_id AND n.archived_at IS NULL, false) AS attached
                FROM energy_reference_meters r
                    JOIN iot_devices d USING (organization_id, device_id)
                    JOIN installation_nodes n ON n.organization_id = r.organization_id AND n.id = r.installation_id
                WHERE r.organization_id = ? ORDER BY r.installation_id OFFSET ? LIMIT ?
                """).params(organization, offset, limit).query(Reference.class).list();
    }

    @Transactional
    public Reference designate(UUID actor, UUID organization, UUID installation, UUID device) {
        organizations.lockForChange(actor, organization, METERS);
        var meter = jdbc.sql("""
                SELECT d.id AS device_id, d.device_id AS mqtt_id, d.installation_id, d.name
                FROM iot_devices d JOIN installation_nodes n ON n.organization_id = d.organization_id AND n.id = d.installation_id
                WHERE d.organization_id = ? AND d.id = ? AND n.id = ? AND n.archived_at IS NULL
                """).params(organization, device, installation).query(Meter.class).optional()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Medidor vinculado à instalação ativa não encontrado"));
        jdbc.sql("""
                INSERT INTO energy_reference_meters (organization_id, installation_id, device_id) VALUES (?, ?, ?)
                ON CONFLICT (organization_id, installation_id) DO UPDATE SET device_id = EXCLUDED.device_id
                """).params(organization, installation, meter.mqttId()).update();
        audit.record(actor, organization, "ENERGY_REFERENCE_SET", installation);
        return new Reference(installation, device, meter.name(), true);
    }

    @Transactional
    public void removeReference(UUID actor, UUID organization, UUID installation) {
        organizations.lockForChange(actor, organization, METERS);
        if (jdbc.sql("DELETE FROM energy_reference_meters WHERE organization_id = ? AND installation_id = ?")
                .params(organization, installation).update() > 0) {
            audit.record(actor, organization, "ENERGY_REFERENCE_REMOVED", installation);
        }
    }

    List<Meter> selectMeters(UUID organization, UUID installation, UUID device) {
        if (device != null) {
            return List.of(jdbc.sql("""
                    SELECT id AS device_id, device_id AS mqtt_id, installation_id, name
                    FROM iot_devices WHERE organization_id = ? AND id = ?
                    """).params(organization, device).query(Meter.class).optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Dispositivo não encontrado")));
        }
        if (installation != null && !jdbc.sql("SELECT EXISTS (SELECT 1 FROM installation_nodes WHERE organization_id = ? AND id = ?)")
                .params(organization, installation).query(Boolean.class).single()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Instalação não encontrada");
        }
        String root = installation == null ? "parent_id IS NULL" : "id = :installation";
        var query = jdbc.sql("""
                WITH RECURSIVE scope AS (
                    SELECT id, ARRAY[id] AS lineage FROM installation_nodes
                    WHERE organization_id = :org AND archived_at IS NULL AND
                """ + " " + root + "\n" + """
                    UNION ALL
                    SELECT n.id, scope.lineage || n.id FROM installation_nodes n JOIN scope ON scope.id = n.parent_id
                    WHERE n.organization_id = :org AND n.archived_at IS NULL
                ), candidates AS (
                    SELECT d.id AS device_id, d.device_id AS mqtt_id, r.installation_id, d.name, scope.lineage
                    FROM scope JOIN energy_reference_meters r ON r.organization_id = :org AND r.installation_id = scope.id
                    JOIN iot_devices d ON d.organization_id = r.organization_id AND d.device_id = r.device_id
                        AND d.installation_id = r.installation_id
                )
                SELECT device_id, mqtt_id, installation_id, name FROM candidates m
                WHERE NOT EXISTS (SELECT 1 FROM candidates parent WHERE parent.installation_id <> m.installation_id
                    AND parent.installation_id = ANY(m.lineage))
                ORDER BY installation_id LIMIT 51
                """).param("org", organization);
        if (installation != null) query.param("installation", installation);
        var meters = query.query(Meter.class).list();
        if (meters.size() > 50) throw EnergyService.tooBroad();
        return meters;
    }
}
