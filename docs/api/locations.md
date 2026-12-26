# Phase 7 — Google Maps Integration & PostGIS Geospatial Services (FR05)

UrbanLens-AI uses **standalone PostgreSQL with PostGIS** for all spatial validation, ward containment, meter-accurate distance calculations, and nearby queries, and **Google Maps Geocoding API** strictly as an optional server-side service with graceful fallback. Google Maps is never required to submit a complaint.

Duplicate detection is intentionally **not** implemented in Phase 7.

## API Keys & Restrictions

- **Backend key (`GOOGLE_MAPS_API_KEY`):** Private server-side environment variable passed **only** to Spring Boot (never exposed to React or returned in API responses). Restrict it in Google Cloud Console to **Geocoding API** only (and server IP restrictions in production).
- **Frontend key (`VITE_GOOGLE_MAPS_BROWSER_KEY`):** Separate browser key used only by the React frontend for the **Maps JavaScript API**. Restrict it strictly by **HTTP referrer** (e.g. `http://localhost:5173/*`, production domain) and API allowlist (**Maps JavaScript API** only). Never reuse the backend geocoding key in the frontend.
- **Compliance & storage:** Restricted Google Maps provider responses are **not** persistently cached in PostgreSQL. Only user-provided coordinates, optional accuracy, `locationSource`, and user-supplied `address` are stored in `complaints`. Responses derived from Google include `"attribution": "Map data © Google"`.

## Endpoints

All endpoints require a valid bearer JWT (`Authorization: Bearer <accessToken>`).

| Method & Path | Authorization | Purpose |
| --- | --- | --- |
| `POST /api/v1/locations/geocode` | Authenticated | Forward geocode an address (`{address}`) → coordinates, structured address, and jurisdiction check |
| `POST /api/v1/locations/reverse-geocode` | Authenticated | Reverse geocode (`{latitude, longitude}`) → structured address and jurisdiction check |
| `POST /api/v1/locations/validate` | Authenticated | Validate coordinates against municipality/ward boundaries and optional reference coordinate inconsistency |
| `GET /api/v1/municipalities/{id}/wards` | Authenticated (caller's municipality) | List active wards with WKT `MultiPolygon` boundaries (`ST_AsText`) |
| `GET /api/v1/locations/nearby` | `OFFICER` / `CMO` / `ADMIN` | Nearby non-draft complaints and incidents (`latitude`, `longitude`, `radiusMeters`, `limit`) via PostGIS `ST_DWithin` on `geography` |

## Frontend Map & Address Contracts

### Coordinate & source convention
- JSON requests and responses always use **`latitude` (`-90..90`)** and **`longitude` (`-180..180`)**.
- Internally, PostGIS uses **`ST_MakePoint(longitude, latitude)`** (X = longitude, Y = latitude) with SRID `4326`.
- `locationSource` enum values:
  - `BROWSER_GPS` — citizen-consented browser geolocation
  - `MANUAL_PIN` — manually placed/edited map pin (default)
  - `MANUAL_ADDRESS` — address fallback without GPS pin
  - `GEOCODED` — coordinates confirmed by user from forward geocoding
- User-reported coordinates on `complaints` are stored **separately** from photo EXIF coordinates on `complaint_images`. Neither EXIF nor browser GPS proves genuineness.

### Validate location request/response (`POST /api/v1/locations/validate`)

```json
{
  "latitude": 18.96,
  "longitude": 72.85,
  "accuracyMeters": 12.5,
  "locationSource": "BROWSER_GPS",
  "referenceLatitude": 18.961,
  "referenceLongitude": 72.851
}
```

```json
{
  "success": true,
  "data": {
    "latitude": 18.96,
    "longitude": 72.85,
    "accuracyMeters": 12.5,
    "locationSource": "BROWSER_GPS",
    "jurisdiction": {
      "withinMunicipality": true,
      "wardId": "...",
      "wardCode": "ward-1",
      "wardName": "Ward 1 - Central",
      "needsLocationReview": false,
      "reason": null
    },
    "consistencyCheck": {
      "checked": true,
      "inconsistent": false,
      "distanceMeters": 152.9,
      "thresholdMeters": 1000.0,
      "reason": null
    }
  },
  "error": null
}
```

### Graceful Google Maps fallback (`POST /api/v1/locations/geocode`)

When `GOOGLE_MAPS_API_KEY` is missing, times out, or hits quota (`OVER_QUERY_LIMIT` / HTTP `429`), the endpoint still returns `200 OK` with `available: false`, `manualFallbackAllowed: true`, and a safe `providerStatus` (`KEY_NOT_CONFIGURED`, `OVER_QUERY_LIMIT`, `PROVIDER_UNAVAILABLE`, etc.) so the frontend lets citizens keep their manual pin or address.

### Out-of-area complaints

Out-of-area complaints are **not** blocked on submission: they are persisted with `outOfArea: true` and `needsLocationReview: true` so authorized staff can review them.

## PostGIS Schema (`V2`, `V5`, `V7`)

- `municipalities.boundary`: `geometry(MultiPolygon, 4326)` with GiST index `ix_municipalities_boundary` (demo boundary in dev seed only — replace with verified official boundaries before production).
- `municipal_areas.boundary`: `geometry(MultiPolygon, 4326)` with GiST index `ix_municipal_areas_boundary`.
- `complaints.location`: `geography(Point, 4326)` with GiST index `ix_complaints_location`, plus `location_accuracy_meters`, `location_source`, `out_of_area`, and `needs_location_review` (added in `V7`).
- `incidents.location`: `geography(Point, 4326)` with GiST index `ix_incidents_location` (added in `V7`).

Spatial queries use `ST_Covers` for boundary/ward checks (including boundary edges) and `ST_DWithin` / `ST_Distance` on `geography` for meter-accurate distances.

## Configuration

| Environment variable | Default | Purpose |
| --- | --- | --- |
| `GOOGLE_MAPS_API_KEY` | *(empty)* | Private server-side Geocoding API key |
| `GOOGLE_MAPS_CONNECT_TIMEOUT` | `2s` | Geocoding connect timeout |
| `GOOGLE_MAPS_READ_TIMEOUT` | `4s` | Geocoding read timeout |
| `LOCATION_DEFAULT_RADIUS_METERS` | `500` | Default nearby search radius |
| `LOCATION_MAX_RADIUS_METERS` | `5000` | Hard maximum nearby search radius |
| `LOCATION_GPS_INCONSISTENCY_METERS` | `1000` | Advisory inconsistency threshold |
