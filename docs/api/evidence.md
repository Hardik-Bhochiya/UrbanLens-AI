# Phase 6 — Secure Complaint Image Storage and Evidence Validation

UrbanLens-AI stores **image metadata and evidence check records** in standalone PostgreSQL (`complaint_images`, `evidence_checks`) and stores **raw image bytes** in private **MinIO** object storage (or optional local disk storage in dev/tests via `STORAGE_PROVIDER=local`). Raw image bytes are never stored in PostgreSQL, and no Supabase services are used.

No AI-based image analysis is performed in Phase 6 (`CATEGORY_MISMATCH` is defined in the reason-code enum for future Phase 7 use only).

## Endpoints

All endpoints require a valid bearer JWT (`Authorization: Bearer <accessToken>`).

| Method & Path | Authorization | Purpose | Success |
| --- | --- | --- | --- |
| `POST /api/v1/complaints/{id}/images` | Owning citizen only | Upload JPEG/PNG image (`multipart/form-data`, part `file`), validate actual bytes, hash SHA-256, extract EXIF, store in private MinIO, persist metadata & credibility checks | `201` |
| `GET /api/v1/complaints/{id}/images` | Owning citizen, or `OFFICER`/`CMO`/`ADMIN` in same municipality | List available image metadata and advisory evidence checks | `200` |
| `GET /api/v1/images/{id}/access-url` | Owning citizen, or `OFFICER`/`CMO`/`ADMIN` in same municipality | Generate a short-lived presigned GET URL (`5m` default) after resource-level authorization | `200` |
| `DELETE /api/v1/images/{id}` | Owning citizen or `ADMIN` in same municipality | Delete object from storage and mark record `PURGED` (only while complaint is `DRAFT` or `SUBMITTED`; audited in `audit_events`) | `204` |

## Upload workflow

```text
Client (multipart/form-data)
  → Spring Security JWT + AuthPrincipal
  → EvidenceService: verify ownership, complaint lifecycle, max image count
  → ImageValidationService:
      1. Size limit check (default 5 MB)
      2. Magic-byte detection (JPEG FF D8 FF, PNG 89 50 4E 47 0D 0A 1A 0A)
      3. ImageIO decode & max dimension check (default 6000×6000)
      4. SHA-256 digest
      5. Sanitized original filename + collision-free UUID object key
      6. Optional EXIF timestamp & GPS extraction (missing EXIF is allowed)
  → StorageService.putObject (MinIO private bucket or local fallback)
  → PostgreSQL transaction: persist ComplaintImage + EvidenceCheck rows
      ↳ On DB failure: compensating StorageService.deleteObject(objectKey)
  → 201 Created with metadata + evidenceChecks
```

## Retrieval workflow

1. Client calls `GET /api/v1/complaints/{id}/images` to retrieve metadata and evidence check indicators.
2. Client calls `GET /api/v1/images/{id}/access-url` for each image to render.
3. Spring verifies that the caller either owns the complaint or is an active `OFFICER`, `CMO`, or `ADMIN` in the same municipality.
4. Spring returns a short-lived presigned GET URL (`IMAGE_URL_TTL`, default `5m`) pointing to the private object — the bucket is never made public.

## Evidence checks & reason codes

Evidence checks are **review indicators, not proof of fraud**. Missing EXIF metadata never rejects a complaint or image upload.

| Check type | Reason code | Outcome |
| --- | --- | --- |
| `EXIF_METADATA` | `MISSING_EXIF` | `INCONCLUSIVE` when no EXIF data exists; otherwise `PASS` |
| `EXIF_TIMESTAMP` | `MISSING_EXIF` / `TIMESTAMP_MISMATCH` | `INCONCLUSIVE` if absent; `FLAGGED` if older than `EVIDENCE_EXIF_MAX_AGE` (default `7d`) or > 1h in future |
| `EXIF_LOCATION` | `MISSING_EXIF` / `LOCATION_MISMATCH` | `INCONCLUSIVE` if absent; `FLAGGED` if Haversine distance exceeds `EVIDENCE_EXIF_MAX_DISTANCE_METERS` (default `2000m`) |
| `IMAGE_DUPLICATE` | `DUPLICATE_IMAGE` | `FLAGGED` if an identical `SHA-256` hash already exists in `AVAILABLE` state |
| `IMAGE_QUALITY` | `LOW_IMAGE_QUALITY` | `FLAGGED` if width or height is below `IMAGE_MIN_WIDTH_PX`/`IMAGE_MIN_HEIGHT_PX` (default `200×200`) |
| *(Reserved Phase 7)* | `CATEGORY_MISMATCH` | Not evaluated in Phase 6 |

## Storage abstraction & configuration

`StorageService` decouples `EvidenceService` from the backing object store so MinIO can later be replaced with Amazon S3 by adding a single `S3StorageService` implementation with zero changes to complaint or evidence business logic.

| Environment variable | Default | Purpose |
| --- | --- | --- |
| `STORAGE_PROVIDER` | `minio` | `minio` or `local` |
| `MINIO_ENDPOINT` | `http://127.0.0.1:9000` (dev) | S3-compatible MinIO endpoint |
| `MINIO_ACCESS_KEY` | dev placeholder | MinIO access key |
| `MINIO_SECRET_KEY` | dev placeholder | MinIO secret key |
| `MINIO_BUCKET` | `urbanlens-evidence` | Private bucket name |
| `IMAGE_MAX_SIZE_BYTES` | `5242880` | Max upload size (5 MB) |
| `IMAGE_MAX_WIDTH_PX` / `IMAGE_MAX_HEIGHT_PX` | `6000` / `6000` | Max decoded dimensions |
| `IMAGE_MIN_WIDTH_PX` / `IMAGE_MIN_HEIGHT_PX` | `200` / `200` | Quality flag threshold |
| `IMAGE_MAX_PER_COMPLAINT` | `5` | Max non-purged images per complaint |
| `IMAGE_URL_TTL` | `5m` | Presigned GET URL lifetime |
| `EVIDENCE_EXIF_MAX_AGE` | `7d` | Timestamp mismatch window |
| `EVIDENCE_EXIF_MAX_DISTANCE_METERS` | `2000` | GPS mismatch threshold |

## Deletion & retention

- Citizens (and admins in the same municipality) can delete images **only** while the complaint status is `DRAFT` or `SUBMITTED`.
- Once a complaint enters `UNDER_REVIEW`, `ASSIGNED`, `IN_PROGRESS`, `RESOLVED`, `CLOSED`, `REJECTED`, or `DUPLICATE`, deletion returns `409 INVALID_COMPLAINT_STATE` to preserve evidence integrity.
- Deletion removes the object from storage, marks the DB row `PURGED` (preserving metadata), and writes an `audit_events` record (`complaint_image.deleted`).
- `EvidenceService.cleanupPendingOrphans(Duration olderThan)` provides idempotent cleanup for any stale `PENDING` records.
