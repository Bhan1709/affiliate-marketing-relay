# Relay - affiliate tracking, end to end

[![CI](https://github.com/Bhan1709/affiliate-marketing-relay/actions/workflows/ci.yml/badge.svg?branch=feat/deploy)](https://github.com/Bhan1709/affiliate-marketing-relay/actions/workflows/ci.yml)

Every affiliate program has one awkward question: a partner sends a shopper to a
shop, the shopper buys, and someone has to decide which partner gets paid —
and why. **Relay** answers it end to end with a Spring Boot backend, MySQL, a
small JavaScript tag and a Vue console: signed tracking links, idempotent
sales, explainable attribution, an append-only commission ledger, and an honest
measure of the tracking that quietly gets lost.

📺 **[Watch the 8-minute demo film](https://www.youtube.com/watch?v=ruV73jtybys)**
— one click and one sale followed live through the whole system, including the
failure mode nobody else measures.

## Why this shape

- **One backend application, not microservices.** The hard part is the
  commission decision, not network plumbing. Rules are plain, testable Java,
  shared by the background worker and the console simulator.
- **The database is the source of truth.** Unique indexes stop duplicate clicks
  and sales; a conversion commits together with its background to-do note
  (transactional outbox), so a crash cannot lose or double-count it.
- **Explainable by design.** Click IDs are signed, time-ordered ULIDs
  (HMAC-SHA256), so a click cannot be forged or guessed. Money sits on an
  append-only ledger — a commission is a credit row, a refund adds an opposite
  reversal row, and history is never edited. Every decision stores its
  reasoning; the console's **Why panel** answers not just *who* was paid but
  *why*.
- **Tracking loss is a first-class number.** When an ad blocker or slow page
  keeps the tag from loading, the sale still arrives (reported by the shop
  without a click ID) and is honestly **rejected**. The dashboard reports
  *tracking efficacy* — the share of clicks that actually reached the tag.

## Architecture

```mermaid
flowchart LR
  P["Partner link"] -->|"/c/:clickId"| B["Spring Boot backend"]
  B -->|"302 + relaycid"| S["Shop"]
  S -->|"tag.js, consent-gated"| T["Relay tag"]
  T -->|"conversion, keepalive"| B
  S -.->|"tag blocked: server report, no click ID"| B
  B --> C[("MySQL 8.4<br/>constraints + outbox")]
  B -->|"outbox worker"| A["Attribution engine<br/>LAST / FIRST / LAST-TO-CART"]
  A --> L[("Append-only ledger")]
  V["Vue console"] -->|"REST + SSE"| B
```

Policies (`LAST_CLICK`, `FIRST_CLICK`, `LAST_TO_CART`) resolve the winning
click inside a 30-day referral window. Click dedupe uses fixed 30-minute
buckets enforced by a unique index.

## Quickstart

Prerequisites: Docker, Java 21 + Node 26 (or `mise install`), MySQL via the
compose file below.

```bash
docker compose -f infra/docker-compose.yaml up -d     # MySQL 8.4 on :3306
cd backend && ./mvnw spring-boot:run                  # backend on :8080
cd tag && npm ci && npm run build                     # bundle tag.js into the jar
cd console && npm ci && npm run dev                   # console on :5173
cd demo-store && npm ci && node server.mjs            # shop on :4173
```

Sign in at <http://localhost:5173> with the seeded demo accounts:

| Account | Password | Can |
|---|---|---|
| `admin@relay.test` | `relay-demo-123` | Everything, incl. catalog & simulator |
| `viewer@relay.test` | `relay-demo-123` | Read-only (enforced server-side) |

> The `local` profile runs Flyway dev seeds (`V900+`) that create the
> `Acme Outdoors` program, demo links and these accounts. They can never run in
> production — see `deploy/README.md`.

## Testing

Every pull request runs five CI jobs (all green on
[`feat/deploy`](https://github.com/Bhan1709/affiliate-marketing-relay/actions/runs/52262428754)):

| Job | What it proves | Count |
|---|---|---|
| Backend | JUnit against **real MySQL** (Testcontainers) | 144 tests |
| Tag | Vitest DOM tests + **10 KiB gzipped bundle budget** | 15 tests |
| Console | Vitest + `vue-tsc` type-check + build | 63 tests |
| Browser E2E | Playwright: full purchase journey **and** the blocked-tag journey (asserts efficacy drops) | 2 journeys |
| Load | k6 smoke: redirect (write path) + `/tag.js` (read path) | thresholds, see below |

The k6 thresholds are **gates for shared CI hardware, not performance claims**
(`http_req_failed < 1%`, `checks > 99%`, redirect p95 < 500 ms / p99 < 1 s).
On a dev laptop a local run sustained ~2,600 req/s on the redirect with p99 ≈
126 ms; the tag served in under 6 ms.

## Deployment

The deployed demo is one small VM (Oracle Cloud Always Free, ARM) running
everything with Docker Compose: MySQL, the Spring Boot jar, the demo shop, and
**Caddy** in front for automatic HTTPS and routing. See
[`deploy/README.md`](deploy/README.md) for the full guide, including honest
notes about what a hardened production install would change.

## Design decisions & trade-offs

| Decision | Chosen | Production would change to |
|---|---|---|
| Click dedupe | 30-minute fixed buckets in MySQL | Sliding window (e.g. Redis) |
| Console sessions | Bearer token in `localStorage` | HttpOnly secure cookies |
| Live feed | SSE subscribers in one backend process | Cross-instance pub/sub |
| Reports | Live SQL | Materialized rollups |

## Project layout

```
backend/    Spring Boot API, attribution worker, ledger, tag hosting
tag/        First-party tracker (esbuild → backend static resources)
console/    Vue 3 operator console (Vite, pinia, vue-router)
demo-store/ Single-page demo shop with server-side report fallback
e2e/        Playwright journeys + demo autopilot
load/       k6 load scenario
deploy/     One-VM Docker Compose + Caddy
docs/       Codebase documentation (stack, architecture, testing, …)
```

Further reading: [`docs/codebase/ARCHITECTURE.md`](docs/codebase/ARCHITECTURE.md)
· [`docs/codebase/TESTING.md`](docs/codebase/TESTING.md) ·
[`docs/codebase/INTEGRATIONS.md`](docs/codebase/INTEGRATIONS.md) ·
[`docs/codebase/CONCERNS.md`](docs/codebase/CONCERNS.md)
