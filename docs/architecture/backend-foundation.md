# Backend foundation

UrbanLens-AI is a Spring Boot modular monolith (`com.urbanlens`, Java 21, Maven). React sends requests to Spring, which owns authorization, business rules, PostgreSQL writes, complaint status, priority and assignments. A separate private FastAPI service will return analysis, embeddings and suggestions only. It must not receive operational database credentials or make complaint changes. The current Spring app makes no calls to FastAPI during startup or health checks. Future manual complaints must work without AI and accept text without evidence images in every category.

## Configuration

| Configuration | Purpose |
| --- | --- |
| [Base](../../backend/src/main/resources/application.yml) | Server port, PostgreSQL credentials from the environment, Flyway migrations, JPA schema validation, UTC JDBC timestamps, and no Open Session in View. Actuator exposes aggregate health only; request logs include a correlation ID. |
| [Development](../../backend/src/main/resources/application-dev.yml) | Uses the local PostgreSQL container, local browser origin and optional local FastAPI. Database and service values can be overridden. |
| [Testing](../../backend/src/main/resources/application-test.yml) | Disables DB/JPA/Flyway for isolated web tests; the separate `postgres-it` Maven profile runs its integration test under `dev` with real PostgreSQL and HTTP. |
| [Production](../../backend/src/main/resources/application-prod.yml) | Default when no profile is set. Requires a PostgreSQL JDBC connection and a private `AI_SERVICE_URL`. Browser cross-origin access is off unless exact origins are supplied. Never combine with `dev` or `test` in deployments. |
| [Maven](../../backend/pom.xml) | Web, Security, Validation, Data JPA, PostgreSQL, Flyway and Actuator support the backend. Spring Security Resource Server verifies bearer JWTs for FR01. The opt-in Failsafe profile verifies behavior against PostgreSQL. |
| [Environment examples](../../.env.example) | Compose reads the root file after copying it to `.env`; standalone Spring reads environment variables (see [backend example](../../backend/.env.example)), not dotenv files. Set real deployment credentials through the platform's secret settings. |

`GEMINI_API_KEY`, `GEMINI_MODEL` and `EMBEDDING_MODEL` are private FastAPI configuration, passed only to that service by Compose. They are not Spring properties and are not required to start Spring. The Spring `integration` package configures an internal RestClient with bounded connect and read timeouts and no startup requests. Spring uses its own JWT signing configuration for [FR01 authentication](../api/authentication.md); standalone PostgreSQL credentials are supplied via `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USERNAME`, and `DB_PASSWORD`, and private MinIO settings (`MINIO_ENDPOINT`, `MINIO_ACCESS_KEY`, `MINIO_SECRET_KEY`, `MINIO_BUCKET`) remain reserved for Phase 6.

## Feature packages

| Package | Responsibility |
| --- | --- |
| `auth` | Citizen registration, privileged officer provisioning, login, token issuance, rotation and revocation. |
| `user` | Future user accounts, profiles and municipal membership. |
| `municipality` | Jurisdiction and municipality settings: one pilot initially, with scoped records for expansion. |
| `department` | Municipal departments and their responsibilities. |
| `category` | Complaint taxonomy and category metadata. |
| `complaint` | Citizen submissions and status tracking. |
| `incident` | Shared civic problems that may group related complaints. |
| `evidence` | Optional evidence metadata and authorization for private object access. |
| `location` | Coordinates, geocoding and PostGIS operations. |
| `priority` | Server-owned priority policy. |
| `assignment` | Server-owned department and worker assignment. |
| `assistant` | Assistant conversations and citizen-confirmed report drafts. |
| `knowledge` | Civic reference data and vector-based retrieval. |
| `analytics` | Read-only operational reporting. |
| `audit` | Durable history of operational changes, separate from request logs. |
| `integration` | Outbound service clients, including the private FastAPI connection. |
| `common` | Shared API envelope, error codes, exception advice, correlation and API liveness. |
| `config` | Cross-cutting application infrastructure configuration. |
| `security` | Bearer JWT validation, authoritative municipal role resolution, method authorization and CORS. |

Add controllers, services, repositories, entities, DTOs and mappers within their owning feature as needed. Services own transactions and business rules; repositories provide bounded, indexed queries; controllers expose only DTOs. Future protected APIs must enforce both roles and ownership or municipal scope. Phase 1 contains no authentication, complaint entities or AI business logic.
