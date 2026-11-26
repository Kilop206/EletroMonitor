CREATE TABLE mqtt_receipts (
    organization_id uuid NOT NULL,
    device_id varchar(48) NOT NULL,
    message_id uuid NOT NULL,
    received_at timestamptz NOT NULL,
    PRIMARY KEY (organization_id, device_id, message_id),
    FOREIGN KEY (organization_id, device_id) REFERENCES iot_devices(organization_id, device_id)
);
CREATE INDEX mqtt_receipts_retention_idx ON mqtt_receipts(received_at);

CREATE TABLE device_messages (
    organization_id uuid NOT NULL,
    device_id varchar(48) NOT NULL,
    message_id uuid NOT NULL,
    channel varchar(9) NOT NULL CHECK (channel IN ('telemetry', 'status', 'events', 'heartbeat')),
    event_at timestamptz NOT NULL,
    received_at timestamptz NOT NULL,
    installation_id uuid,
    simulated boolean NOT NULL,
    payload jsonb NOT NULL CHECK (jsonb_typeof(payload) = 'object'),
    PRIMARY KEY (organization_id, device_id, message_id),
    FOREIGN KEY (organization_id, device_id, message_id)
        REFERENCES mqtt_receipts(organization_id, device_id, message_id),
    FOREIGN KEY (organization_id, installation_id) REFERENCES installation_nodes(organization_id, id)
);
CREATE INDEX device_messages_history_idx
    ON device_messages(organization_id, device_id, simulated, channel, event_at DESC, message_id DESC);
CREATE INDEX device_messages_retention_idx ON device_messages(received_at);

CREATE TABLE device_presence (
    organization_id uuid NOT NULL,
    device_id varchar(48) NOT NULL,
    simulated boolean NOT NULL,
    online boolean NOT NULL,
    state_received_at timestamptz NOT NULL,
    last_contact_at timestamptz,
    last_contact_event_at timestamptz,
    PRIMARY KEY (organization_id, device_id, simulated),
    FOREIGN KEY (organization_id, device_id) REFERENCES iot_devices(organization_id, device_id)
);
