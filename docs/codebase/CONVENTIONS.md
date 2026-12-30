# Conventions

## Core Sections (Required)

### 1) Naming

- **Java classes**: PascalCase, one primary class per file, noun/verb-suffixed by role — `ClickController`, `AttributionEngine`, `OutboxRepository`, `ConversionReversal` (evidence: `backend/src/main/java/com/relay/**`).
- **Java records** used for DTOs/value objects: `NewClick`, `AttributionInput`, `SimulationRequest` — compact constructor style.
- **TypeScript/JS**: camelCase files (`useLiveStream.ts`, `format.ts`), Vue SFCs PascalCase (`WhyPanel.vue`, `DashboardView.vue`), tests colocated as `*.test.ts` next to source.
- **SQL migrations**: `V<n>__<topic>.sql` sequential by domain (V1 catalog, V2 click, V3 conversion, V4 attribution, V5 identity); dev seeds V900+ never run outside `local`.

### 2) TypeScript Strictness

- `vue-tsc --noEmit` gates the console build (`console/package.json` build script). `console/tsconfig.json` is strict with extra guards: `strict: true`, `noUnusedLocals`, `noUnusedParameters`, `noFallthroughCasesInSwitch`, `isolatedModules`, `verbatimModuleSyntax`, target ES2022. Shims: `shims-vue.d.ts`, `env.d.ts`.

### 3) Error Handling

- Backend: central `@RestControllerAdvice` in `com.relay.shared.ApiExceptionHandler`; domain errors as typed exceptions (`InvalidRequestException`, `NotFoundException`, `InvalidCredentialsException`) mapped to structured API errors — not raw stack traces.
- Tag: never throws into the host page — all outbound calls are fire-and-forget with `.catch(function () {})` (`tag/src/relay.js` `postJson`); console warnings prefixed `[relay] `.
- Outbox: failures are recorded, retried with backoff, and surfaced in the UI (`OutboxPolicy`, `markRetry`/`markFailed`, dashboard "failed background notes").

### 4) Logging

- SLF4J via Spring Boot; `org.springframework.jdbc.core` set to DEBUG in `local` only (`application-local.yml`). No custom logging framework.

### 5) Imports & Style

- No linter/formatter config committed at repo root or in JS packages (scan: "No linting or formatting config files found"); style is enforced by review + compiler (`vue-tsc`).
- Backend uses standard Maven layout; tests mirror packages (`com.relay.attribution.AttributionWorkerTest` ↔ main package).

### 6) Frontend State & API

- Pinia stores for auth/program selection, persisted in `localStorage` (`SESSION_STORAGE_KEY`, `PROGRAM_STORAGE_KEY` — `console/src/stores/auth.ts`, `program.ts`).
- API layer is hand-rolled fetch with a bearer token (`console/src/api/http.ts`); no axios.
- Router guards check role before entering admin-only views (`console/src/router/index.ts`); the server re-checks every request (`BearerTokenFilter` + `SecurityConfiguration`).

### 7) Environment-specific values

- Never hardcoded: `RELAY_CLICK_SECRET`, `RELAY_PUBLIC_BASE_URL`, `RELAY_SHOP_ORIGIN`, shop `RELAY_ORIGIN` all come from env (`application.yml`, `demo-store/server.mjs`, `deploy/.env.example`). The demo seed's `__RELAY_ORIGIN__` placeholder in shop pages is swapped per environment (`application-local.yml` `shopOrigin` comment, `V904__demo_shop_links_public.sql`).

### 8) Evidence

- `backend/src/main/java/com/relay/shared/ApiExceptionHandler.java`
- `tag/src/relay.js` (defensive style, cookie/store keys)
- `console/src/api/http.ts`, `console/src/stores/*.ts`, `console/package.json`
- `backend/src/main/resources/db/**` (migration naming), `application-local.yml`
