# API

Interactive docs run at `http://localhost:8081/swagger-ui.html`. Access rules take effect in Phase 3;
until then every implemented endpoint is open.

All paths are under `/api`, except the operations endpoints. Errors use RFC 7807 Problem Details with a stable error code.

| Method | Path | Access | Purpose | Status |
|---|---|---|---|---|
| POST | `/auth/register` | Public | Create an account | Planned |
| POST | `/auth/login` | Public | Get an access token | Planned |
| GET | `/sales` | Public | Live and upcoming sales | Done |
| GET | `/sales/{id}` | Public | Sale details | Done |
| GET | `/sales/{id}/stream` | Public | Live stock (SSE) | Planned |
| POST | `/sales/{id}/queue` | User | Join the waiting room | Planned |
| GET | `/sales/{id}/queue/status` | User | Position or admission token | Planned |
| POST | `/sales/{id}/purchase` | User | Reserve a unit; needs `Idempotency-Key` | Planned |
| GET | `/orders/me` | User | My orders | Planned |
| GET | `/orders/{id}` | User | Order details | Planned |
| POST | `/orders/{id}/pay` | User | Mock payment; needs `Idempotency-Key` | Planned |
| POST | `/admin/products` | Admin | Create a product | Done |
| POST | `/admin/sales` | Admin | Create a sale | Done |
| POST | `/admin/sales/{id}/reset` | Admin | Reset a demo sale | Planned |
| GET | `/admin/reconciliation` | Admin | Consistency check result | Planned |
| GET | `/admin/stats` | Admin | Live statistics | Planned |
| POST | `/naive/sales/{id}/purchase` | `naive` profile only | Deliberately broken purchase for the load-test comparison | Done |
| GET | `/naive/sales/{id}/result` | `naive` profile only | Stock, orders and oversold count after a load test | Done |

Operations: `/actuator/health`, `/actuator/prometheus`.
