# UrbanLens-AI

UrbanLens-AI is a civic assistance and complaint management platform in initial development. This repository contains a navigable UI preview, a Spring API with account registration and municipal authorization, and an internal AI service. Complaint processing, dashboards, storage operations and model inference are not implemented.

## Architecture

```text
Browser (React) ── REST /api ──> Spring Boot ── internal REST ──> FastAPI
                                     │
                                     └── Supabase PostgreSQL + Storage
```

Spring Boot is a modular monolith organized by feature. It owns authorization, business rules, persistence and all future complaint state changes. FastAPI will provide suggestions and analysis; it must not authorize changes or write complaint state. The browser only talks to Spring. API liveness does not call downstream services; aggregate Actuator health checks PostgreSQL but not FastAPI.

| Directory | Contents |
| --- | --- |
| [frontend](frontend/) | React, TypeScript, Vite, Tailwind CSS 4 via its Vite plugin, React Router and Axios |
| [backend](backend/) | Java 21, Maven, Spring Boot Web, Security, Validation, JPA, PostgreSQL, Flyway, Actuator |
| [ai-service](ai-service/) | Python 3.11, FastAPI, Uvicorn, Pydantic Settings, LangChain, LangGraph, Gemini adapter; optional YOLO, PyTorch, OpenCV and Sentence Transformers |
| [docs](docs/) | Requirements, architecture, database, API, evaluation and testing notes |
| [infrastructure/docker](infrastructure/docker/), [scripts](scripts/), [.github/workflows](.github/workflows/) | Reserved for shared infrastructure, developer scripts and CI |

## Quick start with Docker Compose

Install Git and Docker with Compose v2. Run from the repository root with Docker running:

```sh
docker compose config --quiet
docker compose up --build
# Stop and remove the development containers:
docker compose down
```

Open http://localhost:5173. No credentials are needed for the preview. To override defaults, copy [.env.example](.env.example) to .env in the root. Compose passes each service only its own variables. Spring connects to PostgreSQL and uses http://ai-service:8000 for the AI service on the Compose network; startup does not require FastAPI to be running. Published ports bind to loopback. If changing SERVER_PORT, change VITE_API_BASE_URL to match.

## Run independently

Use Node.js 22.12+ or 24 LTS with npm, JDK 21 with JAVA_HOME set, and Python 3.11. The Maven wrapper downloads Maven on first use. Start each block in a separate PowerShell terminal at the repository root.

### Frontend

```powershell
cd frontend
npm ci
npm run dev
```

Use `npm run build` for type checking and a production build. Routes: /, /login, /register, /citizen, /assistant and /admin. The optional [frontend settings](frontend/.env.example) go in frontend/.env. All VITE_ values are public; never put secrets there.

### Backend

```powershell
docker compose up -d --build --wait postgres
cd backend
.\mvnw.cmd test
.\mvnw.cmd -Ppostgres-it verify
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev"
```

On macOS/Linux use `sh mvnw` instead of `.\mvnw.cmd`. Set [backend overrides](backend/.env.example) in the shell or IDE; Spring does not automatically load .env files. The `test` profile does not require PostgreSQL; `postgres-it` runs startup, schema and authentication tests against a dedicated development database. See the [backend architecture](docs/architecture/backend-foundation.md), [authentication API](docs/api/authentication.md), and [database setup](docs/database/backend-foundation.md).

### AI service

```powershell
cd ai-service
uv venv --python 3.11 .venv311
uv pip install --python .venv311/Scripts/python.exe -r requirements.txt
.\.venv311\Scripts\python.exe -m app.main
```

Alternatively use Python 3.11 with `python -m venv .venv311`, activate it and run `python -m pip install -r requirements.txt` then `python -m app.main`. On Unix the interpreter is at .venv311/bin/python. Copy [AI settings](ai-service/.env.example) to ai-service/.env for local overrides. AI_SERVICE_PORT defaults to 8000. Set AI_SERVICE_URL in Spring if you change it. The optional [ML requirements](ai-service/requirements-ml.txt) include the core packages and are not needed for startup. No weights are downloaded and no LLM is called.

## Supabase and secrets

1. Create a Supabase project. From Connect, choose a direct or session pooler connection compatible with your network. Set DATABASE_URL to a JDBC URL such as `jdbc:postgresql://HOST:5432/postgres?sslmode=require`. Set DATABASE_USERNAME and DATABASE_PASSWORD separately. Use verified TLS and a trusted CA for production.
2. Provision PostGIS and vector for managed PostgreSQL, and set DATABASE_SCHEMA to a dedicated, empty application schema for Flyway. The [initial migration](backend/src/main/resources/db/migration/V1__enable_postgis_and_pgvector.sql) enables either extension if it is not already present.
3. For deployment, use `prod` without `dev` or `test`. Provide database settings and AI_SERVICE_URL; set explicit CORS origins if the browser is on a separate origin. JPA validates rather than creates tables. Keep the AI service private. Compose is for development only.
4. Set JWT_SECRET to a Base64-encoded key of at least 32 random bytes in production and set JWT_ISSUER to the deployment's HTTPS issuer identifier. For future uploads supply SUPABASE_URL, SUPABASE_STORAGE_BUCKET and SUPABASE_SERVICE_ROLE_KEY only to Spring. GEMINI_API_KEY, GEMINI_MODEL and EMBEDDING_MODEL belong only to FastAPI. Keep real values in ignored environment files or a secret manager.

## Smoke checks

| URL | Expected |
| --- | --- |
| http://localhost:5173/ | UrbanLens-AI landing page |
| http://localhost:8080/api/health | `{"success":true,"data":"UP","error":null}` |
| http://localhost:8080/actuator/health | `{"status":"UP"}` when PostgreSQL is reachable |
| http://localhost:8000/health and http://localhost:8000/api/v1/health | `{"status":"UP"}` |

## Team workflow

Branch from main, keep changes scoped to a feature, and add tests with behavior. Create controller, service, repository, entity and DTO packages only when needed. Update the environment examples and docs for configuration changes. Run the frontend build, backend tests, Compose validation and affected smoke checks before opening a pull request. Review the diff for secrets, data and model artifacts. Never edit an applied migration; add a new version instead.

