# UrbanLens-AI

UrbanLens-AI is a civic assistance and complaint management platform built on a standalone PostgreSQL (PostGIS + `pgvector`) database and prepared for MinIO private object storage. It includes JWT authentication and authorization (FR01), master-data administration, manual civic complaint reporting (FR02), a React frontend, and a private FastAPI AI service.

## Architecture

```text
Browser (React) ── REST /api/v1 ──> Spring Boot ── internal REST ──> FastAPI
                                     │     │
                                     │     └── MinIO (Phase 6 private object storage)
                                     └── Standalone PostgreSQL (PostGIS + pgvector)
```

Spring Boot is a modular monolith organized by feature. It owns authorization, business rules, persistence, and all complaint state changes. FastAPI provides analysis and suggestions only; it must not authorize changes or write complaint state. The browser only talks to Spring. API liveness does not call downstream services; aggregate Actuator health checks PostgreSQL but not FastAPI or MinIO.

| Directory | Contents |
| --- | --- |
| [frontend](frontend/) | React, TypeScript, Vite, Tailwind CSS 4 via its Vite plugin, React Router and Axios |
| [backend](backend/) | Java 21, Maven, Spring Boot Web, Security, Validation, JPA, PostgreSQL, Flyway, Actuator |
| [ai-service](ai-service/) | Python 3.11, FastAPI, Uvicorn, Pydantic Settings, LangChain, LangGraph, Gemini adapter; optional YOLO, PyTorch, OpenCV and Sentence Transformers |
| [infrastructure/docker/postgres](infrastructure/docker/postgres/) | Standalone PostgreSQL 16 Docker image bundled with PostGIS 3 and `pgvector` 0.8.2 |
| [docs](docs/) | Requirements, architecture, database, API, migration runbook, evaluation and testing notes |

## Quick start with Docker Compose

Install Git and Docker with Compose v2. Run from the repository root with Docker running:

```sh
docker compose config --quiet
docker compose up --build
# Stop and remove the development containers:
docker compose down
```

Open http://localhost:5173. To override defaults, copy [.env.example](.env.example) to `.env` in the root. If port `5432` is already used by a local PostgreSQL service, set `POSTGRES_PORT=55432` in `.env` (or your shell). MinIO is started on loopback (`9000` API, `9001` Console) and is reserved for Phase 6 image storage. Published ports bind to loopback.

## Run independently

Use Node.js 22.12+ or 24 LTS with npm, JDK 21+ with `JAVA_HOME` set, and Python 3.11. Start each block in a separate PowerShell terminal at the repository root.

### Frontend

```powershell
cd frontend
npm ci
npm run dev
```

Use `npm run build` for type checking and a production build. Routes: `/`, `/login`, `/register`, `/citizen`, `/assistant`, and `/admin`. Configure `VITE_API_BASE_URL=http://localhost:8080/api/v1` in `frontend/.env`. All `VITE_` values are public; never put secrets there.

### Backend

```powershell
docker compose up -d --build --wait postgres
cd backend
.\mvnw.cmd test
.\mvnw.cmd -Ppostgres-it verify
$env:SPRING_PROFILES_ACTIVE="dev"
.\mvnw.cmd spring-boot:run
```

If Docker Postgres uses port `55432`, set `$env:DB_PORT="55432"` before running `verify` or `spring-boot:run`. On macOS/Linux use `sh mvnw` instead of `.\mvnw.cmd`. Set [backend overrides](backend/.env.example) in the shell or IDE; Spring does not automatically load `.env` files. See [backend architecture](docs/architecture/backend-foundation.md), [authentication API](docs/api/authentication.md), [master-data API](docs/api/master-data.md), [complaints API](docs/api/complaints.md), and [database setup](docs/database/backend-foundation.md).

### AI service

```powershell
cd ai-service
uv venv --python 3.11 .venv311
uv pip install --python .venv311/Scripts/python.exe -r requirements.txt
.\.venv311\Scripts\python.exe -m app.main
```

Copy [AI settings](ai-service/.env.example) to `ai-service/.env` for local overrides. `AI_SERVICE_PORT` defaults to `8000`. The optional [ML requirements](ai-service/requirements-ml.txt) are not needed for startup.

## PostgreSQL, MinIO, and secrets

1. Configure standalone PostgreSQL connection variables: `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USERNAME`, and `DB_PASSWORD` (plus optional `DB_URL_PARAMS`, e.g. `?sslmode=require` for TLS in production).
2. Ensure both `postgis` and `pgvector` extensions are installed on the PostgreSQL server. The [initial migration](backend/src/main/resources/db/migration/V1__enable_postgis_and_pgvector.sql) enables both if not already present.
3. For migrating any existing Supabase PostgreSQL data without touching the source database, follow the [Supabase-to-PostgreSQL migration plan](docs/database/supabase-to-postgres-migration.md).
4. For deployment, use `prod` without `dev` or `test`. Provide PostgreSQL variables, `AI_SERVICE_URL`, explicit `CORS_ALLOWED_ORIGINS` (if cross-origin), `JWT_SECRET` (Base64-encoded, ≥ 32 random bytes), and `JWT_ISSUER` (HTTPS). JPA validates rather than creates tables (`ddl-auto: validate`).
5. MinIO configuration (`MINIO_ENDPOINT`, `MINIO_ACCESS_KEY`, `MINIO_SECRET_KEY`, `MINIO_BUCKET`) is reserved for Phase 6 private object storage and passed only to Spring. `GEMINI_API_KEY`, `GEMINI_MODEL`, and `EMBEDDING_MODEL` belong only to FastAPI. Keep real credentials in ignored `.env` files or a secret manager.

## Smoke checks

| URL | Expected |
| --- | --- |
| http://localhost:5173/ | UrbanLens-AI landing page |
| http://localhost:8080/api/health | `{"success":true,"data":"UP","error":null}` |
| http://localhost:8080/actuator/health | `{"status":"UP"}` when PostgreSQL is reachable |
| http://localhost:8000/health and http://localhost:8000/api/v1/health | `{"status":"UP"}` |
| http://localhost:9001/ | MinIO Console (when running Compose; Phase 6 storage not yet active) |

## Team workflow

Branch from `main`, keep changes scoped to a feature, and add tests with behavior. Update environment examples and docs for configuration changes. Never edit an applied Flyway migration; add a new version instead.
