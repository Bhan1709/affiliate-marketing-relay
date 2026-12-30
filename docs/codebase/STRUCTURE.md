# Directory Layout

## Core Sections (Required)

### 1) Top-Level Layout

| Directory | Purpose | Evidence |
|-----------|---------|----------|
| `backend/` | Spring Boot service: click redirect, conversion ingestion, attribution worker, catalog admin, reporting, live feed, simulator; serves the bundled tag at `/tag.js` | `backend/src/main/java/com/relay/` (7 packages), `backend/pom.xml` |
| `tag/` | First-party JavaScript tracker (`relay.js`); esbuild-bundled into the backend jar | `tag/src/relay.js`, `tag/build.mjs` |
| `console/` | Vue 3 operator console SPA (Vite) | `console/src/main.ts`, `console/vite.config.ts` |
| `demo-store/` | Static single-page demo shop (Node http server, port 4173); reports sales via tag or server fallback | `demo-store/server.mjs`, `demo-store/app.js` |
| `e2e/` | Playwright journeys + demo autopilot + backend launcher script | `e2e/tests/`, `e2e/demo/autopilot.mjs`, `e2e/scripts/backend.mjs` |
| `load/` | k6 load smoke test | `load/redirect.js` |
| `deploy/` | One-VM Docker Compose deployment (backend, Caddy, MySQL, shop) + README | `deploy/docker-compose.yml`, `deploy/README.md` |
| `infra/` | Local development compose (MySQL only) | `infra/docker-compose.yaml` |
| `.github/workflows/` | Single `ci.yml` with five jobs: backend, tag, console, browser-e2e, load | `.github/workflows/ci.yml` |
| `docs/codebase/` | These knowledge documents | this directory |

### 2) Entry Points

| Entry point | What it is | Evidence |
|-------------|-----------|----------|
| `backend/src/main/java/com/relay/BackendApplication.java` | Spring Boot main class (port 8080) | `application.yml` (`server.port: 8080`) |
| `console/src/main.ts` | Vue app bootstrap (dev server :5173) | `console/vite.config.ts`, `.github/workflows/ci.yml` comment |
| `tag/src/relay.js` | IIFE loaded as `/tag.js` from shop pages | `tag/src/relay.js` line 1 |
| `demo-store/server.mjs` | Node http server on :4173 serving the SPA | `demo-store/server.mjs` |
| `load/redirect.js` | k6 scenario run by CI job `load` | `.github/workflows/ci.yml` |

### 3) Backend Package Map (feature-oriented, not layer-based)

| Package | Responsibility | Key files |
|---------|---------------|-----------|
| `com.relay.click` | `/c/{clickId}` redirect, signed ID minting/verification, 30-min dedupe buckets | `ClickController`, `ClickIdService`, `DedupeWindow`, `VisitorKey` |
| `com.relay.tag` | Conversion ingestion API (`/api/v1/conversions`), tag script + CORS, pageloads | `ConversionController`-area tests: `ConversionControllerTest`, `TagCorsTest`, `PageloadControllerTest` |
| `com.relay.attribution` | Rules engine, transactional outbox + worker, ledger, reversals, simulator | `AttributionEngine`, `AttributionWorker`, `OutboxRepository`, `ConversionReversal`, `AttributionSimulator` |
| `com.relay.catalog` | Programs, event types, partners, tracking links admin + cached link lookup | `CatalogAdminService`, `CachingTrackingLinkLookupTest` |
| `com.relay.identity` | Login, bearer tokens, admin/viewer roles, stream tickets | `AuthController`, `BearerTokenFilter`, `TokenKind`, `SecurityConfiguration` |
| `com.relay.reporting` | Dashboard/conversion queries, Why panel data, SSE live feed | `ConversionQueryService`, `LiveStreamController`, `ReportService` |
| `com.relay.shared` | Cross-cutting: exception handler, clock, hashing (HMAC) | `ApiExceptionHandler`, `Hashing` |

### 4) Non-Obvious Directories

- `e2e/demo-recordings/` — captured `.webm` takes from the autopilot (artefacts, not source).
- `e2e/playwright-report/`, `e2e/test-results/` — Playwright artefacts (gitignored upstream, present locally).
- `backend/src/main/resources/db/dev/` — seed migrations (`V900`+) that must never run in production; wired only by the `local` profile (`application-local.yml` sets `flyway.locations` and `out-of-order: true`).

### 5) Naming Conventions of Directories

- Top-level packages are kebab/lowercase single words by feature domain (`click`, `tag`, `attribution`, `catalog`, `identity`, `reporting`, `shared`).
- Frontend follows Vue CLI-style layout: `api/`, `stores/` (pinia), `views/`, `components/`, `composables/`, `router/`, `utils/`, `types/`.

### 6) Evidence

- `docs/codebase/.codebase-scan.txt` (directory tree, metrics)
- `backend/src/main/java/com/relay/**` package listing
- `console/src/**`, `e2e/**`, `demo-store/**` listings
