# Architecture

## Core Sections (Required)

### 1) Organization

Feature-oriented packages inside one Spring Boot application (deliberately **not** microservices): `click`, `tag`, `attribution`, `catalog`, `identity`, `reporting`, `shared` (see STRUCTURE.md §3). The Vue console is a separate SPA; the tag is a separate bundle embedded into the backend jar at build time (`tag/build.mjs` writes to `backend/target/classes/static/tag.js`).

### 2) Primary Data Flow (one click → one paid commission)

1. **Link creation** — operator picks partner + event type in the console → `CatalogAdminService` issues a tracking URL `https://…/c/{clickId}`.
2. **Click** — shopper opens the URL → `ClickController` verifies the signed ID (`ClickIdService`: ULID + HMAC-SHA256 signature, `Hashing.hmacSha256`), inserts a click row with `dedupe_bucket = floor(epochSeconds / 1800)` under `UNIQUE KEY uq_click_dedupe (program_id, partner_id, visitor_key, dedupe_bucket)` → 302 to the shop with `?relaycid=` (`V2__click.sql`, `DedupeWindow`).
3. **Tag** — `relay.js` captures `relaycid`, waits for analytics consent, stores click/profile in first-party cookies (`relay_cid` 30 d, `relay_pid` 365 d), reports pageloads (`PageloadController`).
4. **Sale** — shop calls `window.relay('trackConversion', …)` → tag POSTs to `/api/v1/conversions` with `keepalive` fetch; the backend stores the conversion **idempotently** by order id and writes an `outbox_event` row **in the same transaction** (`ConversionIngestion`, `OutboxEvent`).
5. **Attribution** — `AttributionWorker` polls `outbox_event` every 500 ms in small locked batches (`AttributionWorker`, `OutboxRepository.lockDue`) → `AttributionEngine` applies the program policy (`LAST_CLICK` / `FIRST_CLICK` / `LAST_TO_CART`, `CreditPolicy.java`) inside the 30-day referral window, resolves the winning click, writes a decision **with its reasoning** (`AttributionDecision`, `AttributionReason`) and a credit row on the append-only ledger.
6. **Reporting** — console reads decisions and Why-panel evidence via `ConversionQueryService`; `LiveStreamController` pushes SSE events (`LiveEvent`) gated by 60-second stream tickets (`identity.stream-ttl: PT60S` in `application.yml`).
7. **Reversal** — shop/backend asks to reverse (`ReversalController`); the ledger appends an opposite reversal row — original credit stays, nothing is edited or deleted (`ConversionReversal`).
8. **Tracking loss** — if the tag never loads, `demo-store/app.js` reports the sale server-side (`reportSaleFromServer` → `POST /api/v1/conversions`, `reportedBy: 'server'`) with no click ID → conversion is rejected with reason "no eligible click" → dashboard reports **tracking efficacy** (share of clicks that reached the tag).

### 3) Patterns Observed

| Pattern | Where | Evidence |
|---------|-------|----------|
| Transactional outbox | Conversion insert + outbox note in one transaction; worker drains | `AttributionWorker`, `OutboxRepository` |
| Append-only ledger | Credit + reversal rows, never updates | `V4__attribution.sql`, `ConversionReversal` |
| Idempotent ingestion | Duplicate conversion POSTs return the original | `ConversionIngestion`, journey test |
| HMAC-signed identifiers | Click IDs cannot be forged/guessed | `ClickIdService`, `Hashing` |
| Constraint-as-rule | Unique indexes block duplicate clicks/sales; DB is source of truth | `V2__click.sql`, `V3__conversion.sql` |
| Repository + JdbcClient | Explicit SQL, no ORM | `ClickRepository`, `ConversionQueryRepository` |
| Strategy (enum dispatch) | `CreditPolicy` switches comparison order | `AttributionEngine` lines 144–169 |
| Server-sent events + short-lived tickets | Live feed without leaking the login token | `LiveStreamController`, `TokenKind` |

### 4) Background Work

- `AttributionWorker` — single scheduled poller (500 ms interval, configurable `relay.attribution.worker.interval-ms`), retry/backoff via `OutboxPolicy` (`markRetry`, `markFailed`); failed notes surface on the console dashboard.
- No external queue/broker — MySQL is the queue.

### 5) Console Data Flow

`api/http.ts` (fetch wrapper, bearer token from pinia `auth` store in `localStorage`) → typed `api/*.ts` clients → views; URL query string is the filter state (`ConversionsView`); `useLiveStream` composable holds the SSE connection with stream tickets (`useLiveStream.ts`).

### 6) Evidence

- `backend/src/main/java/com/relay/attribution/*` (engine, worker, outbox, reversals, simulator)
- `backend/src/main/java/com/relay/click/{ClickController,ClickIdService,DedupeWindow}.java`
- `backend/src/main/resources/db/migration/V2__click.sql`, `V4__attribution.sql`
- `tag/src/relay.js`, `demo-store/app.js` (`reportSaleFromServer`)
- `backend/src/main/resources/application.yml` (worker interval, TTLs, click secret)
- `e2e/tests/journey.spec.ts`, `e2e/tests/tag-blocked.spec.ts` (whole-stack proof of the flow)
