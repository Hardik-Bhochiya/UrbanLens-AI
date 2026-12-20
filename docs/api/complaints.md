# FR02 — Manual Civic Complaint Reporting API

All complaint endpoints require a valid bearer JWT (`Authorization: Bearer <accessToken>`). The citizen identity and municipality scope are always derived from the authenticated `AuthPrincipal` (`sub` and `mid`), never from client-supplied fields. Unknown or protected JSON fields (`status`, `priority`, `departmentId`, `assignedDepartmentId`, `citizenId`, `userId`, `municipalityId`, `referenceNumber`) are rejected with `400 MALFORMED_REQUEST`.

Text-only complaints without images are supported in every category. Neither FastAPI, Gemini, nor any ML model is required to create or submit a complaint.

## Endpoints

| Method & Path | Purpose | Success |
| --- | --- | --- |
| `POST /api/v1/complaints/drafts` | Create a partial or complete complaint draft (status `DRAFT`, no reference number yet) | `201` |
| `PATCH /api/v1/complaints/drafts/{id}` | Edit an owned draft before explicit submission | `200` |
| `POST /api/v1/complaints/drafts/{id}/submit` | Validate and submit an owned draft (requires `Idempotency-Key` header or body `idempotencyKey`) | `201` (`200` on identical replay) |
| `POST /api/v1/complaints` | Directly create and submit a complaint (requires `categoryId`, `title`, `description`, `latitude`, `longitude`, and `Idempotency-Key` header or body `idempotencyKey`) | `201` (`200` on identical replay) |
| `GET /api/v1/complaints/me` | Paginated list of the caller's complaints (`status?`, `categoryId?`, `page=0`, `size=1..100`) | `200` |
| `GET /api/v1/complaints/{id}` | Read full detail of an owned complaint including status history and attached image IDs | `200` |

`DELETE`, `PUT`, and all unlisted HTTP methods on `/api/v1/complaints/**` return `403 ACCESS_DENIED`. Accessing another citizen's complaint or draft returns `404 NOT_FOUND`.

## Idempotency

Both `POST /api/v1/complaints` and `POST /api/v1/complaints/drafts/{id}/submit` require a UUID idempotency key supplied via the `Idempotency-Key` header or `idempotencyKey` JSON field (if both are supplied, they must match).

- PostgreSQL enforces `UNIQUE (citizen_id, idempotency_key)`.
- Each submission stores a 32-byte SHA-256 fingerprint of the canonical normalized payload (coordinates rounded to 6 decimals).
- **Identical replay:** returns `200 OK` with the original complaint `id`, `referenceNumber`, and state without creating a duplicate or re-running post-submission hooks.
- **Conflicting reuse:** reusing the same key with a different payload returns `409 IDEMPOTENCY_CONFLICT`.
- **Concurrent races:** if two identical submissions race on the unique constraint, the losing request recovers in a `REQUIRES_NEW` transaction and returns the winning complaint (`200 OK`), or `409 IDEMPOTENCY_CONFLICT` if the payloads differ.

## Reference numbers & status history

- Submitted complaints receive a sequential human-readable reference number from PostgreSQL sequence `complaint_reference_seq` in the format `UL-YYYY-NNNNNN` (for example `UL-2026-100001`).
- Drafts do not receive a reference number until explicitly submitted.
- Every state change writes an append-only row in `complaint_status_history`:
  - Direct submit: sequence `0`, `null -> SUBMITTED` (`citizen_submitted`)
  - Draft create: sequence `0`, `null -> DRAFT` (`draft_created`)
  - Draft submit: sequence `1`, `DRAFT -> SUBMITTED` (`citizen_submitted`)

## Examples

### Direct text-only water shortage complaint

```http
POST /api/v1/complaints
Authorization: Bearer <citizenAccessToken>
Idempotency-Key: 77777777-7777-7777-7777-777777777777
Content-Type: application/json

{
  "categoryId": "<water_supply category uuid>",
  "title": "Water shortage in Ward 1",
  "description": "No water supply in the residential lane since 6 AM.",
  "latitude": 18.96,
  "longitude": 72.85,
  "address": "Lane 4, Ward 1"
}
```

Response (`201 Created`):

```json
{
  "success": true,
  "data": {
    "id": "55555555-5555-5555-5555-555555555555",
    "referenceNumber": "UL-2026-100001",
    "municipalityId": "...",
    "citizenId": "...",
    "categoryId": "...",
    "categoryCode": "water_supply",
    "categoryName": "Water supply",
    "municipalAreaId": "...",
    "municipalAreaCode": "ward-1",
    "municipalAreaName": "Ward 1 - Central",
    "incidentId": null,
    "title": "Water shortage in Ward 1",
    "description": "No water supply in the residential lane since 6 AM.",
    "latitude": 18.96,
    "longitude": 72.85,
    "address": "Lane 4, Ward 1",
    "source": "MANUAL",
    "status": "SUBMITTED",
    "priority": "NORMAL",
    "idempotencyKey": "77777777-7777-7777-7777-777777777777",
    "imageIds": [],
    "statusHistory": [
      {
        "id": "...",
        "sequenceNo": 0,
        "oldStatus": null,
        "newStatus": "SUBMITTED",
        "changedByUserId": "...",
        "reasonCode": "citizen_submitted",
        "createdAt": "2026-12-20T05:30:00Z"
      }
    ],
    "submittedAt": "2026-12-20T05:30:00Z",
    "version": 0,
    "createdAt": "2026-12-20T05:30:00Z",
    "updatedAt": "2026-12-20T05:30:00Z"
  },
  "error": null
}
```

## Integration points

| Port | Default implementation | Future module |
| --- | --- | --- |
| `ComplaintLocationResolver` | `PostGisComplaintLocationResolver` (`ST_Covers` on municipality & active wards) | Geocoding & advanced geofencing |
| `ComplaintRoutingHook` | `DefaultComplaintRoutingHook` (resolves active primary route or default triage) | Assignment & department queue creation |
| `ComplaintAnalysisHook` | `NoOpComplaintAnalysisHook` | Async FastAPI/Gemini classification, duplicate & priority pipeline |
| `ComplaintEvidencePort` | `NoOpComplaintEvidencePort` | Private object-storage complaint image metadata |

## Error codes

| HTTP | Code | Meaning |
| --- | --- | --- |
| `400` | `VALIDATION_FAILED` | Missing required fields, blank text, invalid coordinates, missing/mismatched idempotency key, or invalid pagination |
| `400` | `MALFORMED_REQUEST` | Invalid JSON or forbidden/unknown field supplied |
| `400` | `LOCATION_OUT_OF_BOUNDS` | Reported coordinates fall outside the citizen's active municipality boundary |
| `401` | `AUTHENTICATION_REQUIRED` | Missing, invalid, expired, or revoked bearer token |
| `403` | `ACCESS_DENIED` | Disallowed HTTP method or unlisted path |
| `404` | `NOT_FOUND` | Complaint/draft/category not found or owned by another citizen/municipality |
| `409` | `IDEMPOTENCY_CONFLICT` | Same idempotency key reused with a different request payload |
| `409` | `INACTIVE_REFERENCE` | Selected category is deactivated |
| `409` | `INVALID_COMPLAINT_STATE` | Editing or re-submitting a non-draft complaint with a different key |
