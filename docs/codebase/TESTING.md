# Testing

## Core Sections (Required)

### 1) Test Layers (counts from green CI run 52262428754, branch `feat/deploy`)

| Layer | Runner | Count | Runs against | Evidence |
|-------|--------|-------|--------------|----------|
| Backend | JUnit via Maven | **144** tests, 0 failures | Real MySQL via Testcontainers | `gh run view 52262428754 --log` ("Tests run: 144, Failures: 0"), `backend/pom.xml` (`spring-boot-testcontainers`) |
| Tag | Vitest (jsdom DOM) | **15** tests in 2 files | Headless DOM + 10 KiB gzipped bundle budget | CI log ("Tests 15 passed"), `tag/test/*.js`, `.github/workflows/ci.yml` tag job |
| Console | Vitest + @vue/test-utils | **63** tests in 12 files | jsdom; plus `vue-tsc --noEmit` type-check and a production build | CI log ("Tests 63 passed", 12 files), `console/package.json` |
| Browser E2E | Playwright | **2** journeys | Whole real stack: Spring Boot + MySQL + Vite console + demo shop | CI log ("2 passed"), `e2e/tests/journey.spec.ts`, `e2e/tests/tag-blocked.spec.ts` |
| Load | k6 | 1 scenario (smoke gate) | Running backend on :8080 | `load/redirect.js`, CI job `load` |

### 2) What Each Layer Proves

- **Backend** (`backend/src/test/java/com/relay/**`): attribution rules and policies, outbox worker retry/failure paths, dedupe/unique-constraint behaviour on real MySQL, identity/roles, reporting queries, live stream tickets, CORS.
- **Tag** (`tag/test/relay.test.js`, `build.test.js`, `relay-harness.js`): consent gating, click-ID capture/validation, SPA navigation, conversion sending — plus the **size budget**: `npm run build` fails if the gzipped bundle exceeds 10 KiB (`ci.yml` tag job step comment).
- **Console** (`console/src/**/*.test.ts`): API wrapper, stores (auth incl. corrupt-token handling), router guards, Why panel, views (links, conversions, dashboard, simulator, login).
- **E2E**: `journey.spec.ts` walks click → pageload → conversion → attribution → reversal for real; `tag-blocked.spec.ts` blocks `tag.js` and asserts the sale is rejected and **tracking efficacy drops** — tracking loss is tested, not just described.
- **Load**: `load/redirect.js` hammers the redirect (write path — one click row per request) and `/tag.js` (read path). Thresholds are **CI gates for shared hardware, not performance claims**: `http_req_failed rate<0.01`, `checks rate>0.99`, redirect `p(95)<500ms`, `p(99)<1000ms` (`load/redirect.js` thresholds block).

### 3) File Organization

- Backend: mirror packages under `src/test/java` (e.g. `com.relay.attribution.AttributionWorkerTest`).
- Tag/Console: colocated `*.test.ts|js` beside source; shared harness in `tag/test/relay-harness.js`, helpers in `console/src/test/helpers.ts`, `e2e/tests/helpers.ts`.
- E2E config: `e2e/playwright.config.ts` (testDir `./tests`; serial — "efficacy report reads today's clicks, so parallel runs would blur totals").

### 4) Mocking Strategy

- Backend unit tests isolate collaborators; integration tests use Testcontainers MySQL instead of mocks for persistence rules.
- Tag tests run against a hand-built DOM harness (`relay-harness.js`), no network.
- Console tests mock the fetch layer / pinia state via `console/src/test/helpers.ts`.
- E2E mocks nothing — full stack with throwaway MySQL (CI service container; the load test's click rows "simply disappear with the job", per `ci.yml` comment).

### 5) Running Locally

```bash
docker compose -f infra/docker-compose.yaml up -d   # MySQL
cd backend && ./mvnw verify                          # or mvnw.cmd on Windows
cd tag && npm ci && npm test
cd console && npm ci && npm test
cd e2e && npm ci && npx playwright install chromium && npx playwright test
k6 run load/redirect.js                              # backend must be up
```

### 6) Evidence

- `.github/workflows/ci.yml` (five jobs, budgets, service containers)
- `gh run view 52262428754 --log` (verified totals: 144 / 15 / 63 / 2)
- `backend/pom.xml`, `tag/vitest.config.js`, `console/vite.config.ts`, `e2e/playwright.config.ts`
- `e2e/tests/*.spec.ts`, `load/redirect.js`
