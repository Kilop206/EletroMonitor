package org.eletromonitor.devices;

import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.eletromonitor.identity.AuditLog;
import org.eletromonitor.organizations.OrganizationService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
class DeviceService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Set<String> MANAGERS = Set.of("SUPER_ADMIN", "ORGANIZATION_ADMIN", "ENERGY_MANAGER", "TECHNICIAN");
    private static final String DEVICES = """
        SELECT d.id, d.device_id, d.name, d.installation_id, n.name AS installation_name,
            d.credential_state, d.version, d.credential_changed_at
        FROM iot_devices d LEFT JOIN installation_nodes n ON n.organization_id = d.organization_id AND n.id = d.installation_id
        WHERE d.organization_id = :org
        """;
    private final JdbcClient jdbc;
    private final OrganizationService organizations;
    private final AuditLog audit;
    private final MqttBroker broker;
    private final TransactionTemplate transaction;

    DeviceService(JdbcClient jdbc, OrganizationService organizations, AuditLog audit, MqttBroker broker,
                  PlatformTransactionManager transactions) {
        this.jdbc = jdbc;
        this.organizations = organizations;
        this.audit = audit;
        this.broker = broker;
        this.transaction = new TransactionTemplate(transactions);
    }

    record Device(UUID id, String deviceId, String name, UUID installationId, String installationName,
                  String credentialState, long version, OffsetDateTime credentialChangedAt) {}
    record Settings(boolean brokerEnabled, boolean canManage) {}
    record Target(UUID id, String name, String type, String parentName) {}
    record Credentials(Device device, String host, int port, String username, String clientId, String password, String topicPrefix) {}
    record Connection(String state, OffsetDateTime checkedAt) {}

    Settings settings(UUID actor, UUID org) {
        return new Settings(broker.enabled(), MANAGERS.contains(organizations.requireMembership(actor, org).role()));
    }

    List<Device> list(UUID actor, UUID org, int offset, int limit) {
        organizations.requireMembership(actor, org);
        return jdbc.sql(DEVICES + " ORDER BY d.name, d.id OFFSET :offset LIMIT :limit")
            .param("org", org).param("offset", offset).param("limit", limit).query(Device.class).list();
    }

    List<Target> installations(UUID actor, UUID org, String search) {
        if (!settings(actor, org).canManage()) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        return jdbc.sql("""
                SELECT n.id, n.name, n.type, parent.name AS parent_name
                FROM installation_nodes n LEFT JOIN installation_nodes parent
                    ON parent.organization_id = n.organization_id AND parent.id = n.parent_id
                WHERE n.organization_id = ? AND n.archived_at IS NULL AND strpos(lower(n.name), lower(?)) > 0
                ORDER BY n.name, n.id LIMIT 50
                """).params(org, search.strip()).query(Target.class).list();
    }

    @Transactional
    Device create(UUID actor, UUID org, String deviceId, String name, UUID installation) {
        organizations.lockForChange(actor, org, MANAGERS);
        checkInstallation(org, installation);
        UUID id = UUID.randomUUID();
        if (jdbc.sql("""
                INSERT INTO iot_devices (id, organization_id, device_id, name, installation_id) VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (organization_id, device_id) DO NOTHING
                """).params(id, org, deviceId, name.strip(), installation).update() != 1) {
            throw conflict("Esse identificador MQTT já está cadastrado na organização");
        }
        audit.record(actor, org, "DEVICE_CREATED", id);
        return find(org, id);
    }

    @Transactional
    Device update(UUID actor, UUID org, UUID id, long version, String name, UUID installation) {
        organizations.lockForChange(actor, org, MANAGERS);
        checkVersion(find(org, id), version);
        checkInstallation(org, installation);
        jdbc.sql("UPDATE iot_devices SET name = ?, installation_id = ?, version = version + 1 WHERE organization_id = ? AND id = ?")
            .params(name.strip(), installation, org, id).update();
        audit.record(actor, org, "DEVICE_UPDATED", id);
        return find(org, id);
    }

    Device get(UUID actor, UUID org, UUID id) {
        organizations.requireMembership(actor, org);
        return find(org, id);
    }

    Connection connection(UUID actor, UUID org, UUID id) {
        Device device = get(actor, org, id);
        String state = switch (device.credentialState()) {
            case "ACTIVE" -> broker.enabled() ? broker.exclusive(() -> broker.connection(username(org, device.deviceId()))) : "UNKNOWN";
            case "RECONCILIATION_REQUIRED" -> "UNKNOWN";
            default -> "OFFLINE";
        };
        return new Connection(state, OffsetDateTime.now());
    }

    Credentials issue(UUID actor, UUID org, UUID id, long version) {
        requireManager(actor, org);
        return broker.exclusive(() -> {
            Device started = startCredentialChange(actor, org, id, version);
            return transaction.execute(status -> {
                organizations.lockForChange(actor, org, MANAGERS);
                checkVersion(find(org, id), started.version());
                String username = username(org, started.deviceId());
                String prefix = "eletromonitor/v1/" + org + "/" + started.deviceId();
                byte[] bytes = new byte[32];
                RANDOM.nextBytes(bytes);
                String password = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
                broker.issue(username, prefix, password);
                Device active = finishCredentialChange(actor, org, id, "ACTIVE", "DEVICE_CREDENTIAL_ISSUED");
                return new Credentials(active, broker.host(), broker.port(), username, username, password, prefix);
            });
        });
    }

    Device revoke(UUID actor, UUID org, UUID id, long version) {
        requireManager(actor, org);
        return broker.exclusive(() -> {
            Device started = startCredentialChange(actor, org, id, version);
            return transaction.execute(status -> {
                organizations.lockForChange(actor, org, MANAGERS);
                checkVersion(find(org, id), started.version());
                broker.revoke(username(org, started.deviceId()));
                return finishCredentialChange(actor, org, id, "REVOKED", "DEVICE_CREDENTIAL_REVOKED");
            });
        });
    }

    private Device startCredentialChange(UUID actor, UUID org, UUID id, long version) {
        // Commit the uncertain state before touching the broker. A timeout leaves an explicit recovery state.
        return Objects.requireNonNull(transaction.execute(status -> {
            organizations.lockForChange(actor, org, MANAGERS);
            checkVersion(find(org, id), version);
            jdbc.sql("""
                    UPDATE iot_devices SET credential_state = 'RECONCILIATION_REQUIRED', version = version + 1
                    WHERE organization_id = ? AND id = ?
                    """).params(org, id).update();
            audit.record(actor, org, "DEVICE_CREDENTIAL_CHANGE_STARTED", id);
            return find(org, id);
        }));
    }

    private Device finishCredentialChange(UUID actor, UUID org, UUID id, String state, String action) {
        jdbc.sql("""
                UPDATE iot_devices SET credential_state = ?, version = version + 1, credential_changed_at = now()
                WHERE organization_id = ? AND id = ?
                """).params(state, org, id).update();
        audit.record(actor, org, action, id);
        return find(org, id);
    }

    private Device find(UUID org, UUID id) {
        return jdbc.sql(DEVICES + " AND d.id = :id").param("org", org).param("id", id).query(Device.class).optional()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Dispositivo não encontrado"));
    }

    private void checkInstallation(UUID org, UUID installation) {
        if (installation == null) return;
        if (!jdbc.sql("SELECT EXISTS(SELECT 1 FROM installation_nodes WHERE organization_id = ? AND id = ? AND archived_at IS NULL)")
                .params(org, installation).query(Boolean.class).single()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Instalação ativa não encontrada");
        }
    }

    private static String username(UUID org, String device) { return org + "--" + device; }

    private void requireManager(UUID actor, UUID org) {
        if (!MANAGERS.contains(organizations.requireMembership(actor, org).role())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
    }

    private static void checkVersion(Device current, long expected) {
        if (current.version() != expected) throw conflict("O dispositivo mudou. Recarregue antes de continuar");
    }

    private static ResponseStatusException conflict(String reason) { return new ResponseStatusException(HttpStatus.CONFLICT, reason); }
}
