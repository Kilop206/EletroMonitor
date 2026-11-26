package org.eletromonitor.installations;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.eletromonitor.identity.AuditLog;
import org.eletromonitor.organizations.OrganizationService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class InstallationService {
    private static final Set<String> EDITORS = Set.of("SUPER_ADMIN", "ORGANIZATION_ADMIN", "ENERGY_MANAGER");
    private final OrganizationService organizations;
    private final InstallationRepository nodes;
    private final AuditLog audit;

    InstallationService(OrganizationService organizations, InstallationRepository nodes, AuditLog audit) {
        this.organizations = organizations;
        this.nodes = nodes;
        this.audit = audit;
    }

    record ScheduleStatus(String state, UUID sourceId, String timezone, OffsetDateTime at) {}

    @Transactional(readOnly = true)
    List<InstallationRepository.Node> children(UUID actor, UUID org, UUID parent, boolean includeArchived, int offset, int limit) {
        organizations.requireMembership(actor, org);
        if (parent != null) find(org, parent);
        return nodes.children(org, parent, includeArchived, offset, limit);
    }

    InstallationRepository.Details get(UUID actor, UUID org, UUID id) {
        organizations.requireMembership(actor, org);
        return find(org, id);
    }

    @Transactional
    InstallationRepository.Details create(UUID actor, UUID org, InstallationController.Create input) {
        organizations.lockForChange(actor, org, EDITORS);
        InstallationType type = parseType(input.type());
        checkMetadata(type, input.details());
        var parent = input.parentId() == null ? null : find(org, input.parentId()).node();
        if (parent != null) requireActive(parent);
        if (!type.acceptsParent(parent == null ? null : parent.type())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tipo incompatível com o nível superior");
        }
        UUID id = UUID.randomUUID();
        nodes.insert(org, id, parent, type, input.details());
        record(actor, org, id, "CREATED", null);
        return find(org, id);
    }

    @Transactional
    InstallationRepository.Details update(UUID actor, UUID org, UUID id, InstallationController.Update input) {
        organizations.lockForChange(actor, org, EDITORS);
        var node = find(org, id).node();
        requireActive(node);
        checkVersion(node, input.version());
        checkMetadata(node.type(), input.details());
        String previous = nodes.snapshot(org, id);
        nodes.update(org, id, input.details());
        record(actor, org, id, "UPDATED", previous);
        return find(org, id);
    }

    @Transactional
    InstallationRepository.Details setSchedule(UUID actor, UUID org, UUID id, InstallationController.ScheduleUpdate input) {
        organizations.lockForChange(actor, org, EDITORS);
        var node = find(org, id).node();
        requireActive(node);
        checkVersion(node, input.version());
        OperatingSchedule schedule = input.schedule();
        if (schedule != null) {
            try {
                schedule.validate();
            } catch (IllegalArgumentException error) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, error.getMessage());
            }
        }
        String previous = nodes.snapshot(org, id);
        nodes.setSchedule(org, id, schedule);
        record(actor, org, id, "SCHEDULE_UPDATED", previous);
        return find(org, id);
    }

    @Transactional
    InstallationRepository.Details setArchived(UUID actor, UUID org, UUID id, long version, boolean archive) {
        organizations.lockForChange(actor, org, EDITORS);
        var existing = find(org, id);
        var node = existing.node();
        if (archive == (node.archivedAt() != null)) return existing;
        checkVersion(node, version);
        if (archive && nodes.hasActiveChildren(org, id)) {
            throw conflict("Arquive primeiro os itens associados");
        }
        if (archive && nodes.hasDevices(org, id)) {
            throw conflict("Desvincule primeiro os dispositivos associados");
        }
        if (!archive && node.parentId() != null && find(org, node.parentId()).node().archivedAt() != null) {
            throw conflict("Restaure primeiro o nível superior");
        }
        String previous = nodes.snapshot(org, id);
        nodes.setArchived(org, id, archive);
        record(actor, org, id, archive ? "ARCHIVED" : "RESTORED", previous);
        return find(org, id);
    }

    @Transactional(readOnly = true)
    ScheduleStatus scheduleStatus(UUID actor, UUID org, UUID id, OffsetDateTime at) {
        var organization = organizations.requireMembership(actor, org);
        requireActive(find(org, id).node());
        var local = at.atZoneSameInstant(ZoneId.of(organization.timezone()));
        return nodes.effectiveSchedule(org, id)
            .map(source -> new ScheduleStatus(source.schedule().isOpen(local.toLocalDate(), local.toLocalTime()) ? "OPEN" : "CLOSED",
                source.id(), organization.timezone(), at))
            .orElseGet(() -> new ScheduleStatus("UNCONFIGURED", null, organization.timezone(), at));
    }

    @Transactional(readOnly = true)
    List<InstallationRepository.Revision> history(UUID actor, UUID org, UUID id, int offset, int limit) {
        if (!EDITORS.contains(organizations.requireMembership(actor, org).role())) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        find(org, id);
        return nodes.history(org, id, offset, limit);
    }

    private InstallationRepository.Details find(UUID org, UUID id) {
        return nodes.find(org, id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Instalação não encontrada"));
    }

    private void record(UUID actor, UUID org, UUID id, String action, String previous) {
        nodes.revision(org, id, actor, action, previous);
        audit.record(actor, org, "INSTALLATION_" + action, id);
    }

    private static InstallationType parseType(String value) {
        try {
            return InstallationType.valueOf(value);
        } catch (IllegalArgumentException error) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tipo de instalação inválido");
        }
    }

    private static void checkMetadata(InstallationType type, InstallationController.Metadata data) {
        if ((type == InstallationType.UNIT) != (data.unitKind() != null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Informe a categoria apenas para unidades");
        }
    }

    private static void requireActive(InstallationRepository.Node node) {
        if (node.archivedAt() != null) throw conflict("A instalação está arquivada");
    }

    private static void checkVersion(InstallationRepository.Node node, long version) {
        if (node.version() != version) throw conflict("A instalação mudou. Recarregue antes de editar");
    }

    private static ResponseStatusException conflict(String reason) {
        return new ResponseStatusException(HttpStatus.CONFLICT, reason);
    }
}
