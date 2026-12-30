# Integrations

## Core Sections (Required)

### 1) Databases

| Database | Version | Access | Evidence |
|----------|---------|--------|----------|
| MySQL | 8.4 (`mysql:8.4` image) | JDBC via `spring-boot-starter-jdbc` + JdbcClient; Flyway migrations; Hikari pool (max 10, `relay-pool`) | `application.yml`, `infra/docker-compose.yaml`, `backend/pom.xml` |

Connection: `jdbc:mysql://localhost:3306/relay` (user `relay` / `relaypw` locally; deploy overrides via compose env). MySQL is the **only** datastore and the only "queue" (outbox table).

### 2) Inbound Interfaces (all first-party)

| Interface | Consumers | Notes | Evidence |
|-----------|-----------|-------|----------|
| `GET /c/{clickId}` | Shop visitors via tracking links | 302 redirect, writes click row | `ClickController` |
| `GET /tag.js` | Shop pages | Served from backend static resources (bundled by `tag/build.mjs`) | `tag/build.mjs` |
| `POST /api/v1/conversions` | Tag (keepalive fetch) or shop server fallback | Idempotent by order id; no click id ⇒ rejected honestly | `ConversionControllerTest`, `demo-store/app.js` |
| `GET /api/v1/...` reports | Console SPA | Conversions, dashboard, Why panel | `reporting/*Controller` |
| `GET /api/v1/live` (SSE) | Console live inspector | Requires 60 s stream ticket, not the login token | `LiveStreamController`, `application.yml` (`identity.stream-ttl`) |
| `/api/v1/admin/**` | Console (admin role) | Catalog, partners, links, simulator | `catalog/CatalogAdminService`, `attribution/SimulationController` |
| `POST /api/v1/reversals` | Demo shop flow | Ledger reversal | `ReversalController` |

### 3) Authentication & Credentials

- **Scheme**: bearer tokens issued at login; hashed at rest (`TokenHash`), two kinds — login token (8 h TTL) and stream ticket (60 s TTL) (`TokenKind`, `application.yml` `relay.identity.session-ttl/stream-ttl`).
- **Roles**: `Role` enum admin/viewer; enforced server-side by `BearerTokenFilter` + `SecurityConfiguration` (console hides forms "only as a courtesy").
- **Secrets**: `RELAY_CLICK_SECRET` (HMAC-SHA256 click-ID signing) — env var only, `openssl rand -base64 32` recommended (`deploy/.env.example`); dev default clearly marked `dev-only-secret-change-me-at-least-32-bytes` (`application.yml`).
- No OAuth/SSO/external identity providers.

### 4) External APIs Called

- **None.** The backend calls no third-party services; the console talks only to the backend. The only external touchpoint is the deployed demo's TLS/routing via **Caddy** (Let's Encrypt) in `deploy/` (`deploy/README.md` table).

### 5) Deployment Topology

- `deploy/docker-compose.yml` runs four containers on one VM: `mysql` (private network), `backend` (Spring Boot jar, non-root), `caddy` (TLS + routing: console on `$RELAY_DOMAIN`, shop on `$SHOP_DOMAIN`, proxies `/api/v1`, `/c/*`, `/tag.js`), `shop` (demo store). Same-origin relative URLs behind Caddy eliminate CORS in production (`deploy/README.md`).
- Local dev: `infra/docker-compose.yaml` starts MySQL only; backend runs via Maven, console via Vite (:5173), shop via node (:4173) with CORS origins whitelisted in `application-local.yml`.

### 6) Observability

- Spring Boot Actuator: `health`, `info`, `metrics` with `show-details: always` (`application.yml`); CI health-gates on `/actuator/health` (`.github/workflows/ci.yml`). No APM/metrics pipeline.

### 7) Evidence

- `backend/src/main/resources/application.yml`, `application-local.yml`
- `backend/src/main/java/com/relay/identity/*` (TokenKind, BearerTokenFilter, SecurityConfiguration)
- `infra/docker-compose.yaml`, `deploy/docker-compose.yml`, `deploy/.env.example`, `deploy/README.md`
- `tag/build.mjs`, `demo-store/app.js`, `load/redirect.js`
