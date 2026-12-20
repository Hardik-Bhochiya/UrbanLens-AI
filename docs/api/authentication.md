# FR01 — Authentication and authorization

Spring owns accounts and credentials. It validates email, normalizes it for lookup and uniqueness, and hashes passwords with BCrypt (cost 12). Passwords must have at least 12 characters and fit in 72 UTF-8 bytes. Registration immediately activates the account and grants only `CITIZEN` in the selected active municipality. There is no email verification flow in FR01. Login failures, inactive accounts and unauthorized municipality selections share the same `INVALID_CREDENTIALS` response.

## Roles and scope

| API role | Meaning | PostgreSQL role code |
| --- | --- | --- |
| `CITIZEN` | Citizen | `citizen` |
| `OFFICER` | Officer under the CMO | `department_officer` |
| `CMO` | Municipal Commissioner, Chief Officer, or CMO | `municipal_admin` |
| `ADMIN` | Municipal system administrator for the selected municipality | `admin` |

Only administrators can provision officers and change account status. The create request identifies a department, not a role or municipality; Spring ensures the department is active and belongs to the caller's municipality before writing anything. The status endpoint cannot manage the caller's account, another administrator, an account outside the caller's municipality, or a globally shared account with grants in another municipality. It returns 404 for such targets. Deactivation revokes existing sessions; reactivation requires a new login. A pending or disabled account cannot authenticate, and reactivating an account without a password does not create credentials.

The JWT identifies the account, municipality and session; it does not carry trusted role claims. Every authenticated request checks the current account, active municipality, grants and session in PostgreSQL. An officer grant authorizes within the municipality only while the user belongs to an active department there; the current profile exposes those department IDs for future resource checks. `/me` always uses the authenticated principal—not a client-supplied user ID. HTTP authorization and service-level `@PreAuthorize` checks are both enforced. No worker role is exposed or assigned by FR01. The legacy `field_worker` definition from V2 is unchanged and confers no access.

## Tokens, sessions and CSRF

- **Access token:** signed HS256 JWT, expires in at most 10 minutes. Spring Security validates the signature, expiration, issuer and audience. Send it as `Authorization: Bearer <accessToken>`. No HTTP session is created.
- **Refresh token:** opaque random value returned in the JSON body. PostgreSQL stores a digest, not the token. Each successful refresh consumes the previous token under a database lock and returns a replacement. Reuse of a consumed token revokes that entire session, including its issued access tokens. Serialize refresh requests on the client; if the reply to a rotation is lost, sign in again rather than retrying the consumed credential. A session expires no later than seven days from login; rotation does not extend that deadline.
- **Logout:** requires a valid access token and revokes only that session. Clear client tokens even if the access token has already expired; to explicitly revoke the session when the access token expired first, refresh and then call logout.
- **CSRF:** disabled because this API never authenticates from cookies or other automatically attached credentials. Refresh credentials must be provided explicitly in JSON; access credentials must be provided explicitly in the bearer header. CORS in `dev` allows the local frontend by default, and `prod` allows no cross-origin requests unless exact origins are configured in `CORS_ALLOWED_ORIGINS`. Do not send credentials as query parameters. This policy must be revisited before any cookie-based token transport is introduced.

Production requires `JWT_SECRET` (standard Base64 of at least 32 securely random bytes) and uses `JWT_ISSUER` as the HTTPS issuer identifier. Set the same values across instances; use a deployment-specific issuer and keep the signing key in secret storage. With a blank key in development or tests, an ephemeral key is generated at startup, so existing access tokens stop validating after a restart. Do not log or persist raw credentials in the browser; an in-memory client is sufficient for this API.

There is no public admin bootstrap endpoint. After configuring an active municipality, an authorized provisioning operator can grant the seeded `admin` role to a verified, existing account for that municipality. Use a trusted database role; this statement does not change other grants:

```sql
INSERT INTO user_roles (municipality_id, user_id, role_id)
SELECT m.id, u.id, r.id
FROM municipalities m CROSS JOIN users u CROSS JOIN roles r
WHERE m.code = 'pilot' AND m.is_active
  AND u.email = 'verified-admin@example.test' AND u.status = 'active' AND r.code = 'admin'
ON CONFLICT (municipality_id, user_id, role_id) DO NOTHING;
```

Verify the selected municipality and the account owner's identity before granting a privileged role. CMO provisioning also uses the trusted operator path and the `municipal_admin` role.

## Request examples

| Request | Authentication | Success |
| --- | --- | --- |
| `POST /api/v1/auth/register` | Public; no role or department fields | 201, citizen profile |
| `POST /api/v1/auth/login` | Public | 200, access and refresh tokens |
| `POST /api/v1/auth/refresh` | Refresh token in JSON; bearer headers are ignored here | 200, replacement tokens |
| `GET /api/v1/auth/me` | Access token | 200, current scoped profile |
| `POST /api/v1/auth/logout` | Access token | 204 |
| `POST /api/v1/admin/users` | Administrator access token | 201, officer profile |
| `PATCH /api/v1/admin/users/{id}/status` | Administrator access token | 204 |

Use `Content-Type: application/json` for requests with a body. Replace the sample municipality and department with values from the local or deployed configuration.

```http
POST /api/v1/auth/register
Content-Type: application/json

{"email":"citizen@example.test","displayName":"Sample Citizen","password":"example-only-passphrase","municipalityCode":"pilot"}
```

```http
POST /api/v1/auth/login
Content-Type: application/json

{"email":"citizen@example.test","password":"example-only-passphrase","municipalityCode":"pilot"}
```

```json
{"success":true,"data":{"accessToken":"<jwt>","refreshToken":"<opaque-token>","tokenType":"Bearer","expiresIn":600},"error":null}
```

```http
POST /api/v1/auth/refresh
Content-Type: application/json

{"refreshToken":"<opaque-token>"}
```

```http
GET /api/v1/auth/me
Authorization: Bearer <accessToken>
```

```json
{"success":true,"data":{"id":"7aef8d82-6a38-47eb-8c22-5fdd2c90a522","email":"citizen@example.test","displayName":"Sample Citizen","municipalityId":"7afb11fe-5270-45c6-ba82-61779201820e","municipalityCode":"pilot","roles":["CITIZEN"],"departmentIds":[]},"error":null}
```

```http
POST /api/v1/admin/users
Authorization: Bearer <adminAccessToken>
Content-Type: application/json

{"email":"officer@example.test","displayName":"Sample Officer","password":"example-only-passphrase","departmentId":"45e89e44-9f68-422b-8765-c298b219596d"}
```

```http
PATCH /api/v1/admin/users/7aef8d82-6a38-47eb-8c22-5fdd2c90a522/status
Authorization: Bearer <adminAccessToken>
Content-Type: application/json

{"status":"DISABLED"}
```

Use `ACTIVE` to reactivate. Call `POST /api/v1/auth/logout` with the current bearer token and no body. Representative failures are 400 validation or rejected fields, 401 invalid credentials or token, 403 insufficient authorization, 404 out-of-scope target, and 409 `EMAIL_ALREADY_REGISTERED`. Errors use the [standard API envelope](backend-foundation.md).

## Verify locally

Run `./mvnw -Ppostgres-it clean verify` from the backend against a dedicated development database (Windows: `.\mvnw.cmd -Ppostgres-it clean verify`). For a manual check, register and log in with a configured municipality, request `/me`, rotate the refresh token, then try using the original token and confirm that the session is revoked. Log in again to check logout and verify that a citizen gets 403 from the admin endpoint.
