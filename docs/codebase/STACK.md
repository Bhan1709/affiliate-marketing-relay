# Technology Stack

## Core Sections (Required)

### 1) Runtime Summary

| Area | Value | Evidence |
|------|-------|----------|
| Primary language | Java 21 (backend, 112 files) + TypeScript (console) + plain JavaScript (tag, demo shop) | `backend/pom.xml`, scan CODE METRICS |
| Runtime + version | Java `temurin-21`, Node `26.8.1` (mise-managed) | `mise.toml`, `backend/pom.xml` (`<java.version>21</java.version>`) |
| Package manager | Maven wrapper (`mvnw`) for backend; npm with committed lockfiles per JS package | `backend/mvnw`, `console/package-lock.json`, `tag/package-lock.json`, `e2e/package-lock.json` |
| Module/build system | Multi-module-by-directory monorepo (no root build file); each package builds independently | repo root (no root `pom.xml`/`package.json`), `.github/workflows/ci.yml` |

### 2) Production Frameworks and Dependencies

| Dependency | Version | Role in system | Evidence |
|------------|---------|----------------|----------|
| Spring Boot (parent) | 4.2.1 | Backend application framework | `backend/pom.xml` |
| spring-boot-starter-webmvc | (managed 4.2.1) | HTTP API + static hosting of `tag.js` | `backend/pom.xml` |
| spring-boot-starter-jdbc | (managed) | Data access (JdbcClient, no ORM) | `backend/pom.xml`, `backend/src/main/java/com/relay/click/ClickRepository.java` |
| spring-boot-starter-security | (managed) | Bearer-token auth, admin/viewer roles | `backend/pom.xml`, `backend/src/main/java/com/relay/identity/SecurityConfiguration.java` |
| spring-boot-starter-flyway | (managed) | Schema migrations `V1`–`V5` (+ dev seeds `V900`–`V904`) | `backend/src/main/resources/db/migration/` |
| spring-boot-starter-validation | (managed) | Request DTO validation | `backend/pom.xml` |
| spring-boot-starter-actuator | (managed) | `/actuator/health` used by CI + deploy | `backend/pom.xml`, `.github/workflows/ci.yml` |
| MySQL | 8.4 (docker image) | Source of truth; constraints enforce dedupe/ledger rules | `infra/docker-compose.yaml`, `backend/src/main/resources/db/migration/V2__click.sql` |
| Vue | ^3.5.48 | Console SPA | `console/package.json` |
| vue-router / pinia | ^5.7.7 / ^4.1.1 | Console routing + state | `console/package.json` |
| esbuild | ^0.28.2 | Bundles `tag/src/relay.js` into `backend/target/classes/static/tag.js` | `tag/build.mjs`, `tag/package.json` |

### 3) Development Toolchain

| Tool | Purpose | Evidence |
|------|---------|----------|
| JUnit (via spring-boot-starter-test) + Testcontainers | Backend tests against real MySQL | `backend/pom.xml` (`spring-boot-testcontainers`), `.github/workflows/ci.yml` |
| Vitest | Tag + console unit tests | `tag/vitest.config.js`, `console/src/api/http.test.ts` |
| Playwright | Browser end-to-end journeys | `e2e/playwright.config.ts`, `e2e/tests/*.spec.ts` |
| k6 | Load smoke test (CI gate) | `load/redirect.js`, `.github/workflows/ci.yml` job `load` |
| vue-tsc / tsc | Type-checking | `console/package.json` (`build` script) |
| mise | Local toolchain pinning | `mise.toml` |

### 4) Key Commands

```bash
# backend (from backend/)
./mvnw verify                 # tests + package (Windows: mvnw.cmd)
# tag (from tag/)
npm ci && npm test && npm run build
# console (from console/)
npm ci && npm test && npm run build   # build = vue-tsc --noEmit && vite build
# e2e (from e2e/, needs backend+mysql+console dev server)
npx playwright test
# local stack
docker compose -f infra/docker-compose.yaml up -d
# load smoke (needs backend on :8080)
k6 run load/redirect.js
```

### 5) Environment and Config

- Config sources: `backend/src/main/resources/application.yml` (defaults, profile `local`), `application-local.yml` (dev seeds, CORS origins), `deploy/.env.example` (deploy secrets), `deploy/docker-compose.yml`.
- Required env vars: `RELAY_CLICK_SECRET` (HMAC for click IDs), `RELAY_PUBLIC_BASE_URL`, `RELAY_SHOP_ORIGIN` (seed placeholder), `RELAY_DOMAIN`, `SHOP_DOMAIN`, `MYSQL_ROOT_PASSWORD`, `MYSQL_DATABASE`, `MYSQL_USER`, `MYSQL_PASSWORD`.
- Deployment/runtime constraints: demo ships with the `local` profile + dev seed data on purpose (`deploy/README.md` "Honest notes"); production hardening is explicitly out of scope for the demo.

### 6) Evidence

- `backend/pom.xml`, `backend/src/main/resources/application.yml`, `backend/src/main/resources/application-local.yml`
- `console/package.json`, `tag/package.json`, `e2e/package.json`
- `mise.toml`, `infra/docker-compose.yaml`, `deploy/.env.example`, `deploy/docker-compose.yml`
- `.github/workflows/ci.yml`, `load/redirect.js`
