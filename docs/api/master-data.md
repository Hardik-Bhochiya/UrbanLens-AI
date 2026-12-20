# Municipality, Department, and Category Management API

Admin master-data routes live under `/api/v1/admin` and require a valid bearer JWT whose live database account holds `ADMIN` in the token's municipality (`mid`). All operations are strictly scoped to the caller's municipality. No `DELETE` endpoints exist for master-data records; use activation/deactivation status endpoints to preserve historical references.

All responses use the standard [API envelope](backend-foundation.md): `{"success":true,"data":...,"error":null}`. Paginated endpoints return:

```json
{
  "items": [],
  "page": 0,
  "size": 20,
  "totalElements": 0,
  "totalPages": 0,
  "hasNext": false
}
```

Pagination query parameters: `page` (`>= 0`, default `0`), `size` (`1..100`, default `20`).

Machine codes must match `^[a-z0-9][a-z0-9_-]{0,62}$`. Unknown JSON fields are rejected with `400 MALFORMED_REQUEST`.

## Endpoints

### Municipality and wards (ADMIN only)

| Method & Path | Purpose | Query / Body | Success |
| --- | --- | --- | --- |
| `GET /api/v1/admin/municipality` | Read caller's municipality details including `boundaryWkt` | — | `200` |
| `PATCH /api/v1/admin/municipality` | Update municipality `name` and/or `boundaryWkt` (must cover all active wards) | `{name?, boundaryWkt?}` | `200` |
| `GET /api/v1/admin/wards` | List wards in caller's municipality | `active?`, `page`, `size` | `200` |
| `GET /api/v1/admin/wards/{id}` | Read single ward | — | `200` |
| `POST /api/v1/admin/wards` | Create ward (validates MultiPolygon SRID 4326 and containment in municipality) | `{code, name, boundaryWkt}` | `201` |
| `PATCH /api/v1/admin/wards/{id}` | Update ward `name` and/or `boundaryWkt` | `{name?, boundaryWkt?}` | `200` |
| `PATCH /api/v1/admin/wards/{id}/status` | Activate or deactivate ward (reactivation re-verifies boundary containment) | `{active}` | `200` |

### Departments and officer memberships (ADMIN only)

| Method & Path | Purpose | Query / Body | Success |
| --- | --- | --- | --- |
| `GET /api/v1/admin/departments` | List departments | `active?`, `page`, `size` | `200` |
| `GET /api/v1/admin/departments/default-triage` | Read active default triage department (`404` if none configured) | — | `200` |
| `GET /api/v1/admin/departments/{id}` | Read single department | — | `200` |
| `POST /api/v1/admin/departments` | Create department (no hardcoded enums) | `{code, name}` | `201` |
| `PATCH /api/v1/admin/departments/{id}` | Rename department | `{name}` | `200` |
| `PATCH /api/v1/admin/departments/{id}/status` | Activate/deactivate department (deactivating clears `defaultTriage`) | `{active}` | `200` |
| `PUT /api/v1/admin/departments/{id}/default-triage` | Set active department as the municipality's sole default triage department | — | `200` |
| `GET /api/v1/admin/departments/{departmentId}/members` | List department members | `active?`, `page`, `size` | `200` |
| `POST /api/v1/admin/departments/{departmentId}/members` | Add active `OFFICER` user to active department | `{userId}` | `201` |
| `PATCH /api/v1/admin/departments/{departmentId}/members/{memberId}/status` | Activate/deactivate department membership | `{active}` | `200` |

### Complaint categories and routing (ADMIN only)

| Method & Path | Purpose | Query / Body | Success |
| --- | --- | --- | --- |
| `GET /api/v1/admin/categories` | List categories | `active?`, `page`, `size` | `200` |
| `GET /api/v1/admin/categories/{id}` | Read single category | — | `200` |
| `POST /api/v1/admin/categories` | Create category (data-driven, no enums) | `{code, name, description?}` | `201` |
| `PATCH /api/v1/admin/categories/{id}` | Update category `name` and `description` | `{name, description?}` | `200` |
| `PATCH /api/v1/admin/categories/{id}/status` | Activate or deactivate category | `{active}` | `200` |
| `GET /api/v1/admin/category-departments` | List category-to-department mappings | `categoryId?`, `active?`, `page`, `size` | `200` |
| `GET /api/v1/admin/category-departments/resolve` | Preview routing department for a category (or fallback to default triage) | `categoryId?` | `200` |
| `GET /api/v1/admin/category-departments/{id}` | Read single mapping | — | `200` |
| `POST /api/v1/admin/category-departments` | Create mapping; setting `primary: true` demotes prior active primary atomically | `{categoryId, departmentId, primary}` | `201` |
| `PATCH /api/v1/admin/category-departments/{id}` | Promote/demote `primary` flag | `{primary}` | `200` |
| `PATCH /api/v1/admin/category-departments/{id}/status` | Activate/deactivate mapping | `{active}` | `200` |

### Audit log (ADMIN only)

| Method & Path | Purpose | Query | Success |
| --- | --- | --- | --- |
| `GET /api/v1/admin/audit-events` | List append-only administrative audit events (newest first) | `targetType?`, `targetId?`, `page`, `size` | `200` |

Every administrative mutation records an `audit_events` row containing `municipality_id`, `actor_user_id`, `event_type`, `target_type`, `target_id`, `correlation_id`, and `created_at` in the same transaction.

### Citizen & public read-only category endpoints

| Method & Path | Auth | Purpose | Success |
| --- | --- | --- | --- |
| `GET /api/v1/categories` | Authenticated (any active role) | List active categories in the caller's municipality | `200` |
| `GET /api/v1/categories/{id}` | Authenticated (any active role) | Read a single active category in the caller's municipality | `200` |
| `GET /api/v1/municipalities/{municipalityCode}/categories` | Public | List active categories for an active municipality | `200` |

Public and citizen responses return only `{id, code, name, description}` and never expose internal routing, department, or version fields.

## Representative error codes

| HTTP | Code | Meaning |
| --- | --- | --- |
| `400` | `VALIDATION_FAILED` | Invalid code pattern, blank text, invalid pagination bounds, or missing fields |
| `400` | `MALFORMED_REQUEST` | Invalid JSON or unexpected extra JSON field |
| `400` | `INVALID_GEOMETRY` | Malformed WKT, non-MultiPolygon, invalid polygon, out-of-bounds coords, or ward outside municipality |
| `401` | `AUTHENTICATION_REQUIRED` | Missing/invalid/expired/revoked bearer token |
| `403` | `ACCESS_DENIED` | Insufficient role or disallowed HTTP method (including `DELETE`) |
| `404` | `NOT_FOUND` | Resource missing or outside caller's municipality |
| `409` | `CONFLICT` | Duplicate code/membership/mapping, non-officer membership attempt, or optimistic lock conflict |
| `409` | `INACTIVE_REFERENCE` | Attempt to route to or assign an inactive category, department, or user |

## Examples

Create a category:

```http
POST /api/v1/admin/categories
Authorization: Bearer <adminAccessToken>
Content-Type: application/json

{"code":"fallen_trees","name":"Fallen trees","description":"Trees blocking roads or footpaths."}
```

Create a primary category-to-department route:

```http
POST /api/v1/admin/category-departments
Authorization: Bearer <adminAccessToken>
Content-Type: application/json

{"categoryId":"<category-uuid>","departmentId":"<department-uuid>","primary":true}
```

Preview routing (returns `fallbackToDefaultTriage: true` when unmapped or `categoryId` is omitted):

```http
GET /api/v1/admin/category-departments/resolve?categoryId=<category-uuid>
Authorization: Bearer <adminAccessToken>
```

Citizen active category listing:

```http
GET /api/v1/categories?page=0&size=20
Authorization: Bearer <citizenAccessToken>
```

## Development seed data

When the `dev` profile is active (`spring.flyway.locations: classpath:db/migration,classpath:db/dev-seed`), repeatable migration `R__seed_demo_master_data.sql` idempotently seeds:

- Municipality: `pilot` (`Pilot Municipality`) with wards `ward-1` and `ward-2`
- Departments: `roads`, `sanitation`, `water`, `drainage`, `streetlights`, `public_infra`, and `triage` (`is_default_triage = true`)
- Categories: `road_damage`, `garbage_sanitation`, `water_supply`, `drainage`, `streetlights`, `public_infrastructure`, and `other_civic_issues`
- Primary category-to-department mappings for each seeded category

This seed script is excluded from the production profile.
