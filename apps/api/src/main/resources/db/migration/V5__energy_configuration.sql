CREATE TABLE energy_tariffs (
    id uuid PRIMARY KEY,
    organization_id uuid NOT NULL REFERENCES organizations(id),
    effective_at timestamptz NOT NULL,
    rate_per_kwh numeric(12, 6) NOT NULL CHECK (rate_per_kwh >= 0),
    currency char(3) NOT NULL CHECK (currency ~ '^[A-Z]{3}$'),
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (organization_id, effective_at)
);

CREATE TABLE energy_reference_meters (
    organization_id uuid NOT NULL,
    installation_id uuid NOT NULL,
    device_id varchar(48) NOT NULL,
    PRIMARY KEY (organization_id, installation_id),
    FOREIGN KEY (organization_id, installation_id) REFERENCES installation_nodes(organization_id, id),
    FOREIGN KEY (organization_id, device_id) REFERENCES iot_devices(organization_id, device_id)
);
