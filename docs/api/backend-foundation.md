# Foundation API

| Request | Purpose | Response |
| --- | --- | --- |
| `GET /api/health` | Application liveness; no dependency calls | `200 {"success":true,"data":"UP","error":null}` |
| `GET /actuator/health` | Aggregate readiness, includes PostgreSQL when configured | `200 {"status":"UP"}`, or `503 {"status":"DOWN"}` when PostgreSQL is unavailable after startup |
| `GET /actuator/health/db` or another unlisted route | Denied; no component or diagnostic access | `403` with `ACCESS_DENIED` |

Only those two exact health paths are public health endpoints. Actuator retains its native health format with no details or component names. Cross-origin negotiation is limited to configured browser origins on `/api/**`. See the [authentication API](authentication.md) for public registration/login/refresh and protected routes.

```http
GET /api/health HTTP/1.1
Host: localhost:8080
X-Correlation-Id: c510d7fe-6987-4240-9422-93627607dbcf
```

The response echoes a canonical UUID supplied in `X-Correlation-Id`, or generates one when the request header is missing or invalid. Allowed browser origins can read the response header. Use that ID to match requests to logs. Request logs include status and elapsed time, not request bodies, headers, query strings or exception messages.

An unlisted route such as `GET /api/private` returns:

```json
{
  "success": false,
  "data": null,
  "error": {
    "code": "ACCESS_DENIED",
    "message": "Access denied",
    "validationErrors": []
  }
}
```

For future controller endpoints, the advice maps invalid input to HTTP 400 with `VALIDATION_FAILED`. Each issue has a field or parameter name and constraint code (for example `{"field":"title","code":"NotBlank"}`); `$` identifies an object-level error. Submitted values and raw exception messages are omitted. Other framework errors use stable codes: `INVALID_REQUEST`, `MALFORMED_REQUEST`, `NOT_FOUND`, `METHOD_NOT_ALLOWED`, `UNSUPPORTED_MEDIA_TYPE` or `INTERNAL_ERROR`. Transport-layer rejections (such as disallowed CORS origins) and Actuator responses use their own formats.
