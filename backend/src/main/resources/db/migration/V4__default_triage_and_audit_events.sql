ALTER TABLE departments
    ADD COLUMN is_default_triage boolean NOT NULL DEFAULT false;

CREATE UNIQUE INDEX ux_departments_active_default_triage
    ON departments (municipality_id)
    WHERE is_default_triage AND is_active;

CREATE INDEX ix_municipal_areas_municipality_active_code
    ON municipal_areas (municipality_id, is_active, code);

CREATE INDEX ix_departments_municipality_active_code
    ON departments (municipality_id, is_active, code);

CREATE INDEX ix_categories_municipality_active_code
    ON categories (municipality_id, is_active, code);

CREATE TABLE audit_events (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    municipality_id uuid NOT NULL REFERENCES municipalities(id) ON DELETE RESTRICT,
    actor_user_id uuid REFERENCES users(id) ON DELETE RESTRICT,
    event_type varchar(80) NOT NULL CHECK (event_type ~ '^[a-z0-9][a-z0-9_.-]*$'),
    target_type varchar(63) NOT NULL CHECK (target_type ~ '^[a-z0-9][a-z0-9_-]*$'),
    target_id uuid NOT NULL,
    correlation_id uuid,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX ix_audit_events_municipality_created
    ON audit_events (municipality_id, created_at DESC, id DESC);

CREATE INDEX ix_audit_events_target
    ON audit_events (municipality_id, target_type, target_id, created_at DESC);
