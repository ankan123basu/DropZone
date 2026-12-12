# API

> Planned endpoints. None are implemented yet; see [PROGRESS.md](PROGRESS.md).

All paths are under `/api`, except the operations endpoints. Errors use RFC 7807 Problem Details with a stable error code.

| Method | Path | Access | Purpose |
|---|---|---|---|
| POST | `/auth/register` | Public | Create an account |
| POST | `/auth/login` | Public | Get an access token |
| GET | `/sales` | Public | Live and upcoming sales |
| GET | `/sales/{id}` | Public | Sale details |
| GET | `/sales/{id}/stream` | Public | Live stock (SSE) |
| POST | `/sales/{id}/queue` | User | Join the waiting room |
| GET | `/sales/{id}/queue/status` | User | Position or admission token |
| POST | `/sales/{id}/purchase` | User | Reserve a unit; needs `Idempotency-Key` |
| GET | `/orders/me` | User | My orders |
| GET | `/orders/{id}` | User | Order details |
| POST | `/orders/{id}/pay` | User | Mock payment; needs `Idempotency-Key` |
| POST | `/admin/products` | Admin | Create a product |
| POST | `/admin/sales` | Admin | Create a sale |
| POST | `/admin/sales/{id}/reset` | Admin | Reset a demo sale |
| GET | `/admin/reconciliation` | Admin | Consistency check result |
| GET | `/admin/stats` | Admin | Live statistics |
| POST | `/naive/sales/{id}/purchase` | `naive` profile only | Deliberately broken purchase for the load-test comparison |

Operations: `/actuator/health`, `/actuator/prometheus`.
