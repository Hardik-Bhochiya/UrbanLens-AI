-- Supabase may install PostGIS outside the application schema. Resolve its
-- actual schema without changing the connection's search path after commit.
DO $$
DECLARE
    postgis_schema text;
BEGIN
    SELECT namespace.nspname INTO postgis_schema
    FROM pg_catalog.pg_extension extension
    JOIN pg_catalog.pg_namespace namespace ON namespace.oid = extension.extnamespace
    WHERE extension.extname = 'postgis';

    IF postgis_schema IS NULL THEN
        RAISE EXCEPTION 'PostGIS must be installed before applying V2';
    END IF;

    PERFORM pg_catalog.set_config(
        'search_path', pg_catalog.format('%I, %I', current_schema(), postgis_schema), true
    );
END
$$;

CREATE TABLE municipalities (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    code varchar(63) NOT NULL UNIQUE CHECK (code ~ '^[a-z0-9][a-z0-9_-]*$'),
    name varchar(160) NOT NULL CHECK (btrim(name) <> ''),
    boundary geometry(MultiPolygon, 4326) NOT NULL,
    is_active boolean NOT NULL DEFAULT true,
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_municipalities_boundary CHECK (
        NOT ST_IsEmpty(boundary) AND ST_IsValid(boundary)
        AND ST_XMin(boundary) >= -180 AND ST_XMax(boundary) <= 180
        AND ST_YMin(boundary) >= -90 AND ST_YMax(boundary) <= 90
    )
);

CREATE TABLE users (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    email varchar(254) NOT NULL UNIQUE CHECK (email <> '' AND email = lower(btrim(email))),
    display_name varchar(160) NOT NULL CHECK (btrim(display_name) <> ''),
    password_hash text CHECK (btrim(password_hash) <> ''),
    status varchar(16) NOT NULL DEFAULT 'pending' CHECK (status IN ('pending', 'active', 'disabled')),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE roles (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    code varchar(63) NOT NULL UNIQUE CHECK (code ~ '^[a-z][a-z0-9_]*$'),
    name varchar(100) NOT NULL CHECK (btrim(name) <> ''),
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE user_roles (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    municipality_id uuid NOT NULL REFERENCES municipalities(id) ON DELETE RESTRICT,
    user_id uuid NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    role_id uuid NOT NULL REFERENCES roles(id) ON DELETE RESTRICT,
    is_active boolean NOT NULL DEFAULT true,
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_user_roles_scope UNIQUE (municipality_id, user_id, role_id)
);

CREATE TABLE departments (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    municipality_id uuid NOT NULL REFERENCES municipalities(id) ON DELETE RESTRICT,
    code varchar(63) NOT NULL CHECK (code ~ '^[a-z0-9][a-z0-9_-]*$'),
    name varchar(160) NOT NULL CHECK (btrim(name) <> ''),
    is_active boolean NOT NULL DEFAULT true,
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_departments_municipality_code UNIQUE (municipality_id, code),
    CONSTRAINT uq_departments_municipality_id UNIQUE (municipality_id, id)
);

CREATE TABLE department_members (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    department_id uuid NOT NULL REFERENCES departments(id) ON DELETE RESTRICT,
    user_id uuid NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    is_active boolean NOT NULL DEFAULT true,
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_department_members_user UNIQUE (department_id, user_id),
    CONSTRAINT uq_department_members_department_id UNIQUE (department_id, id)
);

CREATE TABLE municipal_areas (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    municipality_id uuid NOT NULL REFERENCES municipalities(id) ON DELETE RESTRICT,
    code varchar(63) NOT NULL CHECK (code ~ '^[a-z0-9][a-z0-9_-]*$'),
    name varchar(160) NOT NULL CHECK (btrim(name) <> ''),
    boundary geometry(MultiPolygon, 4326) NOT NULL,
    is_active boolean NOT NULL DEFAULT true,
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_municipal_areas_municipality_code UNIQUE (municipality_id, code),
    CONSTRAINT uq_municipal_areas_municipality_id UNIQUE (municipality_id, id),
    CONSTRAINT ck_municipal_areas_boundary CHECK (
        NOT ST_IsEmpty(boundary) AND ST_IsValid(boundary)
        AND ST_XMin(boundary) >= -180 AND ST_XMax(boundary) <= 180
        AND ST_YMin(boundary) >= -90 AND ST_YMax(boundary) <= 90
    )
);

CREATE TABLE categories (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    municipality_id uuid NOT NULL REFERENCES municipalities(id) ON DELETE RESTRICT,
    code varchar(63) NOT NULL CHECK (code ~ '^[a-z0-9][a-z0-9_-]*$'),
    name varchar(160) NOT NULL CHECK (btrim(name) <> ''),
    description text,
    is_active boolean NOT NULL DEFAULT true,
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_categories_municipality_code UNIQUE (municipality_id, code),
    CONSTRAINT uq_categories_municipality_id UNIQUE (municipality_id, id)
);

CREATE TABLE category_departments (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    municipality_id uuid NOT NULL,
    category_id uuid NOT NULL,
    department_id uuid NOT NULL,
    is_primary boolean NOT NULL DEFAULT false,
    is_active boolean NOT NULL DEFAULT true,
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_category_departments_category FOREIGN KEY (municipality_id, category_id)
        REFERENCES categories(municipality_id, id) ON DELETE RESTRICT,
    CONSTRAINT fk_category_departments_department FOREIGN KEY (municipality_id, department_id)
        REFERENCES departments(municipality_id, id) ON DELETE RESTRICT,
    CONSTRAINT uq_category_departments_route UNIQUE (municipality_id, category_id, department_id)
);

CREATE INDEX ix_user_roles_user_municipality ON user_roles (user_id, municipality_id);
CREATE INDEX ix_user_roles_role ON user_roles (role_id);
CREATE INDEX ix_department_members_user ON department_members (user_id);
CREATE INDEX ix_category_departments_department ON category_departments (municipality_id, department_id);
CREATE UNIQUE INDEX ux_category_departments_active_primary
    ON category_departments (municipality_id, category_id) WHERE is_primary AND is_active;

CREATE INDEX ix_municipalities_boundary ON municipalities USING gist (boundary);
CREATE INDEX ix_municipal_areas_boundary ON municipal_areas USING gist (boundary);

INSERT INTO roles (code, name) VALUES
    ('citizen', 'Citizen'),
    ('municipal_admin', 'Municipal administrator'),
    ('department_officer', 'Department officer'),
    ('field_worker', 'Field worker');
