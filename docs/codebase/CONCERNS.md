# Concerns & Known Trade-offs

## Core Sections (Required)

### 1) Deliberate Trade-offs (documented, demo-scoped)

These are stated design decisions, not accidents — each with its production upgrade path:

| Trade-off | Current | Production would use | Evidence |
|-----------|---------|---------------------|----------|
| Click dedupe | Fixed 30-minute buckets in MySQL (`dedupe_bucket = floor(epochSeconds/1800)`, unique key) | Sliding window (e.g. Redis) for exact per-visitor windows | `V2__click.sql`, `DedupeWindow` |
| Console sessions | Bearer token in `localStorage` | HttpOnly secure cookies / CSRF handling | `console/src/stores/auth.ts` |
| Live feed | SSE subscribers held in one backend process (`LiveEvents`) | Pub/sub across instances (Redis/broker) | `reporting/LiveEvents.java` |
| Reports | Live SQL queries per request | Materialized rollups for scale | `reporting/ReportRepository` |
| Demo profile | `local` profile with seed data + `dev-only` click secret default | Real secrets management, no seeds, TLS to DB, admin bootstrap | `deploy/README.md` "Honest notes", `application.yml` |

### 2) Technical Debt / Hygiene

- **No TODO/FIXME/HACK markers** in production code (scan output: "None found") — debt is explicit in the table above instead.
- **No lint/format tooling committed** (no ESLint/Prettier/Checkstyle/Spotless; scan + package.json review). `vue-tsc` catches types only. Consider adding formatters for consistency.
- **No LICENSE file / no root README until this documentation pass** (scan; only `deploy/README.md` existed). Intent for licensing: `[ASK USER]`.
- **No SECURITY.md / Dependabot / SBOM config** (scan: "No security configs detected").

### 3) High-Churn Files (last 90 days — fragile/active areas)

- `backend/pom.xml` (7 changes) — dependency/build churn.
- `backend/src/main/resources/application-local.yml`, `application.yml` (5 each) — config evolves with features.
- `backend/.../tag/ConversionIngestion.java`, `ConversionRepository.java`, `ConversionRequest.java` + their tests (3–5) — ingestion is the most reworked area; idempotency logic deserves careful review on change.
- `demo-store/app.js` (4), `tag/src/relay.js` (3) — the reporting contract between shop/tag/backend changed repeatedly.

### 4) Security Notes

- Dev defaults are safe-marked but present: `RELAY_CLICK_SECRET` falls back to a literal dev secret (`application.yml`); deploy requires it via `deploy/.env.example`. Never run the deployed demo with defaults.
- Bearer tokens in `localStorage` are XSS-readable — accepted demo trade-off (§1); the API surface is same-origin behind Caddy in deploy.
- Shop server binds 0.0.0.0 with no auth — demo only, private compose network in deploy (`demo-store/server.mjs`, `deploy/README.md`).
- MySQL exposed on 3306 locally (`infra/docker-compose.yaml`); in deploy it is compose-network-private, only 80/443 open (`deploy/README.md`).

### 5) Performance Notes

- k6 thresholds are CI gates on shared hardware, **not** performance claims (`load/redirect.js` header comment). The film's "~2,600 req/s, p99 ≈ 126 ms on a laptop" figures came from a local run and are environment-dependent.
- Redirect path writes a click row per request — write-heavy by design; pool capped at 10 (`application.yml` `hikari.maximum-pool-size`); link lookups are cached 60 s / 10k entries (`relay.catalog.link-cache-ttl/max-size`).
- Attribution worker polls every 500 ms in small batches — fine for demo volume; would need tuning/backoff at scale (`relay.attribution.worker.interval-ms`).

### 6) Test TODOs

- None marked in test sources (scan found no TODOs anywhere). Coverage gaps rather than debt: tag bundle has 15 tests against a growing API surface; console has 63 across 12 files.

### 7) Evidence

- `docs/codebase/.codebase-scan.txt` (TODO scan, high-churn list, security scan)
- `backend/src/main/resources/db/migration/V2__click.sql`, `application.yml`, `load/redirect.js`
- `console/src/stores/auth.ts`, `reporting/LiveEvents.java`, `deploy/README.md`
- `gh run view 52262428754` (green baseline referenced throughout)
