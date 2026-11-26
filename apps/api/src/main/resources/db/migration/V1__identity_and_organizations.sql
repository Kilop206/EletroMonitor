CREATE TABLE app_users (
    id uuid PRIMARY KEY,
    email varchar(254) NOT NULL UNIQUE CHECK (email = lower(email)),
    display_name varchar(120) NOT NULL,
    password_hash text NOT NULL,
    super_admin boolean NOT NULL DEFAULT false,
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE organizations (
    id uuid PRIMARY KEY,
    name varchar(160) NOT NULL,
    timezone varchar(100) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE organization_members (
    organization_id uuid NOT NULL REFERENCES organizations(id),
    user_id uuid NOT NULL REFERENCES app_users(id),
    role varchar(30) NOT NULL CHECK (role IN (
        'ORGANIZATION_ADMIN', 'ENERGY_MANAGER', 'TECHNICIAN', 'TEACHER', 'STUDENT', 'VIEWER'
    )),
    PRIMARY KEY (organization_id, user_id)
);
CREATE INDEX organization_members_user_idx ON organization_members(user_id, organization_id);

CREATE TABLE auth_sessions (
    id uuid PRIMARY KEY,
    user_id uuid NOT NULL REFERENCES app_users(id),
    refresh_hash char(64) NOT NULL UNIQUE,
    expires_at timestamptz NOT NULL
);
CREATE INDEX auth_sessions_user_idx ON auth_sessions(user_id);
CREATE INDEX auth_sessions_expiry_idx ON auth_sessions(expires_at);

CREATE TABLE account_challenges (
    email varchar(254) NOT NULL,
    purpose varchar(20) NOT NULL CHECK (purpose IN ('REGISTER', 'RESET')),
    token_hash char(64) NOT NULL UNIQUE,
    issued_at timestamptz NOT NULL,
    expires_at timestamptz NOT NULL,
    PRIMARY KEY (email, purpose)
);
CREATE INDEX account_challenges_expiry_idx ON account_challenges(expires_at);

CREATE TABLE audit_events (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    actor_id uuid NOT NULL REFERENCES app_users(id),
    organization_id uuid REFERENCES organizations(id),
    action varchar(50) NOT NULL,
    target_id uuid,
    occurred_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX audit_events_organization_idx ON audit_events(organization_id, id DESC);
