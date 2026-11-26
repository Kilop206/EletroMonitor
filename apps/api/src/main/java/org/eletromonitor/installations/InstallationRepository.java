package org.eletromonitor.installations;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Repository
class InstallationRepository {
    private static final String SUMMARY_COLUMNS = """
        id, parent_id, type, name, unit_kind, capacity_watts, area_m2, occupancy_capacity, version, archived_at
        """;
    private static final DataClassRowMapper<Node> NODE_MAPPER = new DataClassRowMapper<>(Node.class);
    private final JdbcClient jdbc;
    private final JsonMapper json;

    InstallationRepository(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    record Node(UUID id, UUID parentId, InstallationType type, String name, String unitKind, BigDecimal capacityWatts,
                BigDecimal areaM2, Integer occupancyCapacity, long version, OffsetDateTime archivedAt) {}

    record Details(Node node, OperatingSchedule schedule) {}
    record ScheduleSource(UUID id, OperatingSchedule schedule) {}
    record Revision(long id, UUID actorId, String action, OffsetDateTime occurredAt, JsonNode previous, JsonNode current) {}

    List<Node> children(UUID organization, UUID parent, boolean includeArchived, int offset, int limit) {
        return jdbc.sql("SELECT " + SUMMARY_COLUMNS + """
                FROM installation_nodes WHERE organization_id = :org AND parent_id IS NOT DISTINCT FROM :parent
                AND (:includeArchived OR archived_at IS NULL) ORDER BY name, id OFFSET :offset LIMIT :limit
                """).param("org", organization).param("parent", parent).param("includeArchived", includeArchived)
            .param("offset", offset).param("limit", limit).query(Node.class).list();
    }

    Optional<Details> find(UUID organization, UUID id) {
        return jdbc.sql("SELECT " + SUMMARY_COLUMNS.strip() + ", operating_schedule FROM installation_nodes WHERE organization_id = ? AND id = ?")
            .params(organization, id).query((rs, row) -> new Details(NODE_MAPPER.mapRow(rs, row), readSchedule(rs.getString("operating_schedule"))))
            .optional();
    }

    void insert(UUID organization, UUID id, Node parent, InstallationType type, InstallationController.Metadata data) {
        jdbc.sql("""
                INSERT INTO installation_nodes (id, organization_id, parent_id, parent_type, type, name, unit_kind,
                                                capacity_watts, area_m2, occupancy_capacity)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """).params(id, organization, parent == null ? null : parent.id(), parent == null ? null : parent.type().name(),
            type.name(), data.name().strip(), data.unitKind(), data.capacityWatts(), data.areaM2(), data.occupancyCapacity()).update();
    }

    void update(UUID organization, UUID id, InstallationController.Metadata data) {
        jdbc.sql("""
                UPDATE installation_nodes SET name = ?, unit_kind = ?, capacity_watts = ?, area_m2 = ?,
                    occupancy_capacity = ?, version = version + 1 WHERE organization_id = ? AND id = ?
                """).params(data.name().strip(), data.unitKind(), data.capacityWatts(), data.areaM2(), data.occupancyCapacity(),
            organization, id).update();
    }

    void setSchedule(UUID organization, UUID id, OperatingSchedule schedule) {
        jdbc.sql("""
                UPDATE installation_nodes SET operating_schedule = CAST(? AS jsonb), version = version + 1
                WHERE organization_id = ? AND id = ?
                """).params(schedule == null ? null : json.writeValueAsString(schedule), organization, id).update();
    }

    Optional<ScheduleSource> effectiveSchedule(UUID organization, UUID id) {
        return jdbc.sql("""
                WITH RECURSIVE lineage AS (
                    SELECT id, parent_id, operating_schedule, 0 AS depth FROM installation_nodes
                    WHERE organization_id = :org AND id = :id
                    UNION ALL
                    SELECT parent.id, parent.parent_id, parent.operating_schedule, child.depth + 1
                    FROM installation_nodes parent JOIN lineage child ON parent.id = child.parent_id
                    WHERE parent.organization_id = :org
                )
                SELECT id, operating_schedule FROM lineage WHERE operating_schedule IS NOT NULL ORDER BY depth LIMIT 1
                """).param("org", organization).param("id", id)
            .query((rs, row) -> new ScheduleSource(rs.getObject("id", UUID.class), readSchedule(rs.getString("operating_schedule"))))
            .optional();
    }

    boolean hasActiveChildren(UUID organization, UUID id) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM installation_nodes WHERE organization_id = ? AND parent_id = ? AND archived_at IS NULL)")
            .params(organization, id).query(Boolean.class).single();
    }

    boolean hasDevices(UUID organization, UUID id) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM iot_devices WHERE organization_id = ? AND installation_id = ?)")
            .params(organization, id).query(Boolean.class).single();
    }

    void setArchived(UUID organization, UUID id, boolean archive) {
        jdbc.sql("""
                UPDATE installation_nodes SET archived_at = CASE WHEN ? THEN now() END, version = version + 1
                WHERE organization_id = ? AND id = ?
                """).params(archive, organization, id).update();
    }

    String snapshot(UUID organization, UUID id) {
        return jdbc.sql("SELECT to_jsonb(n)::text FROM installation_nodes n WHERE organization_id = ? AND id = ?")
            .params(organization, id).query(String.class).single();
    }

    void revision(UUID organization, UUID id, UUID actor, String action, String previous) {
        jdbc.sql("""
                INSERT INTO installation_revisions (organization_id, node_id, actor_id, action, previous, current)
                SELECT organization_id, id, :actor, :action, CAST(:previous AS jsonb), to_jsonb(n)
                FROM installation_nodes n WHERE organization_id = :org AND id = :id
                """).param("actor", actor).param("action", action).param("previous", previous).param("org", organization)
            .param("id", id).update();
    }

    List<Revision> history(UUID organization, UUID id, int offset, int limit) {
        return jdbc.sql("""
                SELECT id, actor_id, action, occurred_at, previous, current FROM installation_revisions
                WHERE organization_id = ? AND node_id = ? ORDER BY id DESC OFFSET ? LIMIT ?
                """).params(organization, id, offset, limit)
            .query((rs, row) -> new Revision(rs.getLong("id"), rs.getObject("actor_id", UUID.class), rs.getString("action"),
                rs.getObject("occurred_at", OffsetDateTime.class), tree(rs.getString("previous")), tree(rs.getString("current")))).list();
    }

    private OperatingSchedule readSchedule(String data) {
        return data == null ? null : json.readValue(data, OperatingSchedule.class);
    }

    private JsonNode tree(String data) {
        return data == null ? null : json.readTree(data);
    }
}
