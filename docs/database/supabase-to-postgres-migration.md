# Supabase to Standalone PostgreSQL Migration Plan

Use this runbook **only** if an existing Supabase PostgreSQL database contains data that must be moved to standalone PostgreSQL. **Never drop, truncate, or delete the source Supabase database** until the target database is verified, backed up, and signed off in production.

## 1. Compatibility audit (Phases 1–5)

All Flyway migrations (`V1`–`V5`) and the dev seed (`R__seed_demo_master_data.sql`) were reviewed:

| Migration | Supabase-specific SQL, roles, or schemas? | Action |
| --- | --- | --- |
| `V1__enable_postgis_and_pgvector.sql` | None (`CREATE EXTENSION IF NOT EXISTS postgis; vector;`) | Keep unchanged |
| `V2__identity_and_municipal_configuration.sql` | Header comment only (mentions Supabase). Uses dynamic `pg_catalog.pg_extension` schema lookup, standard PostgreSQL SQL, no `auth.*`/`storage.*`/`anon`/`authenticated`/`service_role`. | Keep unchanged (never modify applied migrations) |
| `V3__authentication_sessions_and_admin_role.sql` | None | Keep unchanged |
| `V4__default_triage_and_audit_events.sql` | None | Keep unchanged |
| `V5__manual_complaint_reporting.sql` | None (dynamic PostGIS schema lookup, standard `geography(Point, 4326)`) | Keep unchanged |

**Corrective SQL migration needed:** None. Existing JPA entities, repositories, composite FKs, and constraints are 100% compatible with standalone PostgreSQL 16 + PostGIS 3 + `pgvector` 0.8.2.

## 2. Pre-migration backup (source Supabase DB)

Use the **direct** PostgreSQL connection string (not a transaction pooler) from Supabase and PostgreSQL client tools matching the major version:

```bash
export SUPABASE_DB_URL="postgresql://<user>:<password>@<supabase-direct-host>:5432/postgres?sslmode=require"
export APP_SCHEMA="public"   # replace with your actual DATABASE_SCHEMA if not public
export BACKUP_FILE="urbanlens_supabase_$(date -u +%Y%m%dT%H%M%SZ).dump"

# 1. Inspect schema, extensions, and row counts before dumping
psql "$SUPABASE_DB_URL" -c "SELECT extname, extversion FROM pg_extension WHERE extname IN ('postgis', 'vector');"
psql "$SUPABASE_DB_URL" -c "SELECT version FROM ${APP_SCHEMA}.flyway_schema_history ORDER BY installed_rank;"

# 2. Create a custom-format backup scoped to the application schema ONLY
#    (avoids dumping Supabase internal schemas: auth, storage, realtime, vault, etc.)
pg_dump "$SUPABASE_DB_URL" \
  --format=custom \
  --no-owner \
  --no-privileges \
  --schema="${APP_SCHEMA}" \
  --file="${BACKUP_FILE}"

# 3. Record checksum and confirm the archive is readable
sha256sum "${BACKUP_FILE}" > "${BACKUP_FILE}.sha256"
pg_restore --list "${BACKUP_FILE}" | head -n 40
```

Store both `${BACKUP_FILE}` and `${BACKUP_FILE}.sha256` in encrypted backup storage before proceeding.

## 3. Provision target standalone PostgreSQL

Ensure the target PostgreSQL 16+ server has both PostGIS and `pgvector` installed (local dev uses `infrastructure/docker/postgres/Dockerfile`):

```bash
export TARGET_DB_URL="postgresql://${DB_USERNAME}:${DB_PASSWORD}@${DB_HOST}:${DB_PORT}/${DB_NAME}"

psql "$TARGET_DB_URL" -c "CREATE EXTENSION IF NOT EXISTS postgis;"
psql "$TARGET_DB_URL" -c "CREATE EXTENSION IF NOT EXISTS vector;"
# Only if APP_SCHEMA is not 'public':
psql "$TARGET_DB_URL" -c "CREATE SCHEMA IF NOT EXISTS ${APP_SCHEMA};"
```

## 4. Restore into standalone PostgreSQL (source remains untouched)

```bash
pg_restore \
  --dbname="$TARGET_DB_URL" \
  --no-owner \
  --no-privileges \
  --single-transaction \
  --exit-on-error \
  "${BACKUP_FILE}"
```

If restoring from a different schema name into `public` (or vice versa), review `pg_restore --list` and remap roles/search path explicitly before running with `--single-transaction`.

## 5. Post-restore verification

1. **Verify extensions and Flyway history:**
   ```sql
   SELECT extname, extversion FROM pg_extension WHERE extname IN ('postgis', 'vector') ORDER BY extname;
   SELECT ST_SRID(ST_SetSRID(ST_MakePoint(72.85, 18.96), 4326));
   SELECT '[1,2]'::vector <-> '[1,2]'::vector;
   SELECT installed_rank, version, description, success FROM flyway_schema_history ORDER BY installed_rank;
   ```
2. **Verify sequences** (especially `complaint_reference_seq`):
   ```sql
   SELECT last_value, is_called FROM complaint_reference_seq;
   ```
3. **Compare row counts** between source (read-only) and target across `municipalities`, `municipal_areas`, `users`, `roles`, `user_roles`, `departments`, `department_members`, `categories`, `category_departments`, `auth_sessions`, `auth_refresh_tokens`, `audit_events`, `complaints`, and `complaint_status_history`.
4. **Start Spring Boot** against the target DB with `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USERNAME`, `DB_PASSWORD`, and `DATABASE_SCHEMA` set. Confirm Flyway reports `Schema is up to date` and Hibernate `ddl-auto: validate` succeeds.
5. **Verify health and smoke tests:**
   - `GET /api/health` → `200 UP`
   - `GET /actuator/health` → `200 {"status":"UP"}`
   - Login, `GET /api/v1/auth/me`, `GET /api/v1/categories`, `GET /api/v1/complaints/me`.

## 6. Rollback & retention

- **Rollback:** switch Spring Boot's `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USERNAME`, `DB_PASSWORD` back to the untouched Supabase instance (only safe before new writes land on standalone PostgreSQL, or after reverse-syncing delta writes).
- **Source retention:** keep the Supabase source database read-only and archived during the observation window. **Do not delete it** until business owners sign off on the cutover.
