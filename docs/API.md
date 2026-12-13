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
| GET | `/sales/{id}/stream` | Public | Live stock: `stock` events with `{stock, status}` | Done |
| POST | `/sales/{id}/queue` | User | Join the waiting room; safe to repeat | Done |
| GET | `/sales/{id}/queue/status` | User | `WAITING` with a position, or `ADMITTED` with an end time | Done |
| POST | `/sales/{id}/purchase` | User | Reserve a unit; needs an admission and `Idempotency-Key` | Done |
| GET | `/orders/me` | User | My newest 50 orders | Done |
| GET | `/orders/{id}` | User | Order details | Done |
| POST | `/orders/{id}/pay` | User | Mock payment; needs `Idempotency-Key` | Done |
| POST | `/admin/products` | Admin | Create a product | Done |
| POST | `/admin/sales` | Admin | Create a sale | Done |
| POST | `/admin/sales/{id}/reset` | Admin | Close a started sale and open an identical one 30 seconds later; returns the new sale | Done |
| GET | `/admin/reconciliation` | Admin | Checks now whether stock and orders of each sale add up. Takes up to a second if one does not | Done |
| GET | `/admin/stats` | Admin | Stock, queue, reservations and orders of the newest 20 sales | Done |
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
| `NOT_ADMITTED` | 403 | Join the waiting room first, or again if the admission has ended |
| `NOT_FOUND` | 404 | No such resource |
| `EMAIL_TAKEN` | 409 | The email already has an account |
| `SALE_NOT_ACTIVE` | 409 | The sale has not started, or has ended |
| `SOLD_OUT` | 409 | No units left |
| `LIMIT_REACHED` | 409 | The user already has the maximum for this sale |
| `ORDER_EXPIRED` | 409 | The time to pay has run out |
| `ORDER_ALREADY_PAID` | 409 | Paid earlier with a different key |
| `ORDER_NOT_PAYABLE` | 409 | The order was cancelled |
| `RATE_LIMITED` | 429 | Too many requests; wait for `Retry-After` seconds |
| `SERVICE_UNAVAILABLE` | 503 | Temporary failure; retry with the same `Idempotency-Key` |
| `INTERNAL_ERROR` | 500 | Unexpected failure; quote the `requestId` |
