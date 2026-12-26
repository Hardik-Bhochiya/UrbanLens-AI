CREATE TABLE complaint_images (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    complaint_id uuid NOT NULL REFERENCES complaints(id) ON DELETE RESTRICT,
    uploaded_by_user_id uuid NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    bucket varchar(120) NOT NULL CHECK (btrim(bucket) <> ''),
    object_key varchar(255) NOT NULL CHECK (btrim(object_key) <> ''),
    original_filename varchar(255) NOT NULL CHECK (btrim(original_filename) <> ''),
    media_type varchar(64) NOT NULL CHECK (media_type IN ('image/jpeg', 'image/png')),
    byte_size bigint NOT NULL CHECK (byte_size > 0),
    sha256_hash bytea NOT NULL CHECK (octet_length(sha256_hash) = 32),
    width_px int NOT NULL CHECK (width_px > 0),
    height_px int NOT NULL CHECK (height_px > 0),
    exif_present boolean NOT NULL DEFAULT false,
    exif_captured_at timestamptz,
    exif_latitude double precision CHECK (exif_latitude IS NULL OR (exif_latitude BETWEEN -90 AND 90)),
    exif_longitude double precision CHECK (exif_longitude IS NULL OR (exif_longitude BETWEEN -180 AND 180)),
    state varchar(16) NOT NULL DEFAULT 'PENDING' CHECK (state IN ('PENDING', 'AVAILABLE', 'PURGED')),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_complaint_images_bucket_key UNIQUE (bucket, object_key),
    CONSTRAINT uq_complaint_images_complaint_id UNIQUE (complaint_id, id),
    CONSTRAINT ck_complaint_images_exif_coords CHECK (
        (exif_latitude IS NULL AND exif_longitude IS NULL)
        OR (exif_latitude IS NOT NULL AND exif_longitude IS NOT NULL)
    )
);

CREATE TABLE evidence_checks (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    complaint_id uuid NOT NULL REFERENCES complaints(id) ON DELETE RESTRICT,
    complaint_image_id uuid,
    check_key uuid NOT NULL,
    check_type varchar(64) NOT NULL CHECK (btrim(check_type) <> ''),
    outcome varchar(16) NOT NULL CHECK (outcome IN ('PASS', 'FLAGGED', 'INCONCLUSIVE')),
    reason_code varchar(64),
    details varchar(300),
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_evidence_checks_image FOREIGN KEY (complaint_id, complaint_image_id)
        REFERENCES complaint_images(complaint_id, id) ON DELETE RESTRICT,
    CONSTRAINT uq_evidence_checks_key UNIQUE (complaint_id, check_key)
);

CREATE INDEX ix_complaint_images_complaint_state
    ON complaint_images (complaint_id, state, created_at ASC);

CREATE INDEX ix_complaint_images_sha256_state
    ON complaint_images (sha256_hash, state);

CREATE INDEX ix_evidence_checks_complaint
    ON evidence_checks (complaint_id, created_at ASC);

CREATE INDEX ix_evidence_checks_image
    ON evidence_checks (complaint_image_id) WHERE complaint_image_id IS NOT NULL;
