CREATE TABLE installation_nodes (
    id uuid PRIMARY KEY,
    organization_id uuid NOT NULL REFERENCES organizations(id),
    parent_id uuid,
    parent_type varchar(16),
    type varchar(16) NOT NULL CHECK (type IN ('UNIT', 'BUILDING', 'FLOOR', 'SPACE', 'CIRCUIT', 'EQUIPMENT')),
    name varchar(160) NOT NULL CHECK (btrim(name) <> ''),
    unit_kind varchar(16) CHECK (unit_kind IN (
        'SCHOOL', 'UNIVERSITY', 'RESIDENTIAL', 'OFFICE', 'COMMERCIAL', 'INDUSTRIAL', 'LABORATORY', 'MIXED', 'OTHER'
    )),
    capacity_watts numeric(14, 3) CHECK (capacity_watts >= 0),
    area_m2 numeric(12, 2) CHECK (area_m2 > 0),
    occupancy_capacity integer CHECK (occupancy_capacity >= 0),
    operating_schedule jsonb CHECK (jsonb_typeof(operating_schedule) = 'object'),
    version bigint NOT NULL DEFAULT 1 CHECK (version > 0),
    created_at timestamptz NOT NULL DEFAULT now(),
    archived_at timestamptz,
    UNIQUE (organization_id, id),
    UNIQUE (organization_id, id, type),
    FOREIGN KEY (organization_id, parent_id, parent_type) REFERENCES installation_nodes(organization_id, id, type),
    CHECK ((type = 'UNIT') = (unit_kind IS NOT NULL)),
    CHECK (
        (type = 'UNIT' AND parent_id IS NULL AND parent_type IS NULL)
        OR (parent_id IS NOT NULL AND parent_type IS NOT NULL AND (
            (type = 'BUILDING' AND parent_type = 'UNIT')
            OR (type = 'FLOOR' AND parent_type = 'BUILDING')
            OR (type = 'SPACE' AND parent_type IN ('BUILDING', 'FLOOR'))
            OR (type = 'CIRCUIT' AND parent_type = 'SPACE')
            OR (type = 'EQUIPMENT' AND parent_type IN ('SPACE', 'CIRCUIT'))
        ))
    )
);
CREATE INDEX installation_nodes_children_idx ON installation_nodes(organization_id, parent_id, name, id);

CREATE TABLE installation_revisions (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    organization_id uuid NOT NULL,
    node_id uuid NOT NULL,
    actor_id uuid NOT NULL REFERENCES app_users(id),
    action varchar(32) NOT NULL CHECK (action IN ('CREATED', 'UPDATED', 'SCHEDULE_UPDATED', 'ARCHIVED', 'RESTORED')),
    previous jsonb,
    current jsonb NOT NULL,
    occurred_at timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY (organization_id, node_id) REFERENCES installation_nodes(organization_id, id)
);
CREATE INDEX installation_revisions_node_idx ON installation_revisions(organization_id, node_id, id DESC);
