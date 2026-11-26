package org.eletromonitor.energy;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.eletromonitor.organizations.OrganizationService;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class DashboardProjection {
    private final JdbcClient jdbc;
    private final OrganizationService organizations;

    DashboardProjection(JdbcClient jdbc, OrganizationService organizations) {
        this.jdbc = jdbc;
        this.organizations = organizations;
    }

    record Option(UUID id, String type, String name, UUID installationId, String context) {}
    record Options(List<Option> items, boolean hasMore) {}
    record Place(UUID id, String type, String name, UUID spaceId, String spaceName, String spaceContext) {}

    Options scopes(UUID actor, UUID organization, String search) {
        organizations.requireMembership(actor, organization);
        var options = jdbc.sql("""
                SELECT id, type, name, installation_id, context FROM (
                    SELECT n.id, n.type, n.name, CAST(NULL AS uuid) AS installation_id, p.name AS context,
                        CASE WHEN n.type = 'UNIT' THEN 0 ELSE 1 END AS priority
                    FROM installation_nodes n
                    LEFT JOIN installation_nodes p ON p.organization_id = n.organization_id AND p.id = n.parent_id
                    WHERE n.organization_id = :org AND n.archived_at IS NULL
                    UNION ALL
                    SELECT d.id, 'DEVICE', d.name, d.installation_id, n.name, 2
                    FROM iot_devices d
                    LEFT JOIN installation_nodes n ON n.organization_id = d.organization_id AND n.id = d.installation_id
                    WHERE d.organization_id = :org
                ) options
                WHERE strpos(lower(name), lower(:search)) > 0 OR strpos(lower(context), lower(:search)) > 0
                ORDER BY priority, lower(name), id LIMIT 81
                """).param("org", organization).param("search", search.strip()).query(Option.class).list();
        return options.size() > 80 ? new Options(options.subList(0, 80), true) : new Options(options, false);
    }

    List<Place> places(UUID organization, List<EnergyService.MeterResult> meters) {
        var ids = meters.stream().map(EnergyService.MeterResult::installationId).filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) return List.of();
        return jdbc.sql("""
                SELECT n.id, n.type, n.name, space.id AS space_id, space.name AS space_name, floor.name AS space_context
                FROM installation_nodes n
                LEFT JOIN installation_nodes parent ON parent.organization_id = n.organization_id AND parent.id = n.parent_id
                LEFT JOIN installation_nodes space ON space.organization_id = n.organization_id AND space.type = 'SPACE'
                    AND space.id IN (n.id, n.parent_id, parent.parent_id)
                LEFT JOIN installation_nodes floor ON floor.organization_id = n.organization_id AND floor.id = space.parent_id
                WHERE n.organization_id = :org AND n.id IN (:ids)
                """).param("org", organization).param("ids", ids).query(Place.class).list();
    }
}
