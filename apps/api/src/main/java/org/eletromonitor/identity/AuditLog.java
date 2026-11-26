package org.eletromonitor.identity;

import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
public class AuditLog {
    private final JdbcClient jdbc;

    public AuditLog(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void record(UUID actor, UUID organization, String action, UUID target) {
        jdbc.sql("INSERT INTO audit_events (actor_id, organization_id, action, target_id) VALUES (:actor, :org, :action, :target)")
            .param("actor", actor).param("org", organization).param("action", action).param("target", target).update();
    }
}
