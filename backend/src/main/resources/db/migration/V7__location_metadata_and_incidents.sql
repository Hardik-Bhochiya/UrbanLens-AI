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
        RAISE EXCEPTION 'PostGIS must be installed before applying V7';
    END IF;

    PERFORM pg_catalog.set_config(
        'search_path', pg_catalog.format('%I, %I', current_schema(), postgis_schema), true
    );
END
$$;

ALTER TABLE complaints
    ADD COLUMN location_accuracy_meters double precision
        CHECK (location_accuracy_meters IS NULL OR location_accuracy_meters >= 0),
    ADD COLUMN location_source varchar(24) NOT NULL DEFAULT 'MANUAL_PIN'
        CHECK (location_source IN ('BROWSER_GPS', 'MANUAL_PIN', 'MANUAL_ADDRESS', 'GEOCODED')),
    ADD COLUMN out_of_area boolean NOT NULL DEFAULT false,
    ADD COLUMN needs_location_review boolean NOT NULL DEFAULT false;

CREATE INDEX ix_complaints_municipality_location_review
    ON complaints (municipality_id, needs_location_review)
    WHERE needs_location_review = true;

CREATE TABLE incidents (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    municipality_id uuid NOT NULL REFERENCES municipalities(id) ON DELETE RESTRICT,
    category_id uuid NOT NULL,
    municipal_area_id uuid,
    title varchar(160) NOT NULL CHECK (btrim(title) <> ''),
    status varchar(24) NOT NULL DEFAULT 'OPEN'
        CHECK (status IN ('OPEN', 'IN_PROGRESS', 'RESOLVED', 'CLOSED')),
    latitude double precision NOT NULL CHECK (latitude BETWEEN -90 AND 90),
    longitude double precision NOT NULL CHECK (longitude BETWEEN -180 AND 180),
    location geography(Point, 4326) NOT NULL,
    resolved_at timestamptz,
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_incidents_category FOREIGN KEY (municipality_id, category_id)
        REFERENCES categories(municipality_id, id) ON DELETE RESTRICT,
    CONSTRAINT fk_incidents_municipal_area FOREIGN KEY (municipality_id, municipal_area_id)
        REFERENCES municipal_areas(municipality_id, id) ON DELETE RESTRICT
);

CREATE INDEX ix_incidents_location ON incidents USING gist (location);
CREATE INDEX ix_incidents_municipality_status_created
    ON incidents (municipality_id, status, created_at DESC, id DESC);
