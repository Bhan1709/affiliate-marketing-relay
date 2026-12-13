# Relay — Design Document

**A miniature partnership-tracking platform: click ingestion, conversion attribution,
and the console that configures and observes it.**

| | |
|---|---|
| Status | Draft v1 — pre-implementation |
| Owner | (you) |
| Stack | Java 21 · **Spring Boot 4.2.0** (Spring Framework 7.1, Jackson 3) · MySQL 8.4 · Flyway 12 · Vue 3 + Vite + TypeScript |
| Repo | `D:\impact\affiliate-marketing-relay` — verified toolchain and commands in [`03-environment.md`](./03-environment.md) |
| Read first | [`00-affiliate-tracking-primer.md`](./00-affiliate-tracking-primer.md) |
| Companion | [`02-learning-map.md`](./02-learning-map.md) — which framework features each milestone teaches |

---

## 0. One-paragraph summary

Relay records **clicks** (a partner's link sends a visitor to a brand's site) and
**conversions** (the visitor buys something), then decides which partner gets **credit**
and how much **money** they are owed — with a full, replayable reason for every
decision. It also serves the **embeddable JavaScript tag** that brand sites install, and
a **Vue console** where an operator configures event types and tracking links, watches
events arrive live, simulates attribution rules, and monitors **tracking efficacy**.

Everything in this document exists to serve one sentence: *"pay the right partner the
right amount, and be able to prove it."*

---

## 1. Goals and non-goals

### Goals (in priority order)

1. A **correct, idempotent** click → conversion → attribution → payout pipeline.
2. A **real embeddable JS library** with production-shaped constraints (size budget,
   async loading, first-party identity, consent, SPA support, no global pollution).
3. **Server-side configuration UI** — the "screens that drive backend data processing"
   from the job description.
4. **Explainability**: every attribution stores the candidates it considered and why it
   chose the winner.
5. **Operational honesty**: real numbers for redirect latency, tag size, ingestion
   throughput — measured, not claimed.

### Non-goals (deliberately cut, and I will say so in the README)

- Multi-tenant billing, invoices, tax. We compute an owed amount and a ledger entry;
  we do not move money.
- Real fraud ML. We implement deterministic heuristics only.
- Kafka/Redis/Kubernetes clusters. The seams exist; the infrastructure does not.
- A polished brand-facing marketing site. The demo shop is a fixture, not a product.
- Full OAuth/SSO. JWT with a local user table is enough to demonstrate the security model.

---

## 2. Context: who talks to what

```
        ┌──────────────┐   reads review, clicks link
        │  Consumer    │──────────────────────────────┐
        └──────────────┘                              │
                                                      ▼
   ┌────────────────┐  1. GET /c/{token}   ┌─────────────────────┐
   │ Partner site   │─────────────────────▶│  relay-edge         │
   │ (blog/coupon)  │     302 + click id   │  (Spring Boot)      │
   └────────────────┘◀─────────────────────└──────────┬──────────┘
                                                      │ insert click
   ┌────────────────┐  2. tag.js + beacons  ┌─────────▼──────────┐
   │ Brand site     │─────────────────────▶│  relay-core        │
   │ (demo-store)   │  3. POST conversion   │  (Spring Boot)     │
   │  + relay-tag   │                       └─────────┬──────────┘
   └────────────────┘                                 │ outbox
                                                      ▼
                                            ┌─────────────────────┐
                                            │ attribution worker  │
                                            └─────────┬──────────┘
   ┌────────────────┐   4. JWT REST + SSE    ┌─────────▼──────────┐
   │ Operator       │─────────────────────▶│  relay-console      │
   │ (you)          │                       │  (Vue 3)            │
   └────────────────┘                       └─────────────────────┘
```

---

## 3. Architecture decision: modular monolith, two logical services

**Decision.** One Maven reactor, one Spring Boot application, **one MySQL database**, but
packages that mirror the eventual service split:

```
com.relay
├── catalog      program, partner, event_type, tracking_link   (admin CRUD)
├── click        redirect, click id minting, dedupe            (public, hot path)
├── tag          beacon endpoints: /pageload, /conversions      (public, CORS)
├── attribution  pure domain logic + outbox worker              (background)
├── reporting    efficacy, partner leaderboard, event feed      (admin read)
├── identity     admin_user, JWT issuing/validation, RBAC
└── shared       money, ids, errors, time, hashing
```

**Why not microservices?**

- The interesting difficulty here is *domain* correctness (idempotency, attribution
  rules, money), not service discovery. Splitting early adds operational noise that
  hides the substance.
- One database means attribution logic can be reasoned about with real transactions
  instead of eventual-consistency guesswork.
- At portfolio scale, two deployables would be two things to keep alive for no gain.

**Why the boundary still matters.** The package boundary is enforced by Spring
modularity conventions: `click` and `tag` may not call `catalog` repositories directly;
they go through a small port interface (`TrackingLinkLookup`, `ProgramConfigPort`).
That way the split is mechanical later.

**Documented split trigger** (this is the judgment interviewers look for): if redirect
traffic exceeded ~2k rps or the click path needed a different failure mode (a degraded
admin console must never take down redirects), I would extract `click` into its own
deployable with its own connection pool, cache tracking links, and serve reads from a
replica. Until then, the coupling buys simplicity.

**Alternatives considered**

| Option | Why rejected |
|---|---|
| Microservices from day one | Operational cost, distributed-transaction complexity, nothing to demonstrate but YAML |
| Single "controller + service + repository" CRUD app | No service boundaries, no async story, reads like a tutorial |
| Node/Express backend | The job is Java/Spring; the point is to demonstrate that stack |
| Kafka for the event bus | Unjustified infrastructure; MySQL outbox gives the same guarantee at this scale |

---

## 4. The click path, precisely

### 4.1 Link format

```
https://go.acme.test/c/{token}?sub1={partnerCampaign}&sub2={creative}
```

- `token` is a short public identifier (12 chars, base62) → `tracking_link.token`.
- `sub1..sub3` are opaque partner-supplied labels, stored on the click for reporting.
- An optional `u=` destination override is **allowlisted** per program (open redirects
  are an instant security fail).

### 4.2 Click ID

Format: `<base62-ulid>.<6-char-hmac>`

- **ULID** because it is lexicographically sortable and time-ordered — good for a
  table that is written constantly and read by time range.
- **HMAC-SHA256 truncated to 6 chars**, keyed with a server secret, over
  `ulid|programId|partnerId`.
- Why sign at all: the conversion endpoint accepts a click id from the browser. Without
  a signature, anyone can POST a conversion against a guessed or invented click id and
  manufacture a payout. Signature verification is a constant-time check that rejects
  garbage *before* a database lookup, and it makes forged credits expensive.

### 4.3 Hot path rules

The redirect runs in the tightest loop in the system, so:

- Exactly **one indexed SELECT** (tracking link by token, served from a small Caffeine
  cache) and **one INSERT** (the click). No joins, no business logic.
- **Do not block on the conversion pipeline.** Everything after the insert is async.
- **Fail open.** If the click insert fails, still redirect the visitor to the merchant.
  A lost click is a business problem; a broken purchase is a customer problem. Log and
  move on.
- Bots are recorded with `is_bot=1` rather than dropped, so fraud analysis can see them;
  attribution filters them out.

### 4.4 Deduplication (click side)

impact.com's documented behaviour: multiple clicks on the same link by the same visitor
within a **rolling 30-minute window** count as one click, and each new click resets the
window.

Two honest implementations:

| Approach | Pros | Cons |
|---|---|---|
| **Bucketed unique index** `(program_id, partner_id, visitor_key, floor(epoch/1800))` | Pure SQL, atomic, no extra infra, survives restarts | Only approximates a rolling window; a click at 29:59 and one at 30:01 look like two clicks |
| **Redis `SET NX EX 1800`** keyed on the visit, re-`EXPIRE` on each click | True rolling window, trivially fast | Extra infrastructure and a second source of truth |

**MVP: bucketed unique index.** On `DuplicateKeyException` we select the existing click
and reuse its `click_id`, so the visitor's landing page and cookie stay consistent.
The README states the approximation explicitly and names Redis as the upgrade. This is
the kind of tradeoff worth articulating out loud rather than hiding.

`visitor_key` is **not** a user id. It is a SHA-256 hash of (a) our first-party cookie
value if present, else (b) a hash of coarse request attributes. No raw PII is stored.

---

## 5. Data model (MySQL 8, InnoDB, utf8mb4)

Money rule: **`DECIMAL(18,4)` everywhere. Never `FLOAT`/`DOUBLE`.** Binary floating
point cannot represent cents and will eventually make a payout wrong by a fraction that
someone has to reconcile by hand.

Timestamps are `DATETIME(3)` in **UTC**; conversion to local time happens in the UI.

### 5.1 Catalog

```sql
CREATE TABLE program (
  id                     BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  name                   VARCHAR(120)  NOT NULL,
  slug                   VARCHAR(60)   NOT NULL UNIQUE,
  tracking_domain        VARCHAR(190)  NOT NULL,   -- go.acme.test
  site_domain            VARCHAR(190)  NOT NULL,   -- shop.acme.test
  referral_window_days   INT UNSIGNED  NOT NULL DEFAULT 30,
  default_credit_policy  ENUM('LAST_CLICK','FIRST_CLICK','LAST_TO_CART')
                         NOT NULL DEFAULT 'LAST_CLICK',
  currency_code          CHAR(3)       NOT NULL DEFAULT 'USD',
  created_at             DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
) ENGINE=InnoDB;

CREATE TABLE partner (
  id          BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  program_id  BIGINT UNSIGNED NOT NULL,
  name        VARCHAR(120) NOT NULL,
  slug        VARCHAR(60)  NOT NULL,
  status      ENUM('ACTIVE','PAUSED','DECLINED') NOT NULL DEFAULT 'ACTIVE',
  UNIQUE KEY uq_partner_slug (program_id, slug),
  CONSTRAINT fk_partner_program FOREIGN KEY (program_id) REFERENCES program(id)
) ENGINE=InnoDB;

CREATE TABLE event_type (
  id               BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  program_id       BIGINT UNSIGNED NOT NULL,
  name             VARCHAR(80)  NOT NULL,   -- "Online Sale"
  kind             ENUM('SALE','LEAD','SIGNUP','CART') NOT NULL,
  default_payout   DECIMAL(18,4) NOT NULL DEFAULT 0,
  payout_currency  CHAR(3)      NOT NULL DEFAULT 'USD',
  UNIQUE KEY uq_event_name (program_id, name),
  CONSTRAINT fk_event_program FOREIGN KEY (program_id) REFERENCES program(id)
) ENGINE=InnoDB;

CREATE TABLE tracking_link (
  id               BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  program_id       BIGINT UNSIGNED NOT NULL,
  partner_id       BIGINT UNSIGNED NOT NULL,
  event_type_id    BIGINT UNSIGNED NOT NULL,
  token            CHAR(12)     NOT NULL UNIQUE,   -- /c/{token}
  destination_url  VARCHAR(2048) NOT NULL,
  campaign         VARCHAR(120) NULL,
  active           TINYINT(1)   NOT NULL DEFAULT 1,
  created_at       DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  KEY idx_link_partner (partner_id),
  CONSTRAINT fk_link_program FOREIGN KEY (program_id) REFERENCES program(id),
  CONSTRAINT fk_link_partner FOREIGN KEY (partner_id) REFERENCES partner(id)
) ENGINE=InnoDB;
```

### 5.2 Click side

```sql
CREATE TABLE click (
  id                BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  click_id          CHAR(38)     NOT NULL,          -- ulid + '.' + hmac
  program_id        BIGINT UNSIGNED NOT NULL,
  partner_id        BIGINT UNSIGNED NOT NULL,
  tracking_link_id  BIGINT UNSIGNED NOT NULL,
  visitor_key       CHAR(64)     NOT NULL,          -- hash, never raw PII
  destination_url   VARCHAR(2048) NOT NULL,
  referer           VARCHAR(1024) NULL,
  user_agent        VARCHAR(512)  NULL,
  ip_hash           CHAR(64)      NULL,
  device_type       ENUM('DESKTOP','MOBILE','TABLET','BOT','UNKNOWN')
                    NOT NULL DEFAULT 'UNKNOWN',
  sub1              VARCHAR(120) NULL,
  sub2              VARCHAR(120) NULL,
  sub3              VARCHAR(120) NULL,
  is_bot            TINYINT(1)   NOT NULL DEFAULT 0,
  attributable      TINYINT(1)   NOT NULL DEFAULT 0, -- set when a pageload matches
  dedupe_bucket     BIGINT UNSIGNED NOT NULL,        -- floor(epochSeconds / 1800)
  occurred_at       DATETIME(3)  NOT NULL,

  UNIQUE KEY uq_click_id     (click_id),
  UNIQUE KEY uq_click_dedupe (program_id, partner_id, visitor_key, dedupe_bucket),
  KEY idx_click_window (program_id, occurred_at),
  KEY idx_click_visitor (program_id, visitor_key, occurred_at)
) ENGINE=InnoDB;

CREATE TABLE pageload (
  id           BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  program_id   BIGINT UNSIGNED NOT NULL,
  click_id     CHAR(38)   NULL,
  visitor_key  CHAR(64)   NOT NULL,
  url          VARCHAR(2048) NOT NULL,
  referer      VARCHAR(1024) NULL,
  occurred_at  DATETIME(3) NOT NULL,
  KEY idx_pageload_program (program_id, occurred_at),
  KEY idx_pageload_visitor (program_id, visitor_key, occurred_at)
) ENGINE=InnoDB;
```

`idx_click_visitor` is the index the attribution query depends on. The sequence
(program, visitor, time) matches the predicate order: *this program, this visitor,
in this window*.

### 5.3 Conversion side

```sql
CREATE TABLE conversion (
  id            BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  program_id    BIGINT UNSIGNED NOT NULL,
  event_type_id BIGINT UNSIGNED NOT NULL,
  order_ref     VARCHAR(64)   NOT NULL,          -- brand's order id
  click_id      CHAR(38)      NULL,              -- direct path
  visitor_key   CHAR(64)      NULL,              -- cross-device / fallback path
  amount        DECIMAL(18,4) NOT NULL DEFAULT 0,
  currency_code CHAR(3)       NOT NULL,
  occurred_at   DATETIME(3)   NOT NULL,          -- when it happened on the brand's side
  received_at   DATETIME(3)   NOT NULL,          -- when we saw it
  status        ENUM('PENDING','ATTRIBUTED','REJECTED','REVERSED','DUPLICATE')
                NOT NULL DEFAULT 'PENDING',
  source        ENUM('TAG','S2S','IMPORT') NOT NULL DEFAULT 'TAG',
  raw_payload   JSON NULL,
  UNIQUE KEY uq_conversion_idem (program_id, event_type_id, order_ref),
  KEY idx_conv_status (status, received_at),
  KEY idx_conv_window (program_id, occurred_at)
) ENGINE=InnoDB;

CREATE TABLE conversion_item (
  id            BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  conversion_id BIGINT UNSIGNED NOT NULL,
  sku           VARCHAR(40)  NOT NULL,
  category      VARCHAR(64)  NULL,
  quantity      INT UNSIGNED NOT NULL,
  unit_price    DECIMAL(18,4) NOT NULL,
  KEY idx_item_conversion (conversion_id),
  CONSTRAINT fk_item_conversion FOREIGN KEY (conversion_id)
    REFERENCES conversion(id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE attribution (
  id             BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  conversion_id  BIGINT UNSIGNED NOT NULL UNIQUE,
  partner_id     BIGINT UNSIGNED NOT NULL,
  click_id       CHAR(38)     NOT NULL,
  rule           ENUM('LAST_CLICK','FIRST_CLICK','LAST_TO_CART') NOT NULL,
  window_days    INT UNSIGNED NOT NULL,
  payable_amount DECIMAL(18,4) NOT NULL,
  decided_at     DATETIME(3)  NOT NULL,
  reason_json    JSON         NOT NULL,   -- candidates + why the winner won
  CONSTRAINT fk_attr_conversion FOREIGN KEY (conversion_id) REFERENCES conversion(id)
) ENGINE=InnoDB;

CREATE TABLE action_ledger (
  id            BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  program_id    BIGINT UNSIGNED NOT NULL,
  partner_id    BIGINT UNSIGNED NOT NULL,
  conversion_id BIGINT UNSIGNED NOT NULL,
  entry_type    ENUM('CREDIT','REVERSAL','ADJUSTMENT') NOT NULL,
  amount        DECIMAL(18,4) NOT NULL,        -- signed
  currency_code CHAR(3)       NOT NULL,
  created_at    DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  KEY idx_ledger_partner (partner_id, created_at)
) ENGINE=InnoDB;
```

**Why a ledger instead of an `owed` column on `partner`.** A balance column is a
mutable number that silently drifts and cannot answer "why is it that number?". An
append-only ledger is the source of truth; the balance is `SUM(amount)`. Reversals are
new rows, never updates. This is the same reason accounting systems work this way.

### 5.4 Async plumbing

```sql
CREATE TABLE outbox_event (
  id              BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  aggregate_type  VARCHAR(40)  NOT NULL,   -- 'conversion'
  aggregate_id    BIGINT UNSIGNED NOT NULL,
  event_type      VARCHAR(60)  NOT NULL,   -- 'conversion.received'
  payload         JSON         NOT NULL,
  status          ENUM('NEW','PROCESSING','DONE','FAILED') NOT NULL DEFAULT 'NEW',
  attempts        INT UNSIGNED NOT NULL DEFAULT 0,
  next_attempt_at DATETIME(3)  NOT NULL,
  last_error      VARCHAR(512) NULL,
  created_at      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  KEY idx_outbox_poll (status, next_attempt_at)
) ENGINE=InnoDB;

CREATE TABLE admin_user (
  id            BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  email         VARCHAR(190) NOT NULL UNIQUE,
  password_hash VARCHAR(72)  NOT NULL,     -- BCrypt
  role          ENUM('ADMIN','ANALYST') NOT NULL DEFAULT 'ANALYST',
  created_at    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
) ENGINE=InnoDB;
```

Schema is owned by **Flyway** (`V1__catalog.sql`, `V2__click.sql`, …). No
`ddl-auto=update` — the schema must be reviewable and reproducible.

---

## 6. Attribution engine

### 6.1 The interface

A pure function. No database, no clock, no Spring. Everything it needs is an argument.

```java
public interface AttributionEngine {
    AttributionDecision decide(Journey journey, CreditPolicy policy, Duration window);
}

public record Journey(
        long programId,
        Instant convertedAt,
        List<CandidateClick> clicks      // already filtered: this program, this identity
) {}

public record CandidateClick(
        String clickId,
        long partnerId,
        Instant occurredAt,
        boolean bot,
        boolean reversed,
        int linkPriority
) {}

public record AttributionDecision(
        String winningClickId,
        long partnerId,
        CreditPolicy rule,
        Duration window,
        List<RejectedCandidate> rejected
) {}
```

Purity buys three things: table-driven unit tests, a simulation endpoint that reuses the
exact production logic, and no risk of the engine quietly reading a different database
state mid-decision.

### 6.2 Eligibility (applied before the policy)

A click is a candidate only if **all** hold:

1. same `program_id`;
2. same visitor identity (matching `click_id`, or `visitor_key` for the cross-device path);
3. `occurredAt >= convertedAt - window` and `occurredAt <= convertedAt`;
4. not a bot (`is_bot = 0`);
5. not reversed, and the partner is `ACTIVE`;
6. the landing page was actually reached (`attributable = 1`) — **optional toggle**, off
   by default, so you can demo the difference between a click and an attributable click.

Rule 3's upper bound matters: a click that happens *after* the conversion must never win.
That is a real bug class in tracking systems.

### 6.3 Policies

| Policy | Winner | Business meaning |
|---|---|---|
| `LAST_CLICK` | latest eligible click | Industry default; rewards the partner closest to the purchase |
| `FIRST_CLICK` | earliest eligible click | Rewards discovery; used for long consideration cycles |
| `LAST_TO_CART` | click tied to the latest `CART` event, falling back to `LAST_CLICK` | Rewards whoever caused the add-to-cart moment |

### 6.4 Determinism (the detail that makes it trustworthy)

Ties are broken by a **fixed, documented order**: later `occurredAt` → higher
`linkPriority` → lower `partnerId`. Same inputs always produce the same winner, on every
machine, forever. Without this, "why did partner 4 win and not partner 9?" has no answer.

### 6.5 The reason payload

`reason_json` is not a log line; it is a product feature. It powers the console's
"why?" panel and the dispute conversation:

```json
{
  "policy": "LAST_CLICK",
  "windowDays": 30,
  "convertedAt": "2026-03-14T18:22:41.119Z",
  "candidateCount": 3,
  "winner": { "clickId": "01J8ZK...9f.4c1a", "partnerId": 7, "occurredAt": "2026-03-13T09:02:11.004Z" },
  "rejected": [
    { "clickId": "01J8ZA...12.9d3e", "partnerId": 9, "reason": "SUPERSEDED_BY_LATER_CLICK" },
    { "clickId": "01J8QW...77.ba71", "partnerId": 2, "reason": "OUTSIDE_REFERRAL_WINDOW" },
    { "clickId": "01J8ZZ...01.a1c0", "partnerId": 7, "reason": "BOT_TRAFFIC" }
  ]
}
```

### 6.6 Two worked examples

**Example A — the ordinary case.**
Program: 30-day window, LAST_CLICK. Clicks: partner 9 at T-10d, partner 7 at T-1d.
Conversion at T. → Winner partner 7 (later click). Partner 9 rejected as
`SUPERSEDED_BY_LATER_CLICK`. Payout: 8% × $180 = **$14.40** credited to partner 7.

**Example B — the interesting case.**
Only one click, partner 9 at T-45d, window 30 days. Conversion at T. → **No eligible
candidate.** Conversion status becomes `REJECTED`, reason `NO_ELIGIBLE_CLICK`, and
**no ledger entry is written**. This is the correct behaviour and the one that is
easiest to get wrong — a late conversion is *not* an excuse to credit the most recent
partner you happen to find.

### 6.7 Payout

```
payout = event_type.default_payout      if amount-based policy is flat
       = round(amount * commission_rate, 4)   decimal HALF_UP, per currency
```

Rounding happens **once**, at the credit step, in `BigDecimal` with an explicit
`RoundingMode`. Rounding earlier or in `double` is how pennies go missing.

---

## 7. Asynchronous processing: the outbox

**Requirement.** A conversion must be durably recorded even if the attribution worker is
down, mid-deploy, or crashes. And it must never be processed twice into two payouts.

**Naive approaches and why they fail**

| Approach | Failure |
|---|---|
| `@Async` / `@EventListener` inside the request | Crash after commit, before the listener → conversion exists, never attributed, silently |
| `@TransactionalEventListener(AFTER_COMMIT)` | Fixes the rollback problem, but a crash in the listener still loses the work; no retry, no visibility |
| Message broker | Correct, but a second stateful dependency and a dual-write problem between MySQL and the broker |

**Chosen: transactional outbox.**

```
TX {
  INSERT INTO conversion (... status=PENDING)
  INSERT INTO outbox_event (aggregate_type='conversion', aggregate_id=?, status='NEW', next_attempt_at=now())
}
COMMIT
→ 202 Accepted to the caller
```

Because both inserts share a transaction, the work item cannot exist without the
conversion or vice versa. The database *is* the queue.

**Worker loop** (every 500 ms, `@Scheduled`):

```sql
SELECT * FROM outbox_event
 WHERE status IN ('NEW','FAILED') AND next_attempt_at <= NOW(3)
 ORDER BY id
 LIMIT 20
 FOR UPDATE SKIP LOCKED;
```

`SKIP LOCKED` lets several worker threads (or later, several instances) take disjoint
batches with no coordination. On success: `status='DONE'`. On failure: increment
`attempts`, `last_error`, set `next_attempt_at = now + backoff(attempts)`, and at
`attempts >= 5` mark `FAILED` (dead-letter) so it stops poisoning the loop and shows up
in the console's health panel. Exponential backoff: 2s, 8s, 30s, 2m, 10m.

**Exactly-once?**

No — and I will say "no" rather than pretend. We get **at-least-once delivery with
idempotent processing**: `attribution.conversion_id` is `UNIQUE`, and the ledger insert
is guarded by the same transaction, so a re-delivered event cannot create a second
credit. If the worker crashes *after* commit but *before* marking the outbox row done,
the retry is harmless. That combination is what people actually mean when they say
"exactly-once" in a system like this.

---

## 8. Idempotency — three different problems with three different tools

Junior engineers often use "idempotent" to mean all three. They are not the same.

| Problem | Symptom | Mechanism |
|---|---|---|
| **Request retry** | Browser or partner resends the same conversion POST | Unique key `(program_id, event_type_id, order_ref)`; replay returns `200` + existing resource, `Idempotent-Replay: true` |
| **Accidental double click** | Two clicks 4 seconds apart | Dedupe bucket unique index (§4.4), same `click_id` reused |
| **Duplicate business event** | Brand sends a refund and a late "sale" for the same order | `conversion.status` state machine: `ATTRIBUTED → REVERSED` is legal; `REVERSED → ATTRIBUTED` is not |

The conversion endpoint never trusts the client's notion of "new". `order_ref` is the
contract, and the unique index is the enforcement. Application-level "check then insert"
is a race condition; the constraint is the truth.

---

## 9. API surface

Base: `https://go.acme.test` (edge) and `https://api.acme.test` (core).
Versioned as `/api/v1`; the tag and redirect paths are unversioned and stable forever.

### Public / browser-facing

| Method | Path | Purpose | Notes |
|---|---|---|---|
| `GET` | `/c/{token}` | Click redirect | `302`, fail-open, `<20ms` p99 target |
| `GET` | `/tag.js` | Serve the embeddable tag | Immutable, long cache, SRI hash published |
| `POST` | `/api/v1/pageload` | Landing-page beacon | Marks click `attributable=1`, enables efficacy |
| `POST` | `/api/v1/conversions` | Conversion ingestion | `202`, idempotent, HMAC-signed or origin-allowlisted |

Ingestion CORS: `Access-Control-Allow-Origin` is echoed **only** for an origin registered
on the program. Never `*`, because the endpoint writes money-adjacent data.

### Console (JWT required)

| Method | Path | Purpose |
|---|---|---|
| `POST` | `/api/v1/auth/login` | Email + password → JWT |
| `GET/POST` | `/api/v1/programs` | Program config (policy, window) |
| `GET/POST` | `/api/v1/partners` | Partner management |
| `GET/POST` | `/api/v1/event-types` | Conversion definitions + payout |
| `GET/POST` | `/api/v1/links` | Tracking link creation (returns copyable link + tag snippet) |
| `GET` | `/api/v1/conversions` | Filter by status/program/date |
| `GET` | `/api/v1/conversions/{id}` | Detail incl. `reason_json` |
| `GET` | `/api/v1/reports/efficacy` | initiated vs attributable by day |
| `GET` | `/api/v1/reports/partners` | Leaderboard + owed balance |
| `POST` | `/api/v1/simulations/attribution` | Run the real engine over a synthetic journey |
| `GET` | `/api/v1/stream/events` | SSE live feed |

Error shape is uniform (RFC 7807 `application/problem+json`):

```json
{ "type": "https://relay.dev/errors/duplicate-order",
  "title": "Duplicate order reference",
  "status": 409,
  "detail": "order_ref ORD-991 already exists for event type 3",
  "instance": "/api/v1/conversions" }
```

---

## 10. The embeddable tag (`relay-tag`)

This is the part most candidates skip, and the JD calls it out explicitly: *"third-party
JavaScript libraries or widgets embedded on external websites."* It deserves real
engineering care because it runs inside someone else's page, on their critical path,
where a mistake damages *their* conversion rate.

### 10.1 The loader pattern

```html
<script>
  (function (w, d, s, u) {
    if (w.ire && w.ire.v) return;
    var q = function () { (w.ire.q = w.ire.q || []).push(arguments); };
    q.v = 1; w.ire = q;
    var e = d.createElement(s); e.async = 1; e.src = u;
    d.head.appendChild(e);
  })(window, document, 'script', 'https://cdn.acme.test/tag.js');
</script>
```

Why a queue shim: the page may call `ire('identify', …)` before the 8 KB script has
finished downloading. Calls land in an array; the real script drains it on load. No lost
calls, no `DOMContentLoaded` dependency, no blocking. (This is exactly the shape of
impact.com's own UTT loader.)

### 10.2 Public API

```js
ire('identify', { customerId, customerEmailSha1, customProfileId });
ire('trackConversion', { orderId, amount, currency, items: [...] });
ire('generateClickId', function (clickId) { /* … */ });
ire('setConsent', { analytics: true });
```

Same verbs as impact.com's tag, because the domain dictates them.

### 10.3 Non-negotiable constraints

| Constraint | Target | Why |
|---|---|---|
| Gzipped size | **< 10 KB** | It competes with the brand's own JS on their LCP path |
| Load | `async`, deferred, never blocking | A slow tag must not delay the shop |
| Cache | hashed filename, `immutable`, 1 year, CDN | Versioned files, instant invalidation by changing the name |
| Globals | exactly one (`window.ire`), no prototype mutation | Do not collide with the host page |
| Identity | first-party cookie on the brand's domain + `localStorage` fallback | Third-party cookies are dead; ITP/Safari survival |
| Consent | **no cookie written** until `setConsent` / consent-mode signal | GDPR/CCPA; a tag that tracks before consent is a legal liability |
| DOM safety | `textContent` only, never `innerHTML` with remote data | XSS: the tag must not become an injection vector on a customer's site |
| Unload | `navigator.sendBeacon` + `fetch(..., {keepalive:true})` | Survive the navigation away from the thank-you page |
| SPA | patch `pushState`/`replaceState` + `popstate` | One snippet must work on a React/Vue storefront with client routing |

### 10.4 Conversion delivery guarantees

Beacons can be lost (ad blocker, tab closed, network). So the design has **two paths**:

1. **Browser (tag)** — fast, zero integration effort, best-effort.
2. **Server-to-server (S2S)** — the brand's backend POSTs the same conversion with an
   HMAC signature. Authoritative, immune to blockers.

Both write to the same idempotency key, so the browser firing plus the server firing is
**not** a double payout — the second is a replay. That answer ("we accept both and
dedupe on order_ref") is precisely the production reality of this domain.

### 10.5 Tooling

esbuild or Rollup, no framework, no polyfills beyond what is needed. TypeScript for
types only, minified away. A size check in CI fails the build if the bundle exceeds the
budget — because "we care about performance" is only credible if it is enforced.

---

## 11. The console (`relay-console`)

Vue 3, `<script setup>`, TypeScript, Vite, Pinia, Vue Router. Deliberately **no component
library**: hand-rolled CSS shows actual front-end skill and keeps the bundle honest.

### Screens

| Screen | Purpose | Framework skills demonstrated |
|---|---|---|
| **Login** | JWT auth, token storage, route guard | Router guards, Pinia auth store, 401 interceptor |
| **Dashboard** | Efficacy chart, clicks vs conversions, dead-letter count | Computed/derived state, chart from a plain SVG or lightweight lib |
| **Event Types** | CRUD conversion definitions + payout | Forms, validation, optimistic update rollback |
| **Tracking Links** | Create a link, copy URL + tag snippet | Clipboard API, code block component |
| **Live Inspector** | SSE stream of clicks/conversions as they happen | `EventSource`, lifecycle cleanup on unmount |
| **Conversions** | Filterable table + detail drawer | Query params as state, pagination, empty/error states |
| **Attribution Simulator** | Sliders for policy + window, seeded journey, live winner | Pure client-side re-implementation of the rules, or call the API |
| **Why Panel** | Renders `reason_json` for one conversion | Data visualisation of a decision, not just a JSON dump |

### Two implementation details worth knowing

**SSE cannot send an `Authorization` header.** `EventSource` has no header support. So the
stream endpoint takes a **short-lived, single-purpose stream token** in the query string
(60 s TTL, scope `stream:read`), minted by a normal authenticated call. Putting the long
lived JWT in a URL would leak it into logs and browser history.

**Query params are the source of truth for filters.** The Conversions page reads
`?status=ATTRIBUTED&page=2` from the router, not from local component state. That makes
every view shareable and the back button behave correctly — a small thing that separates
a demo from an application.

---

## 12. Security

The JD names JWT, XSS, and SQL injection explicitly, so each gets a concrete answer.

| Threat | Mitigation | Where |
|---|---|---|
| **Credential theft / session hijack** | BCrypt hashes, JWT HS256 with a short TTL, `Authorization: Bearer`, no token in `localStorage` beyond what a demo needs (documented tradeoff; httpOnly cookie + CSRF would be the production choice) | `identity` |
| **Privilege escalation** | Role claim checked at the controller (`@PreAuthorize`), not in the UI | `identity` |
| **SQL injection** | `JdbcTemplate` with `?` parameters only; **zero** string-concatenated SQL; a checkstyle/ArchUnit rule forbids `Statement` | `shared`, all repos |
| **XSS in the console** | Vue escapes interpolation by default; `v-html` is banned by lint rule; user-supplied URLs rendered as text | `relay-console` |
| **XSS / DOM injection from the tag** | `textContent`, URL allowlisting, no `eval`, no `innerHTML` with remote data | `relay-tag` |
| **Forged conversions / fake clicks** | HMAC-signed click ids; origin allowlist; per-program ingestion key; replay rejected by unique key | `click`, `tag` |
| **Open redirect** | Destination override validated against the program's allowlist | `click` |
| **Click fraud** | Bot heuristics at ingest, velocity rule (>N clicks/visitor/minute → flag), `is_bot` excluded from attribution | `click`, `attribution` |
| **PII leakage** | Emails SHA-256 hashed, IP truncated-hashed, no PII in logs, `raw_payload` retains only what is needed | everywhere |
| **CSRF** | Stateless JWT in a header is not auto-attached by browsers → not CSRF-able; if a cookie is used, `SameSite=Lax` + CSRF token | `identity` |
| **Cookie scope** | `HttpOnly; Secure; SameSite=Lax` — **Lax, not Strict**, because `Strict` drops the cookie on the first cross-site navigation from the partner's site, which would break click attribution | `relay-tag` |
| **Transport** | HTTPS everywhere, HSTS; local dev uses a local CA or `localhost` | infra |

### The custom tracking domain (a domain insight worth explaining)

There is an architectural reason impact.com pushes brands onto `go.acme.test` instead of
`impact.com`: if ingestion happens on a domain the brand controls, the cookie is
**first-party**, survives Safari's ITP and Chrome's third-party cookie removal, and the
tag's requests are not classified as cross-site tracking. Our demo runs them on different
ports, so CORS is needed — and that gap is itself a teaching point to show in the README.

---

## 13. Reporting: tracking efficacy

`initiated clicks` = clicks we recorded at the edge.
`attributable clicks` = clicks that came back with a `pageload`, i.e. the tag actually
ran on the landing page.
`efficacy = attributable / initiated`.

```sql
SELECT DATE(occurred_at)                AS day,
       COUNT(*)                         AS initiated,
       SUM(attributable)                AS attributable,
       ROUND(100 * SUM(attributable) / COUNT(*), 2) AS efficacy_pct
FROM click
WHERE program_id = ?
  AND occurred_at >= ? AND occurred_at < ?
  AND is_bot = 0
GROUP BY DATE(occurred_at)
ORDER BY day;
```

Partner leaderboard with owed balance:

```sql
SELECT p.name,
       COUNT(DISTINCT a.conversion_id)          AS attributed_conversions,
       SUM(l.amount)                            AS owed
FROM partner p
LEFT JOIN attribution a   ON a.partner_id = p.id
LEFT JOIN action_ledger l ON l.partner_id = p.id
WHERE p.program_id = ?
GROUP BY p.id, p.name
ORDER BY owed DESC;
```

The gap between `initiated` and `attributable` is the product's honesty: it makes tracking
loss visible instead of pretending every click was observed. This is impact.com's own
north-star metric, and having it in a portfolio project signals domain literacy.

---

## 14. Testing strategy

| Layer | Tool | What it proves |
|---|---|---|
| Attribution rules | JUnit 5, parameterised | 3 policies × (empty, one, many, tied, out-of-window, future-dated, bot) — table-driven, no Spring |
| Repositories / SQL | Testcontainers MySQL 8 | The real dialect, real constraints, real `SKIP LOCKED` |
| APIs | `@SpringBootTest` + MockMvc | Status codes, problem+json shape, 401/403, validation errors |
| Idempotency | Integration | Same `order_ref` twice → one conversion, one ledger row |
| Outbox | Integration | Kill worker mid-flight → retry → exactly one credit |
| Tag | Vitest + jsdom | `irclickid` capture, queue-before-load, consent gate, SPA route change, size budget |
| End-to-end | Playwright | Click a link → land → buy → see the conversion attributed in the console |
| Load | k6 | `/c/{token}` p99 and throughput; published in the README |
| Security | OWASP ZAP baseline in CI | No obvious injection/XSS on the console API |

**The demo test I care most about:** Playwright blocks the tag script, completes the
purchase, and asserts the efficacy report shows a drop — i.e. tracking loss is proven,
not described.

---

## 15. Build, run, ship

Target state. Items marked *(later)* do not exist yet.

```
D:\impact\affiliate-marketing-relay\        ← git repo root; base package com.relay.backend
├── backend/                     Maven wrapper (./mvnw), Java 21, Spring Boot 4.2.0
│   └── src/main/java/com/relay/backend/{catalog,click,tag,attribution,reporting,identity,shared}
├── tag/                         esbuild bundle → dist/tag.js            (later)
├── console/                     Vue 3 + Vite + TS                      (later)
├── demo-store/                  fixture shop + chaos panel             (later)
├── infra/
│   ├── docker-compose.yaml      mysql:8.4, container `relay-mysql`
│   ├── Caddyfile                local domains + TLS, tag caching       (later)
│   └── k6/click-load.js                                                (later)
├── docs/                        primer, design, learning map, environment
├── mise.toml                    temurin-21, maven, node (pinned)
├── .gitattributes               LF for mvnw / *.sh / *.sql
└── .github/workflows/ci.yml     build → test → size-budget → zap       (later)
```

Maven must be run **from `backend\`**. Running it one directory up gives
`No plugin found for prefix 'spring-boot'`, which looks like a missing plugin but is
really a missing POM — see [`03-environment.md`](./03-environment.md).

```bash
cd D:/impact/affiliate-marketing-relay/backend
./mvnw spring-boot:run          # Git Bash
.\mvnw.cmd spring-boot:run      # PowerShell
```

Flyway applies `db/migration` (schema) plus, under the default `local` profile,
`db/dev` (demo seed: one program, three partners, three event types, two links).

Ship path (optional stretch): backend to Cloud Run (min-instances 1), tag to a GCS
bucket behind Cloud CDN with immutable headers, console as static hosting. Everything
behind HTTPS so cookies behave realistically.

---

## 16. Milestones

Each milestone ends with something demonstrateable. No milestone is "set up the project".

| Week | Milestone | Demo you can show |
|---|---|---|
| 1 | Schema + catalog + click redirect + click id signing | Paste a link, watch a 302, see the click row with a valid signed id; a duplicate click in the same window is deduped |
| 2 | Tag + pageload + conversion ingestion + idempotency | Install the tag on the demo shop, buy something, see one conversion despite two POSTs; efficacy number moves |
| 3 | Outbox worker + attribution engine + reason payload | A refund reverses the ledger; the "why" panel explains a 3-click journey |
| 4 | Vue console (all screens) + reports + SSE | Configure an event type, create a link, watch events stream in, simulate a policy change |
| 5 (stretch) | Load test, CI, deploy, postbacks | Published p99, green pipeline, live URL, signed postback to a mock partner endpoint |

If time compresses, cut in this order: postbacks → deploy → simulator → SSE. Never cut
idempotency, the reason payload, or the efficacy report — they are the argument.

---

## 17. Risks and tradeoffs (state these before anyone asks)

| Risk | Mitigation / honest position |
|---|---|
| Dedupe bucket ≠ true rolling window | Documented; Redis upgrade path named; boundary error is bounded at ≤30 min |
| Single database couples click and admin load | Read replica and edge extraction are the documented next step, triggered by measured rps |
| Browser beacons are lossy | S2S path exists; efficacy metric quantifies the loss instead of hiding it |
| No true cross-device identity | `visitor_key` is a placeholder; a real identity graph is a product in itself |
| JWT in `localStorage` | Acceptable for a demo; production answer is httpOnly + refresh rotation, stated explicitly |
| No multi-tenancy isolation | Single-tenant schema; every table is already `program_id`-scoped, so RLS is a later addition |
| Heuristic "fraud detection" is not ML | Deliberate; deterministic rules are testable and explainable, which is the point |

---

## 18. Questions this project lets me answer in an interview

1. Why does the redirect fail open, and what does that cost you?
2. Dedupe window vs. idempotency key — why not one mechanism for both?
3. Why an outbox instead of `@TransactionalEventListener`?
4. What does "exactly-once" actually mean here, and where is the residual duplicate window?
5. Why is the tag first-party, and what breaks on Safari without it?
6. How do you stop a forged conversion from manufacturing a payout?
7. Which index does attribution depend on, and what does `EXPLAIN` show?
8. Why `DECIMAL` and not `double`, and where exactly do you round?
9. What happens when a conversion arrives before its click row is committed?
10. How would you split this into services, and what metric would trigger it?

---

## 19. Open questions

- [ ] Commission rate: flat `default_payout` per event type, or percentage of `amount`?
      (Lean: both, with `payout_type` on `event_type` — but confirm before Milestone 2.)
- [ ] Does the demo need two brands (multi-program) to make the console interesting, or is
      one program with three partners enough? (Lean: one program, three partners, one
      extra paused program for the switcher.)
- [ ] Cross-device: implement `visitor_key` fallback in v1, or defer entirely? (Lean:
      defer, document.)
