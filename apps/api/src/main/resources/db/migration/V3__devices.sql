CREATE TABLE iot_devices (
    id uuid PRIMARY KEY,
    organization_id uuid NOT NULL REFERENCES organizations(id),
    device_id varchar(48) NOT NULL CHECK (device_id ~ '^[A-Z0-9][A-Z0-9_-]{0,47}$'),
    name varchar(120) NOT NULL CHECK (btrim(name) <> ''),
    installation_id uuid,
    credential_state varchar(28) NOT NULL DEFAULT 'PENDING' CHECK (credential_state IN (
        'PENDING', 'ACTIVE', 'REVOKED', 'RECONCILIATION_REQUIRED'
    )),
    version bigint NOT NULL DEFAULT 1 CHECK (version > 0),
    credential_changed_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (organization_id, device_id),
    FOREIGN KEY (organization_id, installation_id) REFERENCES installation_nodes(organization_id, id)
);
CREATE INDEX iot_devices_installation_idx ON iot_devices(organization_id, installation_id);
CREATE INDEX iot_devices_list_idx ON iot_devices(organization_id, name, id);
