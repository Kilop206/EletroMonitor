package org.eletromonitor.organizations;

import java.time.DateTimeException;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.eletromonitor.identity.AuditLog;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class OrganizationService {
    private static final Set<String> ADMIN_ROLES = Set.of("ORGANIZATION_ADMIN", "SUPER_ADMIN");
    private static final String ACCESSIBLE_ORGANIZATIONS = """
        SELECT o.id, o.name, o.timezone,
               CASE WHEN u.super_admin THEN 'SUPER_ADMIN' ELSE m.role END AS role
        FROM organizations o
        JOIN app_users u ON u.id = :actor
        LEFT JOIN organization_members m ON m.organization_id = o.id AND m.user_id = u.id
        WHERE (u.super_admin OR m.user_id IS NOT NULL)
        """;

    private final JdbcClient jdbc;
    private final AuditLog audit;

    OrganizationService(JdbcClient jdbc, AuditLog audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    public record View(UUID id, String name, String timezone, String role) {}
    record Member(UUID userId, String displayName, OrganizationRole role) {}
    record Event(long id, UUID actorId, String action, UUID targetId, OffsetDateTime occurredAt) {}

    List<View> list(UUID actor, int offset, int limit) {
        return jdbc.sql(ACCESSIBLE_ORGANIZATIONS + " ORDER BY o.name, o.id OFFSET :offset LIMIT :limit")
            .param("actor", actor).param("offset", offset).param("limit", limit).query(View.class).list();
    }

    public View requireMembership(UUID actor, UUID organization) {
        return jdbc.sql(ACCESSIBLE_ORGANIZATIONS + " AND o.id = :id")
            .param("actor", actor).param("id", organization).query(View.class).optional().orElseThrow(OrganizationService::missing);
    }

    @Transactional
    View create(UUID actor, String name, String timezone) {
        UUID id = UUID.randomUUID();
        String zone = validateTimezone(timezone);
        jdbc.sql("INSERT INTO organizations (id, name, timezone) VALUES (?, ?, ?)").params(id, name.strip(), zone).update();
        jdbc.sql("INSERT INTO organization_members (organization_id, user_id, role) VALUES (?, ?, 'ORGANIZATION_ADMIN')")
            .params(id, actor).update();
        audit.record(actor, id, "ORGANIZATION_CREATED", id);
        return requireMembership(actor, id);
    }

    @Transactional
    View update(UUID actor, UUID organization, String name, String timezone) {
        lockForAdministration(actor, organization);
        jdbc.sql("UPDATE organizations SET name = ?, timezone = ? WHERE id = ?")
            .params(name.strip(), validateTimezone(timezone), organization).update();
        audit.record(actor, organization, "ORGANIZATION_UPDATED", organization);
        return requireMembership(actor, organization);
    }

    @Transactional(readOnly = true)
    List<Member> members(UUID actor, UUID organization, int offset, int limit) {
        requireAdmin(requireMembership(actor, organization));
        return jdbc.sql("""
                SELECT m.user_id, u.display_name, m.role FROM organization_members m
                JOIN app_users u ON u.id = m.user_id WHERE m.organization_id = ?
                ORDER BY u.display_name, m.user_id OFFSET ? LIMIT ?
                """).params(organization, offset, limit).query(Member.class).list();
    }

    @Transactional
    void setRole(UUID actor, UUID organization, UUID member, OrganizationRole role) {
        lockForAdministration(actor, organization);
        if (!jdbc.sql("SELECT EXISTS (SELECT 1 FROM app_users WHERE id = ?)").param(member).query(Boolean.class).single()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Conta não encontrada");
        }
        if (role != OrganizationRole.ORGANIZATION_ADMIN) requireAdditionalAdmin(organization, member);
        int changed = jdbc.sql("""
                INSERT INTO organization_members (organization_id, user_id, role) VALUES (?, ?, ?)
                ON CONFLICT (organization_id, user_id) DO UPDATE SET role = excluded.role
                WHERE organization_members.role <> excluded.role
                """).params(organization, member, role.name()).update();
        if (changed == 1) audit.record(actor, organization, "MEMBER_ROLE_" + role.name(), member);
    }

    @Transactional
    void remove(UUID actor, UUID organization, UUID member) {
        lockForAdministration(actor, organization);
        requireAdditionalAdmin(organization, member);
        if (jdbc.sql("DELETE FROM organization_members WHERE organization_id = ? AND user_id = ?")
                .params(organization, member).update() == 1) {
            audit.record(actor, organization, "MEMBER_REMOVED", member);
        }
    }

    @Transactional(readOnly = true)
    List<Event> activity(UUID actor, UUID organization, int offset, int limit) {
        requireAdmin(requireMembership(actor, organization));
        return jdbc.sql("""
                SELECT id, actor_id, action, target_id, occurred_at FROM audit_events WHERE organization_id = ?
                ORDER BY id DESC OFFSET ? LIMIT ?
                """).params(organization, offset, limit).query(Event.class).list();
    }

    private void lockForAdministration(UUID actor, UUID organization) {
        lockForChange(actor, organization, ADMIN_ROLES);
    }

    /** Must be called inside the transaction that changes organization-owned data. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockForChange(UUID actor, UUID organization, Set<String> allowedRoles) {
        requireRole(requireMembership(actor, organization), allowedRoles);
        jdbc.sql("SELECT id FROM organizations WHERE id = ? FOR UPDATE").param(organization).query(UUID.class).single();
        requireRole(requireMembership(actor, organization), allowedRoles);
    }

    private void requireAdditionalAdmin(UUID organization, UUID member) {
        boolean lastAdmin = jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM organization_members WHERE organization_id = :org AND user_id = :user
                               AND role = 'ORGANIZATION_ADMIN')
                   AND NOT EXISTS (SELECT 1 FROM organization_members WHERE organization_id = :org AND user_id <> :user
                                   AND role = 'ORGANIZATION_ADMIN')
                """).param("org", organization).param("user", member).query(Boolean.class).single();
        if (lastAdmin) throw new ResponseStatusException(HttpStatus.CONFLICT, "A organização precisa de um administrador");
    }

    private static void requireAdmin(View view) {
        requireRole(view, ADMIN_ROLES);
    }

    private static void requireRole(View view, Set<String> allowedRoles) {
        if (!allowedRoles.contains(view.role())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
    }

    private static String validateTimezone(String timezone) {
        try {
            return ZoneId.of(timezone).getId();
        } catch (DateTimeException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Fuso horário inválido");
        }
    }

    private static ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Organização não encontrada");
    }
}
