# API

Interactive docs run at `http://localhost:8081/swagger-ui.html`. For User and Admin endpoints, send
the token from login as `Authorization: Bearer <token>`.

All paths are under `/api`, except the operations endpoints. Errors use RFC 7807 Problem Details with a stable error code.

| Method | Path | Access | Purpose | Status |
|---|---|---|---|---|
| POST | `/auth/register` | Public | Create an account and get an access token | Done |
| POST | `/auth/login` | Public | Get an access token | Done |
| GET | `/sales` | Public | Live and upcoming sales | Done |
| GET | `/sales/{id}` | Public | Sale details | Done |
| GET | `/sales/{id}/stream` | Public | Live stock (SSE) | Planned |
| POST | `/sales/{id}/queue` | User | Join the waiting room | Planned |
| GET | `/sales/{id}/queue/status` | User | Position or admission token | Planned |
| POST | `/sales/{id}/purchase` | User | Reserve a unit; needs `Idempotency-Key` | Done |
| GET | `/orders/me` | User | My newest 50 orders | Done |
| GET | `/orders/{id}` | User | Order details | Done |
| POST | `/orders/{id}/pay` | User | Mock payment; needs `Idempotency-Key` | Planned |
| POST | `/admin/products` | Admin | Create a product | Done |
| POST | `/admin/sales` | Admin | Create a sale | Done |
| POST | `/admin/sales/{id}/reset` | Admin | Reset a demo sale | Planned |
| GET | `/admin/reconciliation` | Admin | Consistency check result | Planned |
| GET | `/admin/stats` | Admin | Live statistics | Planned |
| POST | `/naive/sales/{id}/purchase` | `naive` profile only | Deliberately broken purchase for the load-test comparison | Done |
| GET | `/naive/sales/{id}/result` | `naive` profile only | Stock, orders and oversold count after a load test | Done |

Operations: `/actuator/health`, `/actuator/prometheus`.

## Error codes

| Code | Status | Meaning |
|---|---|---|
| `VALIDATION_FAILED` | 400 | A field is invalid; see `errors` |
| `BAD_REQUEST` | 400 | Malformed request, such as broken JSON or a missing header |
| `UNAUTHENTICATED` | 401 | Missing, expired or invalid token |
| `INVALID_CREDENTIALS` | 401 | Wrong email or password |
| `FORBIDDEN` | 403 | Logged in, but not allowed |
| `NOT_FOUND` | 404 | No such resource |
| `EMAIL_TAKEN` | 409 | The email already has an account |
| `SALE_NOT_ACTIVE` | 409 | The sale has not started, or has ended |
| `SOLD_OUT` | 409 | No units left |
| `LIMIT_REACHED` | 409 | The user already has the maximum for this sale |
| `RATE_LIMITED` | 429 | Too many requests; wait for `Retry-After` seconds |
| `SERVICE_UNAVAILABLE` | 503 | Temporary failure; retry with the same `Idempotency-Key` |
| `INTERNAL_ERROR` | 500 | Unexpected failure; quote the `requestId` |
