<div align="center">

# UrbanLens-AI

**AI-assisted civic issue reporting and resolution for citizens and municipal officers.**

![Status](https://img.shields.io/badge/status-early%20development-orange)
![Scope](https://img.shields.io/badge/scope-MVP%20(P0)-blue)
![Frontend](https://img.shields.io/badge/frontend-React%20%2B%20TypeScript-61DAFB?logo=react&logoColor=white)
![Backend](https://img.shields.io/badge/backend-Spring%20Boot%20(Java%2021)-6DB33F?logo=springboot&logoColor=white)
![AI](https://img.shields.io/badge/AI-FastAPI%20%7C%20LangGraph%20%7C%20YOLO-009688?logo=fastapi&logoColor=white)
![Database](https://img.shields.io/badge/database-Supabase%20%7C%20PostGIS-3FCF8E?logo=supabase&logoColor=white)

[Features](#key-features) · [Architecture](#architecture) · [Getting started](#getting-started) · [API](#api-overview) · [Roadmap](#roadmap) · [Contributing](#contributing)

</div>

---

UrbanLens-AI lets citizens report civic problems (potholes, garbage, water shortage, drainage, streetlights and more) and helps municipal officers review, prioritize, assign and resolve them. It turns incomplete descriptions and optional photos into structured reports, checks location and evidence consistency, finds related incidents, and answers civic questions from an approved knowledge base.

> [!WARNING]
> **Project status: early development (proposed scope v1.0).**
> The current baseline is a React preview, a Spring Boot API that exposes only health checks, and a private FastAPI health service. Authentication, persistence, reporting and AI inference are **not implemented yet**. This README describes the planned system. Features are marked as planned until they are built and tested.

---

## Table of contents

1. [Key features](#key-features)
2. [Design principles](#design-principles)
3. [Architecture](#architecture)
4. [Tech stack](#tech-stack)
5. [Repository structure](#repository-structure)
6. [Getting started](#getting-started)
7. [Configuration](#configuration)
8. [User roles](#user-roles)
9. [Complaint lifecycle](#complaint-lifecycle)
10. [Priority engine](#priority-engine)
11. [API overview](#api-overview)
12. [Data model](#data-model)
13. [AI components](#ai-components)
14. [Security and privacy](#security-and-privacy)
15. [Testing](#testing)
16. [Roadmap](#roadmap)
17. [Team and workflow](#team-and-workflow)
18. [Contributing](#contributing)
19. [Known limitations](#known-limitations)
20. [License](#license)

---

## Key features

The MVP (P0) targets 15 functional requirements, each implemented thinly but demonstrably.

| ID | Feature | Summary |
|---|---|---|
| FR01 | Authentication | Citizen sign-up and login; citizen, officer, field worker and admin roles. Officers and workers are created by admins. |
| FR02 | Manual reporting | Category, description, location and optional photo, with edit and explicit submit. |
| FR03 | Complaint assistant | Conversational reporting that asks for missing details, builds a draft and requires confirmation. |
| FR04 | Vision analysis | Road-damage detection (class, boxes, confidence, model version) and image quality checks. |
| FR05 | Location checks | Consented GPS, editable map pin, reverse geocoding, pilot-boundary and distance checks. |
| FR06 | Evidence credibility | File validation, EXIF and timestamp checks, image hash and relevance, stored as reason codes. |
| FR07 | Duplicate detection | Nearby active incidents of related category; officer decides whether to link. |
| FR08 | Priority engine | Configurable 100-point score with visible factors and audited overrides. |
| FR09 | Department routing | Category and jurisdiction mapped to departments; uncertain cases go to triage. |
| FR10 | RAG civic assistant | Cited answers from approved, municipality-scoped documents; abstains when evidence is weak. |
| FR11 | Citizen portal | Own complaint history, live status, linked incident updates and feedback. |
| FR12 | Authority portal | Review queues, evidence, filters, map and analytics. |
| FR13 | Resolution workflow | Assign, progress, resolve, close or reopen, with blocked invalid transitions and full audit history. |
| FR14 | Administration | Manage users, categories, departments, boundaries, priority settings and knowledge sources. |
| FR15 | Reliability and security | Private storage, validation, idempotent submission, fallbacks and tests. |

Priorities beyond P0:

- **P1:** richer similarity, multilingual assistance, external notifications, hotspot heatmaps, a second model.
- **P2:** voice, predictive maintenance, synthetic-image detection, government integration.

---

## Design principles

- **Spring Boot owns decisions.** All authorization, database transactions, priority and status changes happen in the backend. The AI service analyses and proposes only.
- **Manual reporting always works.** Citizens can report without AI. Model or Gemini downtime never blocks a complaint.
- **Evidence checks are risk indicators, not proof.** Nothing is rejected or merged automatically by AI. Officers review and decide.
- **Nothing is created without confirmation.** Chat drafts become complaints only through an explicit, ownership-checked confirmation.
- **Evidence and urgency are independent.** Detection confidence, evidence reason codes and priority score are stored separately.
- **Not an emergency service.** Reports of immediate danger go to urgent human review, but the platform is not emergency dispatch.

> [!IMPORTANT]
> UrbanLens-AI is not an emergency dispatch service. In an emergency, contact your local emergency number.

---

## Architecture

```mermaid
flowchart LR
    U[Citizen / Officer / Admin] --> FE[React + TypeScript<br/>Vite frontend]
    FE -->|REST /api| BE[Spring Boot 21<br/>Business API]
    BE -->|private, internal auth| AI[FastAPI<br/>Gemini, LangGraph, YOLO, RAG]
    BE --> DB[(Supabase PostgreSQL<br/>PostGIS, pgvector)]
    BE --> ST[(Private Storage<br/>evidence images)]
    BE --> GEO[Maps geocoding]
```

- The browser talks only to Spring Boot. It never calls the AI service or writes to Supabase directly.
- Spring Boot validates sessions, runs authorized reads and passes results to the next AI step.
- FastAPI returns structured analysis, draft fields and suggested read operations. It cannot submit complaints, change priority, assign workers or write operational tables.

---

## Tech stack

| Layer | Technology |
|---|---|
| Frontend | React, TypeScript, Vite, Google Maps (browser) |
| Backend | Java 21, Spring Boot, Spring Security (JWT), Flyway |
| AI service | Python 3.11, FastAPI, LangGraph, Gemini, YOLO, embeddings |
| Database | Supabase PostgreSQL with PostGIS, JSONB and pgvector |
| Storage | Supabase private buckets (signed URLs) |
| Tooling | Docker Compose, GitHub Actions |

---

## Repository structure

The top-level layout is fixed; deeper folders are proposed and added as features are built.

```
UrbanLens-AI/
├── frontend/             React UI and browser integrations
├── backend/              Spring Boot business application
├── ai-service/           FastAPI ML and GenAI service
├── docs/                 Requirements, architecture, API, tests
├── infrastructure/docker/  Shared deployment configuration
├── scripts/              Setup, checks and development helpers
├── .github/workflows/    CI for builds and tests
├── compose.yaml          Development orchestration
├── .env.example          Documented non-secret settings
└── README.md
```

<details>
<summary><b>frontend/src (proposed)</b></summary>

```
frontend/src/
├── app/            router.tsx, providers.tsx
├── components/     Shared UI, forms, maps, layout
├── features/
│   ├── auth/       LoginForm, RegisterForm, authApi, session
│   ├── complaints/ ComplaintForm, ComplaintDetail, evidence UI
│   ├── assistant/  ChatPanel, DraftPreview, assistantApi
│   ├── map/        LocationPicker, IncidentMap, map utilities
│   ├── citizen/    MyComplaints, history and feedback
│   ├── authority/  Queue, IncidentDetail, assignment, analytics
│   └── admin/      Category, department and account management
├── lib/            apiClient.ts, shared types, error mapping
└── main.tsx        Existing app entry (preserve)
```
</details>

<details>
<summary><b>backend/src/main/java (proposed)</b></summary>

Use the existing base package; do not rename it or add duplicate entry points.

```
config/        SecurityConfig, CORS, properties
common/        ApiResponse, exceptions, error handler
auth/          AuthController, AuthService, token support
user/          User, UserRepository, ProfileService
complaint/     Controller, Service, entity, repository, dto/
incident/      IncidentService, DuplicateCandidateService
location/      GeocodingClient, JurisdictionService, SpatialQueryRepository
evidence/      EvidenceController, EvidenceService, StorageClient, ImageHashService
priority/      PriorityService, PriorityPolicy
department/    Department, DepartmentRoutingService
workflow/      AssignmentService, StatusTransitionService
assistant/     AssistantController, AssistantSessionService, DraftConfirmationService
integration/ai/  AiClient, DTOs, timeouts
knowledge/     DocumentApprovalService, source metadata
analytics/     DashboardController, AnalyticsService
admin/         AdminController, ConfigService
audit/         AuditEvent, AuditService
```

Migrations live in `backend/src/main/resources/db/migration/` (Flyway).
</details>

<details>
<summary><b>ai-service (proposed)</b></summary>

```
ai-service/
├── app/
│   ├── main.py            App and router registration (existing)
│   ├── core/              Settings, logging, shared errors
│   ├── api/v1/            health, analysis, assistant, knowledge, similarity
│   ├── schemas/           Pydantic request/response models
│   ├── agents/            graph.py, state.py, nodes/, tools/, prompts/
│   ├── vision/            detector.py, preprocessing.py, relevance.py
│   ├── embeddings/        Text and optional image embeddings
│   ├── rag/               ingest.py, retrieve.py, generate.py
│   └── providers/         Gemini adapter and model config
├── training/road_damage/  Dataset config, training, evaluation
├── artifacts/             Local weights (ignored by Git)
├── tests/                 API, graph, RAG and vision regression
├── requirements.txt       Core runtime dependencies
└── requirements-ml.txt    Optional ML dependencies
```
</details>

---

## Getting started

> [!NOTE]
> The commands below are the **intended** workflow. Confirm exact scripts and ports against the repository as each service is built.

### Prerequisites

- Node.js (LTS) and npm
- Java 21 and a Maven or Gradle wrapper (as used by the repo)
- Python 3.11
- Docker and Docker Compose
- A Supabase project (PostgreSQL with PostGIS, pgvector available)
- Google Maps and Gemini API keys (for the features that use them)

### 1. Clone and configure

```bash
git clone <repository-url>
cd UrbanLens-AI
cp .env.example .env     # then fill in your own values; never commit .env
```

### 2. Run with Docker Compose

```bash
docker compose up --build
```

### 3. Or run each service locally

```bash
# Frontend
cd frontend
npm install
npm run dev

# Backend
cd backend
./mvnw spring-boot:run        # or ./gradlew bootRun, depending on the build tool

# AI service
cd ai-service
python -m venv .venv && source .venv/bin/activate
pip install -r requirements.txt
# pip install -r requirements-ml.txt   # only when working on vision/ML
uvicorn app.main:app --reload
```

### 4. Verify

- Frontend preview loads in the browser.
- Backend health endpoint responds.
- AI service health endpoint responds (private; reachable only by the backend in deployment).

Model inference is **not required** to start the preview.

---

## Configuration

Only public values may use the `VITE_` prefix in the frontend. Everything else stays server-side.

| Variable (examples) | Used by | Notes |
|---|---|---|
| `VITE_API_BASE_URL` | frontend | Public backend URL |
| `VITE_GOOGLE_MAPS_BROWSER_KEY` | frontend | Restrict by referrer |
| `SPRING_DATASOURCE_URL` | backend | Supabase PostgreSQL connection |
| `JWT_SECRET` | backend | Server-side only |
| `SUPABASE_SERVICE_KEY` | backend | Server-side only; never exposed to browser |
| `GOOGLE_GEOCODING_KEY` | backend | Server-side geocoding |
| `AI_SERVICE_URL`, `AI_SERVICE_TOKEN` | backend | Internal service authentication |
| `GEMINI_API_KEY` | ai-service | Server-side only |
| `MODEL_WEIGHTS_PATH` | ai-service | Local weights, not in Git |

Variable names above are examples; the authoritative list is `.env.example`.

---

## User roles

| Role | Capabilities |
|---|---|
| Citizen | Register, report, track and give feedback on **own** complaints only |
| Field worker | View and update **assigned** work only |
| Officer | Review queues, evidence, duplicates; assign, change status, override priority with reason |
| Admin | Provision officers and workers; manage categories, departments, boundaries, priority settings and knowledge sources |

---

## Complaint lifecycle

```
DRAFT → SUBMITTED → UNDER_REVIEW → ASSIGNED → IN_PROGRESS → RESOLVED → CLOSED
```

- `REJECTED` requires a review reason.
- `REOPENED` returns a resolved or closed issue to authorized review and records the prior resolution.
- Invalid transitions are blocked, and every transition and override is written to audit history.
- A **complaint** belongs to a citizen. An **incident** represents the real-world issue, and many complaints can reference one incident. Linking happens only through authorized workflow.

### Typical flows

| Scenario | Flow |
|---|---|
| Pothole photo | Extract description → optional vision and image checks → pick location → duplicate candidates → draft → citizen confirms → Spring creates complaint and incident → officer review |
| Text-only water shortage | Ask duration, area, impact → location → draft → confirm → create (vision skipped; manual form works if AI is down) |
| Civic information question | Knowledge workflow → retrieve verified sources → cited answer or abstain (no complaint created) |
| Status inquiry | Verify user → Spring fetches authorized status → assistant summarizes real data (RAG is never used to guess live status) |
| Suspicious or duplicate evidence | Record reason codes and possible match → ask clarification or send to officer (no automatic rejection or merge) |

---

## Priority engine

Initial configurable 100-point scale (demonstration weights that need municipal validation):

| Factor | Points |
|---|---|
| Public safety | 35 |
| Visible or reported severity | 25 |
| Affected people | 15 |
| Location sensitivity | 10 |
| Age unresolved | 10 |
| Corroboration | 5 |

| Band | Score |
|---|---|
| Low | 0 to 34 |
| Medium | 35 to 64 |
| High | 65 to 84 |
| Critical | 85 to 100 |

Unknown inputs remain explicitly unknown and trigger review instead of invented values. Officers see the contributing factors and any missing information, and overrides record the reason, actor and time.

---

## API overview

Public endpoints are served by Spring Boot under `/api` (proposed; the OpenAPI contract goes in `docs/` before implementation).

| Area | Endpoints |
|---|---|
| Auth | `POST /api/auth/register`, `POST /api/auth/login` |
| Reference | `GET /api/categories`, `GET /api/departments` |
| Evidence | `POST /api/evidence`, `GET /api/evidence/{id}/url` |
| Complaints | `POST /api/complaints` (idempotent), `GET /api/complaints/me`, `GET /api/complaints/{id}`, `POST /api/complaints/{id}/feedback` |
| Assistant | `POST /api/assistant/sessions`, `POST /api/assistant/sessions/{id}/messages`, `POST /api/assistant/drafts/{id}/confirm` |
| Location | `POST /api/location/validate`, `GET /api/incidents/nearby` |
| Authority | `GET /api/authority/incidents`, `GET /api/authority/incidents/{id}`, `POST .../assign`, `POST .../status`, `POST .../review`, `GET /api/authority/analytics` |
| Admin | `GET/POST/PATCH /api/admin/...` |

Private AI endpoints (called by Spring Boot only):

| Endpoint | Returns |
|---|---|
| `POST /api/v1/vision/analyze` | Quality flags, detections, confidence, model version |
| `POST /api/v1/assistant/step` | Intent, reply, draft, requested read or tool, next state |
| `POST /api/v1/knowledge/query` | Cited answer or insufficient-evidence result |
| `POST /api/v1/similarity/text` | Versioned embeddings or candidate similarity |

Conventions: stable error codes and HTTP statuses, correlation IDs, defined timeouts and internal service authentication.

---

## Data model

Provisional entity groups (names are final only after the ER diagram is approved):

| Group | Tables |
|---|---|
| Identity | `users`, `roles`, `user_roles`, `departments`, `department_members` |
| Reference | `categories`, `category_departments`, `municipal_areas` |
| Reporting | `complaints`, `incidents` |
| Evidence | `complaint_images`, `ai_detections`, `evidence_checks` |
| Duplicates | `duplicate_candidates` |
| Operations | `assignments`, `status_history`, `priority_assessments`, `audit_events`, `feedback` |
| AI sessions | `conversations`, `messages`, `complaint_drafts`, `tool_runs` |
| Knowledge | `documents`, `document_chunks` |

Key rules:

- UUID identifiers, timestamps, foreign keys and uniqueness constraints (including submission idempotency).
- Locations use `geography(Point,4326)` with PostGIS spatial indexes; nearby searches use `ST_DWithin`.
- Embeddings are versioned alongside their source documents; the same embedding model is used for ingestion and retrieval.
- Knowledge retrieval is restricted by municipality and approval status.

**Migrations (Flyway):** V1 identity and reference, V2 complaints/incidents/evidence, V3 workflow/audit/priority, V4 conversation state and knowledge, V5 indexes and reviewed configuration data. Never edit an applied migration; add a new one.

---

## AI components

### Complaint assistant (LangGraph)

A supervisor graph classifies intent, asks for missing details, builds a structured draft and suggests **read-only** tool calls. Spring Boot executes authorized reads and stores session and draft state. The model never chooses arbitrary URLs, SQL, credentials or status transitions.

### Vision (YOLO)

- One road-damage model trained on **RDD2022** (check license and annotations first).
- Returns class, bounding boxes, confidence and model version.
- Training data and weights stay out of Git. Keep split manifests, class map, data license, training config, evaluation results and deployment instructions.
- Other categories rely on optional image analysis plus human review.

### RAG civic assistant

Approved, municipality-scoped documents are chunked, embedded and retrieved. Answers are grounded with citations; unsupported questions get an explicit "not enough information" response.

---

## Security and privacy

- Spring validates JWTs server-side and applies ownership, department and role checks on every request. User IDs sent by the browser are never trusted.
- Evidence buckets are private. Short-lived signed URLs are issued only after access checks.
- File type and size validation, safe decoding and input validation on all endpoints.
- Idempotent submission: a retried request creates at most one complaint.
- Server-side credentials for storage, geocoding and the database; restricted browser map keys.
- No secrets in logs. Redacted diagnostics for AI tool runs.
- Prompt-injection tests, a data retention policy and least-privilege access.
- Never commit secrets, datasets, model weights or real citizen images.

---

## Testing

| Area | Minimum evidence before demo |
|---|---|
| Functional | Text-only water report, pothole photo report, ambiguous issue, RAG question, tracking, duplicate review, assignment and resolution |
| Authorization | Citizens cannot access others' evidence or change status; field workers limited to assigned work; unconfirmed drafts never write |
| Reliability | Model or Gemini timeout does not block manual reporting; repeated confirmation yields one complaint; map failure allows manual pin |
| Vision | Held-out precision, recall, mAP50, mAP50-95 and latency; false positive and negative review; model and data versions |
| RAG and agent | Labeled questions and conversations; citation correctness, abstention, intent accuracy, tool validity |
| Monitoring | Dashboard counts reconcile with the database; priority overrides are audited |
| Privacy and security | Private uploads, file limits, access checks, no secrets in logs, prompt-injection tests |

Report metrics only after they have been measured.

---

## Roadmap

| Week | Delivery gate |
|---|---|
| 1 | Agree pilot, scope, package paths, schema and API contracts; spikes for Supabase/PostGIS, Maps, Gemini and local ML |
| 2 | End-to-end manual text-only complaint, authentication, private upload, baseline road model |
| 3 | Map pin, geocoding, vision API, GenAI draft and chat UI, citizen history |
| 4 | Confirmed AI reporting with fallback, duplicate candidates, officer review |
| 5 | Priority and routing, knowledge ingestion and RAG, assignment, monitoring dashboard |
| 6 | Deploy P0 MVP, security and regression testing, API, model and limits documentation |
| 7 to 8 | If capacity remains: similarity, language support or hotspots. Drop enhancements first if late |

---

## Team and workflow

| Member | Focus | Branches |
|---|---|---|
| Member 1: ML and RAG | Dataset, training, inference, embeddings, knowledge ingestion, evaluation | `feature/vision`, `feature/rag`, `feature/embeddings` |
| Member 2: GenAI and integration | LangGraph assistant, AI contracts, AiClient, priority and duplicate integration | `feature/assistant-graph`, `feature/assistant-api`, `feature/aiclient` |
| Member 3: Product and platform | Schema, auth, storage, workflow, geospatial queries, authority UI, deployment | `feature/auth`, `feature/complaints`, `feature/authority-ui` |

All members review schema and API contracts. Agree enums, input limits, timeouts, correlation IDs, internal service authentication and error contracts before branching.

---

## Contributing

```bash
git switch main
git pull --ff-only
git switch -c feature/<short-name>
# develop, test, commit
git push -u origin feature/<short-name>
```

1. Keep branch scope small.
2. Open a pull request and request review; merge into `main` only after checks pass.
3. Every feature PR includes tests, API changes, migrations if required, and updated docs.
4. `main` is protected. Do not rename the existing Java package or create duplicate application entry points.

### Documentation to maintain in `docs/`

`requirements.md`, `architecture.md`, `database.md`, `api-contract.md`, `evaluation.md`, `testing.md`

---

## Known limitations

- Pilot covers **one municipality**, with a simulated authority portal until real municipal cooperation is obtained.
- Only **one** road-damage model is planned for the MVP; other categories depend on text and human review.
- EXIF data can be absent or edited, and device GPS can be inaccurate or spoofed. A valid address does not prove a photo originated there.
- Priority weights are demonstration values and need municipal validation.
- P1 and P2 features must not be presented as complete unless tested.
- UrbanLens-AI is **not** an emergency dispatch service.

---

## License

No license has been chosen yet. Add a `LICENSE` file before accepting outside contributions. Also confirm the licenses of any datasets (such as RDD2022) and third-party models before redistribution.

---

## Acknowledgements and references

- [RDD2022 road-damage dataset](https://github.com/sekilab/RoadDamageDetector)
- [PostGIS `ST_DWithin`](https://postgis.net/docs/ST_DWithin.html)
- [Google Maps reverse geocoding](https://developers.google.com/maps/documentation/geocoding)
