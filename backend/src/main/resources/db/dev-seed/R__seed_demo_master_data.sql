-- Development-only repeatable seed data. Never loaded in production profile.
-- Resolves the PostGIS schema locally without modifying the connection search_path after commit.
DO $$
DECLARE
    postgis_schema text;
    pilot_id uuid;
BEGIN
    SELECT namespace.nspname INTO postgis_schema
    FROM pg_catalog.pg_extension extension
    JOIN pg_catalog.pg_namespace namespace ON namespace.oid = extension.extnamespace
    WHERE extension.extname = 'postgis';

    IF postgis_schema IS NULL THEN
        RAISE EXCEPTION 'PostGIS must be installed before applying dev seed data';
    END IF;

    PERFORM pg_catalog.set_config(
        'search_path', pg_catalog.format('%I, %I', current_schema(), postgis_schema), true
    );

    INSERT INTO municipalities (code, name, boundary, is_active)
    VALUES (
        'pilot',
        'Pilot Municipality',
        ST_GeomFromText('MULTIPOLYGON(((72.75 18.90, 72.95 18.90, 72.95 19.15, 72.75 19.15, 72.75 18.90)))', 4326),
        true
    )
    ON CONFLICT (code) DO NOTHING;

    SELECT id INTO pilot_id FROM municipalities WHERE code = 'pilot';

    INSERT INTO municipal_areas (municipality_id, code, name, boundary, is_active)
    VALUES
        (
            pilot_id,
            'ward-1',
            'Ward 1 - Central',
            ST_GeomFromText('MULTIPOLYGON(((72.75 18.90, 72.95 18.90, 72.95 19.02, 72.75 19.02, 72.75 18.90)))', 4326),
            true
        ),
        (
            pilot_id,
            'ward-2',
            'Ward 2 - North',
            ST_GeomFromText('MULTIPOLYGON(((72.75 19.02, 72.95 19.02, 72.95 19.15, 72.75 19.15, 72.75 19.02)))', 4326),
            true
        )
    ON CONFLICT (municipality_id, code) DO NOTHING;

    INSERT INTO departments (municipality_id, code, name, is_active, is_default_triage)
    VALUES
        (pilot_id, 'roads', 'Roads and Bridges', true, false),
        (pilot_id, 'sanitation', 'Solid Waste and Sanitation', true, false),
        (pilot_id, 'water', 'Water Supply', true, false),
        (pilot_id, 'drainage', 'Stormwater and Drainage', true, false),
        (pilot_id, 'streetlights', 'Street Lighting and Electrical', true, false),
        (pilot_id, 'public_infra', 'Public Infrastructure and Facilities', true, false),
        (pilot_id, 'triage', 'General Civic Triage', true, false)
    ON CONFLICT (municipality_id, code) DO NOTHING;

    -- Mark triage department as default only if no active default triage department is already configured.
    UPDATE departments d
    SET is_default_triage = true, updated_at = CURRENT_TIMESTAMP, version = d.version + 1
    WHERE d.municipality_id = pilot_id
      AND d.code = 'triage'
      AND d.is_active = true
      AND d.is_default_triage = false
      AND NOT EXISTS (
          SELECT 1 FROM departments existing
          WHERE existing.municipality_id = pilot_id
            AND existing.is_default_triage = true
            AND existing.is_active = true
      );

    INSERT INTO categories (municipality_id, code, name, description, is_active)
    VALUES
        (pilot_id, 'road_damage', 'Road damage', 'Potholes, cracked pavement, broken curbs and damaged road surfaces.', true),
        (pilot_id, 'garbage_sanitation', 'Garbage and sanitation', 'Uncollected waste, overflowing bins, illegal dumping and street cleaning.', true),
        (pilot_id, 'water_supply', 'Water supply', 'Pipeline leaks, low water pressure, contaminated supply and outage complaints.', true),
        (pilot_id, 'drainage', 'Drainage', 'Blocked drains, waterlogging, open manholes and stormwater overflow.', true),
        (pilot_id, 'streetlights', 'Streetlights', 'Non-working street lamps, flickering lights, damaged poles and dark stretches.', true),
        (pilot_id, 'public_infrastructure', 'Public infrastructure', 'Damaged parks, footpaths, benches, signage, bus shelters and civic buildings.', true),
        (pilot_id, 'other_civic_issues', 'Other civic issues', 'General civic complaints that do not fit an established category.', true)
    ON CONFLICT (municipality_id, code) DO NOTHING;

    INSERT INTO category_departments (municipality_id, category_id, department_id, is_primary, is_active)
    SELECT pilot_id, c.id, d.id, true, true
    FROM (VALUES
        ('road_damage', 'roads'),
        ('garbage_sanitation', 'sanitation'),
        ('water_supply', 'water'),
        ('drainage', 'drainage'),
        ('streetlights', 'streetlights'),
        ('public_infrastructure', 'public_infra'),
        ('other_civic_issues', 'triage')
    ) AS mapping(category_code, department_code)
    JOIN categories c ON c.municipality_id = pilot_id AND c.code = mapping.category_code
    JOIN departments d ON d.municipality_id = pilot_id AND d.code = mapping.department_code
    WHERE NOT EXISTS (
        SELECT 1 FROM category_departments existing_primary
        WHERE existing_primary.municipality_id = pilot_id
          AND existing_primary.category_id = c.id
          AND existing_primary.is_primary = true
          AND existing_primary.is_active = true
    )
    ON CONFLICT (municipality_id, category_id, department_id) DO NOTHING;
END
$$;
