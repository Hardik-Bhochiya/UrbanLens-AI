# PostgreSQL foundation

See the [database architecture](../database.md) for the Phase 2 foundation, full ER model and migration rollout.

The [local database image](../../infrastructure/docker/postgres/Dockerfile) packages PostgreSQL 16, [pgvector](https://github.com/pgvector/pgvector/tree/v0.8.2#docker) and PostGIS. Compose binds PostgreSQL to loopback, waits for readiness, and uses a named volume. Flyway runs [V1](../../backend/src/main/resources/db/migration/V1__enable_postgis_and_pgvector.sql) during Spring startup to enable the extensions in the database. Phase 1 does not create operational tables, indexes or seed data. Hibernate validates the schema and does not write DDL.

For production, provision the extension binaries and enable `postgis` and `vector` as a database administrator before deploying Spring. Give Flyway the rights to create its history table and apply migrations in a dedicated empty schema; use `DATABASE_SCHEMA` to set the Flyway and Hibernate schema. Keep extensions on the database role's search path, or configure the JDBC URL's `currentSchema` with both the application and extension schemas (e.g. `urbanlens,extensions,public`, adjusted to match the installation). Use a verified TLS connection with a trusted CA. Do not baseline a nonempty schema by default.

## Verify locally

1. From the repository root, run `docker compose config --quiet`, then `docker compose up -d --build --wait postgres`. If port 5432 is unavailable, set `POSTGRES_PORT=55432` for Compose and `DATABASE_URL=jdbc:postgresql://127.0.0.1:55432/urbanlens` in the shell running Spring or the integration test. The Compose backend always uses the internal PostgreSQL port by default.
2. From the [backend directory](../../backend/), run `.\mvnw.cmd -Ppostgres-it verify` on Windows (or `./mvnw -Ppostgres-it verify` on Unix). Use only a dedicated development database: this starts the app and applies pending migrations. It checks Flyway, both extensions, and both health responses over HTTP.
3. For a manual check, start Spring with `dev` (see the [root README](../../README.md)), then request `/api/health`, `/actuator/health` and `/actuator/health/db`. Expect HTTP 200, 200 and 403 respectively. With a local-only test instance, stop PostgreSQL with `docker compose stop postgres`: the API liveness route should still respond 200, while aggregate health should report 503. Restart PostgreSQL with `docker compose start postgres`.

The Compose default user and password are local placeholders, not deployment credentials. If you change them after a volume has initialized, the original database credentials persist until explicitly changed in PostgreSQL.
