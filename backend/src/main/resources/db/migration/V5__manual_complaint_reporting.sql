-- Resolve PostGIS schema without mutating the connection search_path after commit.
DO $$
DECLARE
    postgis_schema text;
BEGIN
    SELECT namespace.nspname INTO postgis_schema
    FROM pg_catalog.pg_extension extension
    JOIN pg_catalog.pg_namespace namespace ON namespace.oid = extension.extnamespace
    WHERE extension.extname = 'postgis';

    IF postgis_schema IS NULL THEN
        RAISE EXCEPTION 'PostGIS must be installed before applying V5';
    END IF;

    PERFORM pg_catalog.set_config(
        'search_path', pg_catalog.format('%I, %I', current_schema(), postgis_schema), true
    );
END
$$;

CREATE SEQUENCE complaint_reference_seq START WITH 100001 INCREMENT BY 1;

CREATE TABLE complaints (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    reference_number varchar(32) UNIQUE,
    municipality_id uuid NOT NULL REFERENCES municipalities(id) ON DELETE RESTRICT,
    citizen_id uuid NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    category_id uuid,
    municipal_area_id uuid,
    incident_id uuid,
    title varchar(160) CHECK (title IS NULL OR btrim(title) <> ''),
    description text CHECK (description IS NULL OR btrim(description) <> ''),
    latitude double precision,
    longitude double precision,
    location geography(Point, 4326),
    address varchar(300) CHECK (address IS NULL OR btrim(address) <> ''),
    source varchar(20) NOT NULL DEFAULT 'MANUAL' CHECK (source IN ('MANUAL', 'AI_ASSISTED')),
    status varchar(24) NOT NULL DEFAULT 'DRAFT'
        CHECK (status IN ('DRAFT', 'SUBMITTED', 'UNDER_REVIEW', 'ASSIGNED', 'IN_PROGRESS',
                          'RESOLVED', 'CLOSED', 'REJECTED', 'DUPLICATE')),
    priority varchar(16) NOT NULL DEFAULT 'NORMAL'
        CHECK (priority IN ('LOW', 'NORMAL', 'HIGH', 'URGENT')),
    idempotency_key uuid,
    request_fingerprint bytea CHECK (request_fingerprint IS NULL OR octet_length(request_fingerprint) = 32),
    submitted_at timestamptz,
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_complaints_category FOREIGN KEY (municipality_id, category_id)
        REFERENCES categories(municipality_id, id) ON DELETE RESTRICT,
    CONSTRAINT fk_complaints_municipal_area FOREIGN KEY (municipality_id, municipal_area_id)
        REFERENCES municipal_areas(municipality_id, id) ON DELETE RESTRICT,
    CONSTRAINT uq_complaints_citizen_idempotency UNIQUE (citizen_id, idempotency_key),
    CONSTRAINT uq_complaints_municipality_id UNIQUE (municipality_id, id),
    CONSTRAINT ck_complaints_coordinates CHECK (
        (latitude IS NULL AND longitude IS NULL AND location IS NULL)
        OR (
            latitude IS NOT NULL AND longitude IS NOT NULL AND location IS NOT NULL
            AND latitude BETWEEN -90 AND 90
            AND longitude BETWEEN -180 AND 180
        )
    ),
    CONSTRAINT ck_complaints_submitted_fields CHECK (
        (status = 'DRAFT' AND reference_number IS NULL AND submitted_at IS NULL)
        OR (
            status <> 'DRAFT'
            AND reference_number IS NOT NULL
            AND btrim(reference_number) <> ''
            AND category_id IS NOT NULL
            AND title IS NOT NULL
            AND description IS NOT NULL
            AND latitude IS NOT NULL
            AND longitude IS NOT NULL
            AND location IS NOT NULL
            AND idempotency_key IS NOT NULL
            AND request_fingerprint IS NOT NULL
            AND submitted_at IS NOT NULL
        )
    )
);

CREATE TABLE complaint_status_history (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    complaint_id uuid NOT NULL REFERENCES complaints(id) ON DELETE RESTRICT,
    sequence_no bigint NOT NULL CHECK (sequence_no >= 0),
    old_status varchar(24)
        CHECK (old_status IS NULL OR old_status IN ('DRAFT', 'SUBMITTED', 'UNDER_REVIEW', 'ASSIGNED',
                                                    'IN_PROGRESS', 'RESOLVED', 'CLOSED', 'REJECTED', 'DUPLICATE')),
    new_status varchar(24) NOT NULL
        CHECK (new_status IN ('DRAFT', 'SUBMITTED', 'UNDER_REVIEW', 'ASSIGNED', 'IN_PROGRESS',
                              'RESOLVED', 'CLOSED', 'REJECTED', 'DUPLICATE')),
    changed_by_user_id uuid REFERENCES users(id) ON DELETE RESTRICT,
    reason_code varchar(63),
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_complaint_status_history_seq UNIQUE (complaint_id, sequence_no),
    CONSTRAINT ck_complaint_status_history_transition CHECK (
        (sequence_no = 0 AND old_status IS NULL)
        OR (sequence_no > 0 AND old_status IS NOT NULL AND old_status <> new_status)
    )
);

CREATE INDEX ix_complaints_location ON complaints USING gist (location);
CREATE INDEX ix_complaints_municipality_status_created
    ON complaints (municipality_id, status, created_at DESC, id DESC);
CREATE INDEX ix_complaints_municipality_category_created
    ON complaints (municipality_id, category_id, created_at DESC, id DESC);
CREATE INDEX ix_complaints_citizen_created
    ON complaints (citizen_id, created_at DESC, id DESC);
CREATE INDEX ix_complaints_citizen_status_created
    ON complaints (citizen_id, status, created_at DESC, id DESC);
CREATE INDEX ix_complaints_municipality_incident
    ON complaints (municipality_id, incident_id) WHERE incident_id IS NOT NULL;
CREATE INDEX ix_complaints_municipality_ward
    ON complaints (municipality_id, municipal_area_id) WHERE municipal_area_id IS NOT NULL;
CREATE INDEX ix_complaint_status_history_complaint_seq
    ON complaint_status_history (complaint_id, sequence_no DESC);
