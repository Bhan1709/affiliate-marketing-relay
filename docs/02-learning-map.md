# Learning map — what each part of Relay teaches

You said: *"consider me a junior with no understanding of affiliate marketing, and make
sure we cover Spring Boot, Vue.js and MySQL."*

This file is the bridge. For each milestone it says **what you are building**, **what
domain idea is at stake**, and **which framework feature you will actually learn by
doing it**. Nothing here is "learn the whole framework first" — you learn each feature at
the moment it is needed, which is how it sticks.

---

## Milestone 0 — foundations (half a day)

| Learn | Why now |
|---|---|
| `docker compose up` for MySQL 8 | You need a real database before any code is meaningful |
| Maven wrapper (`./mvnw`), Spring Boot parent BOM, dependency scopes | The wrapper is the only build command that matters, and it must run from `backend\` |
| Flyway migration = versioned SQL file | The schema becomes reviewable and reproducible; no `ddl-auto=update` ever |
| Vite `npm create vite@latest` | The console and demo store scaffold |

**Spring Boot features:** project skeleton, `application.yml`, profiles
(`local`, `test`), Actuator health endpoint.
**MySQL:** `CREATE TABLE`, `ENGINE=InnoDB`, `utf8mb4`, `DATETIME(3)` vs `TIMESTAMP`.

---

## Milestone 1 — the click redirect

**Domain idea:** a click is a promise. The redirect is the single most latency-sensitive
thing in the system, and it is the only place where the partner, the brand, and the
consumer all meet.

| Learn | Concrete exercise |
|---|---|
| `@RestController`, `@GetMapping`, `ResponseEntity` with `302` + `Location` | Return a redirect you can see in DevTools → Network |
| `@ConfigurationProperties` | Program/link/secret config as typed records, not scattered `@Value` |
| `JdbcTemplate` + `RowMapper` | One indexed `SELECT`, one `INSERT`. Write the SQL by hand |
| `@Transactional`, `DataIntegrityViolationException` | Catch the duplicate-key violation and reuse the existing click |
| Bean Validation on DTOs | Reject a `sub1` that is 4000 characters long |
| Caffeine cache (`@Cacheable`) | Cache tracking links; measure the difference |
| Micrometer + `/actuator/metrics` | Time the redirect; find your p99 with k6 |

**MySQL:** composite **unique index** as a business rule (dedupe window), `EXPLAIN` on
your select, `CHAR(64)` for hashes vs `VARCHAR`.

**Vue:** nothing yet. Resist the urge to start the UI before there is data to show.

**You should be able to answer:** *why is the insert allowed to fail without failing the
request?*

---

## Milestone 2 — the tag and conversion ingestion

**Domain idea:** the tag runs inside someone else's website and observes the conversion.
Tracking loss is normal; the system's job is to measure it honestly.

| Learn | Concrete exercise |
|---|---|
| Plain JS module, IIFE, queue shim, `document.currentScript` | Build `window.ire` that survives calls made before load |
| Cookies, `SameSite`, `Secure`, `document.cookie` | Capture `irclickid`, write a 30-day first-party cookie, then prove it is absent before consent |
| `history.pushState` monkey-patching | Make the tag work on a client-routed SPA |
| `navigator.sendBeacon` / `fetch(keepalive)` | Fire the conversion on page unload without losing it |
| esbuild bundle + CI size gate | Fail the build above 10 KB gzipped |
| Spring `@PostMapping` + `202 Accepted` | Ingest without blocking on processing |
| CORS configuration (`CorsConfigurationSource`) | Echo only registered origins — never `*` |
| `@Valid` + custom validator | Reject a conversion whose `amount` is negative or whose currency is unknown |
| Unique constraint as idempotency | POST the same `order_ref` twice, assert one row and a replay header |

**MySQL:** unique key on `(program_id, event_type_id, order_ref)`; transaction boundaries
(`SELECT` then `INSERT` is a race — the constraint is the truth).

**Vue:** start the console — login screen, Pinia auth store, Axios/fetch wrapper with a
401 interceptor, router guard.

**You should be able to answer:** *what happens if the browser fires the tag conversion
and the brand's server also posts one?*

---

## Milestone 3 — outbox worker and attribution

**Domain idea:** the decision of who gets paid. This is the intellectual core; everything
else is plumbing around it.

| Learn | Concrete exercise |
|---|---|
| Pure domain modelling (records, enums, no framework) | `AttributionEngine` with zero Spring imports |
| `@Scheduled` fixed-delay worker | Poll the outbox every 500 ms |
| `FOR UPDATE SKIP LOCKED` via `JdbcTemplate` | Two worker threads, disjoint batches, no double processing |
| Transaction + outbox pattern | The single most valuable thing in this repo; write it up in the README |
| Retry with exponential backoff, dead-letter | Kill the worker mid-run and watch recovery |
| `BigDecimal` + `RoundingMode` | Compute a payout without ever using `double` |
| Jackson `ObjectMapper` for `JSON` columns | Persist and render `reason_json` |
| JUnit 5 `@ParameterizedTest` | One row per policy × journey shape |
| Testcontainers | Real MySQL in tests, including `SKIP LOCKED` |

**MySQL:** window function (`ROW_NUMBER() OVER`) if you want the "latest click per
visitor" query; `JSON` column type; `SUM()` over an append-only ledger; isolation-level
reasoning for the ledger insert.

**Vue:** the "Why panel" — render `reason_json` as a readable decision, not a JSON blob.
This is a small piece of work that demonstrates a lot of product sense.

**You should be able to answer:** *why is a duplicate delivery harmless?*

---

## Milestone 4 — the console, end to end

**Domain idea:** operators configure the machine and observe its health. The screens are
the product's control surface, and the JD explicitly calls them out.

| Learn | Concrete exercise |
|---|---|
| Vue 3 `<script setup>`, `ref`/`computed`/`watch` | Filterable conversions table driven by route query params |
| Pinia stores, actions, getters | Auth token + current program as shared state |
| Vue Router, navigation guards, lazy routes | Guard the dashboard; keep the login route public |
| `EventSource` + `onUnmounted` cleanup | Live inspector; verify no leaked connections when navigating away |
| Component design: table, drawer, badge, empty state, error state, skeleton | The difference between "a table" and "a screen" |
| Form validation + optimistic update + rollback | Event type editing |
| Accessibility basics (`label`, focus, `aria-live` on the feed) | Cheap to do, noticeable in review |

**MySQL:** reporting queries — `GROUP BY DATE()`, joins across
`attribution`/`action_ledger`, and an `INDEX` you add because a report was slow (measure
before/after).

**Spring Boot:** `SseEmitter` with heartbeats, short-lived stream tokens, `@PreAuthorize`
role checks, `@ControllerAdvice` producing `problem+json`.

**You should be able to answer:** *how does the UI know an event happened, and why not
just poll?*

---

## Milestone 5 — proving it

| Learn | Concrete exercise |
|---|---|
| k6 load script | Ramp to N rps on `/c/{token}`, record p50/p95/p99 in the README |
| GitHub Actions | build → unit → Testcontainers → tag size gate → ZAP baseline |
| Playwright | The full journey, including a test that blocks the tag and asserts efficacy drops |
| Docker multi-stage builds | One small image for the backend |
| Cloud Run + CDN | Deploy; discover first-hand why cookies and CORS behave differently on a real domain |

---

## Spring Boot 4 notes (this project is not on Boot 3)

Nearly every tutorial you will find is Boot 3. These are the differences that will
actually break your build, plus the ones that matter at each milestone.

| Topic | Boot 3 (most tutorials) | Boot 4.2 (this repo) |
|---|---|---|
| Web starter | `spring-boot-starter-web` | **`spring-boot-starter-webmvc`** |
| Flyway | `flyway-core` | `spring-boot-starter-flyway` + `flyway-mysql` (runtime) |
| Test deps | one `spring-boot-starter-test` | per-starter: `spring-boot-starter-jdbc-test`, `-webmvc-test`, `-validation-test`, … |
| JSON | Jackson 2, `com.fasterxml.jackson.databind.ObjectMapper` | **Jackson 3, `tools.jackson.databind.ObjectMapper`** |
| Security | Security 6, `.and()` chaining | **Security 7, lambda DSL only** |
| Test doubles | `@MockBean` | **`@MockitoBean`** |
| Java | 17 | **21** |

**How to add any dependency safely:** generate a throwaway project on start.spring.io with
that dependency, open the `pom.xml` it produces, and copy the exact coordinates. Thirty
seconds, and it beats guessing.

Where this bites, milestone by milestone:

- **Milestone 3 (persisting `reason_json`)** — inject `tools.jackson.databind.ObjectMapper`.
  Any `ObjectMapper` import from a tutorial is the wrong class. Annotations are still
  `com.fasterxml.jackson.annotation.*`.
- **Milestone 4 (JWT)** — `SecurityFilterChain` as a `@Bean`, `authorizeHttpRequests` with
  the lambda DSL, `requestMatchers`. No `WebSecurityConfigurerAdapter` (gone since 6), no
  `.and()` (gone in 7).
- **Milestone 4 (SSE)** — `SseEmitter` is unchanged and comes from `spring-webmvc` 7.1.
- **Tests everywhere** — `@MockitoBean`; the generated `BackendApplicationTests` already
  pulls the right Boot 4 test starters.
- **Unaffected:** `JdbcTemplate`, Flyway SQL, `@Scheduled`, `FOR UPDATE SKIP LOCKED`,
  `DECIMAL`, `@ConfigurationProperties` (records still bind by constructor).

---

## The three-stack coverage check

| Stack | Where it shows up | The one thing you must be able to explain |
|---|---|---|
| **Spring Boot** | Controllers, DI, validation, `JdbcTemplate`, transactions, `@Scheduled`, Spring Security/JWT, `SseEmitter`, Actuator, `@ControllerAdvice` | Why the outbox + `SKIP LOCKED` combination is crash-safe |
| **MySQL** | Schema design, composite unique indexes, FK constraints, `JSON`, `DECIMAL`, `EXPLAIN`, `SKIP LOCKED`, window functions, append-only ledger | Why the unique index — not application code — is the idempotency guarantee |
| **Vue 3** | Composition API, Pinia, Router, guards, SSE, forms, derived state, query-param state | Why the live feed uses SSE and how it cleans up on unmount |
| **Vanilla JS** | The tag: cookie, DOM, SPA routing, beacons, bundling, size budget | Why a first-party cookie on the brand's domain, and what breaks without it |

---

## Suggested reading, in the order you will need it

Only what each milestone requires — do not read ahead.

1. **Flyway** — migrations overview (30 min)
2. **Spring Boot** — "Building a RESTful web service" + `JdbcTemplate` guide (2 hrs)
3. **MDN** — `Set-Cookie`, `SameSite`, `history.pushState`, `navigator.sendBeacon` (1 hr)
4. **Martin Fowler** — "Transactional Outbox" and "Idempotent Receiver" (1 hr, high value)
5. **MySQL 8 manual** — `SELECT ... FOR UPDATE SKIP LOCKED`, index design, `DECIMAL` (2 hrs)
6. **Vue docs** — Composition API, Pinia, Router guards (3 hrs)
7. **MDN** — `EventSource` / Server-Sent Events (30 min)
8. **OWASP** — Top 10: injection and XSS cheat sheets (1 hr)

Skip for now: Kafka, Kubernetes, microservices patterns, DDD aggregates. They are
answers to problems you do not have yet, and pretending otherwise shows in interviews.
