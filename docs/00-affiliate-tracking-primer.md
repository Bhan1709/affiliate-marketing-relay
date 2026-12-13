# Primer: What affiliate/partnership tracking actually is

> Read this before the design doc. No prior marketing knowledge assumed.
> Goal: by the end you can explain, in plain English, why Relay exists and what
> every box in the architecture diagram is for.

---

## 1. The business problem

A brand ("Acme Outdoors") sells jackets. It does not have enough reach on its own.

So it recruits **partners**: a hiking blogger, a YouTube reviewer, a coupon site, a
newsletter. These partners put Acme's products in front of their audience.

The important part: **Acme does not pay for impressions or for "awareness." Acme pays
for results.** If a reader clicks the blogger's link and buys a jacket, the blogger
earns a commission (say 8% of the sale). If nobody buys, the blogger earns nothing.

This is called **performance marketing**, and the payment model is **CPA** — cost per
action (or CPS, cost per sale).

Now Acme has a bookkeeping problem:

> A sale came in for $180. Which partner earned the commission?

Answering that question, correctly and at scale, *is the entire product*. If you get it
wrong you either pay the wrong partner, pay twice, or pay nobody — and partners stop
trusting you and leave.

impact.com is the platform in the middle that makes this work for 5,000+ brands and
350,000+ partnerships. Its Tracking team owns the machinery that observes clicks and
conversions and decides who gets credit.

---

## 2. The four actors

| Actor | Who they are | What they want |
|---|---|---|
| **Brand** (advertiser) | Acme Outdoors | Sales, and confidence they only pay for real ones |
| **Partner** (publisher/creator) | The hiking blogger | Fair, timely, verifiable commission |
| **Consumer** | The reader who clicked | To land on the right product page, fast, and not be tracked creepily |
| **Network** (impact.com) | The platform | To observe everything accurately without slowing anyone down |

Our project, **Relay**, plays the network role. We are not building a shop. We are
building the thing that sits *between* the partner's link and the brand's checkout.

---

## 3. The money flow

```
Consumer pays Acme $180
        |
        |  Acme owes the partner 8% = $14.40
        v
Network records: "conversion #123 -> partner #7, payout $14.40"
        |
        v
At month end: partner #7 is owed $14.40 (minus reversals for refunds)
```

So every conversion produces two outputs:

1. a **reporting** fact ("partner 7 drove $180 of revenue"), and
2. a **financial** fact ("partner 7 is owed $14.40").

Both must be traceable. If a partner disputes a payout, we must be able to show *why*
we credited them — not just "the database says so." That single requirement is why the
design keeps a `reason_json` on every attribution and an append-only money ledger.

---

## 4. The journey of one click (the whole system in 8 steps)

This is the most important section. Everything we build is one of these steps.

```
[1] Reader is on hikingblog.com, reading a jacket review.
    The "Buy at Acme" button points to:
        https://go.acme.test/c/7fK2mQ
                              ^^^^^^^^^^
                              a tracking link, not the shop URL

[2] Reader clicks. Browser makes a GET to go.acme.test (OUR server, relay-edge).
    This is the first and most important observation point.

[3] relay-edge:
      - looks up the link -> program=Acme, partner=7
      - mints a click id  (e.g. 01J8ZK...9f.4c1a)
      - writes a row to `click`
      - responds: HTTP 302 Location: https://shop.acme.test/jackets/alpine?irclickid=01J8ZK...9f.4c1a
    (Goal: under ~20ms. The reader is waiting.)

[4] Reader lands on the Acme product page. Acme's site has our tag installed:
        <script async src="https://cdn.acme.test/tag.js"></script>
    The tag runs, reads ?irclickid=... from the URL, and stores it in a
    FIRST-PARTY cookie on shop.acme.test.

[5] The tag also fires a "pageload" beacon back to us.
    This is how we learn: the click survived the redirect and the page actually loaded.
    click survives  ->  "attributable click"
    click lost      ->  "tracking loss"

[6] Reader adds to cart, checks out, pays $180.
    Thank-you page fires:
        ire('trackConversion', { orderId: 'ORD-991', amount: 180, currency: 'USD', items: [...] })

[7] relay-core receives the conversion. It is idempotent (retries are normal on the
    web). It writes the conversion + an outbox row in ONE transaction, returns 202,
    and lets a background worker do the thinking.

[8] The worker runs attribution:
      - find eligible clicks for this visitor within the referral window (e.g. 30 days)
      - apply the credit policy (last click / first click / last-to-cart)
      - pick exactly one winner
      - write `attribution` (with the full reasoning) + a CREDIT row in `action_ledger`
      - mark the conversion ATTRIBUTED and push it to the live console over SSE
```

That is the product. A `302`, a small script, an idempotent `POST`, and a decision.

---

## 5. Vocabulary you will need

| Term | Meaning | Where it lives in Relay |
|---|---|---|
| **Click ID** | Unique id for one observed click. impact.com calls it `irclickid` (`im_ref` in some integrations). | `click.click_id`, `?irclickid=` |
| **Tracking link** | The partner-specific URL that redirects to the brand, carrying the click id. | `tracking_link`, `GET /c/{token}` |
| **Conversion / Action** | The thing we pay for: a sale, a lead, a signup. | `conversion` |
| **Event type / Action tracker** | A configured definition of a conversion ("Online Sale", "Newsletter Signup") with a default payout. | `event_type` |
| **Attribution** | Deciding which partner gets credit for a conversion. | `attribution` |
| **Credit policy** | The rule used to pick the winner. Last click is the default in the industry. | `program.default_credit_policy` |
| **Referral window** | How long after a click a conversion can still be credited (e.g. 30 days). | `program.referral_window_days` |
| **Payout / Commission** | Money owed to the partner for a credited conversion. | `attribution.payable_amount` |
| **Reversal** | Crediting back a payout, usually because of a refund. | `action_ledger` REVERSAL |
| **First-party cookie** | A cookie set on the *brand's own* domain, not a third party's. Survives Safari/ITP and Chrome's cookie changes. | `relay-tag` |
| **UTT** | Universal Tracking Tag — impact.com's name for its embeddable script. Our `relay-tag` is the same idea. | `relay-tag` |
| **Tracking efficacy** | attributable clicks ÷ initiated clicks. A health score for the integration. | efficacy report |
| **Postback** | Server-to-server notification, e.g. we tell the partner "you were credited." | stretch goal |
| **Tracking loss** | Clicks that never became attributable — ad blockers, slow tags, bounces. | the gap in the efficacy report |

Note on the two click-id names: impact.com's tag has used both `irclickid` and
`im_ref`. We standardise on **`irclickid`** in our code, because that is what the
public integration docs describe for landing-page capture.

---

## 6. Why this is genuinely hard (and therefore why it's a good portfolio project)

These seven problems are the reason the role exists. Each one becomes a feature.

| # | Problem | What we do about it |
|---|---|---|
| 1 | **Volume.** Billions of clicks/year. The redirect is on the critical path of a purchase. | Stateless service, indexed lookups, no work in the hot path beyond one insert. Measure p99. |
| 2 | **Browsers are hostile.** Third-party cookies are dying. Ad blockers eat scripts. | First-party cookie on the brand's domain, plus a custom tracking domain. Efficacy dashboard measures the loss. |
| 3 | **Duplicates are normal.** Users double-click, refresh, retry, and browsers fire beacons twice. | Two different mechanisms: a **dedupe window** for clicks, an **idempotency key** for conversions. |
| 4 | **Events arrive out of order.** A conversion can be POSTed before the click row is visible, or twice. | Outbox + worker + deterministic retry, no `@Async` fire-and-forget. |
| 5 | **Money must be explainable.** A partner disputes a credit. | Every decision stores its inputs and reasoning; the money side is append-only. |
| 6 | **Fraud.** Fake clicks, forged click ids, cookie stuffing, click farms. | Signed click ids, bot heuristics, velocity rules, replay rejection. |
| 7 | **Privacy law.** GDPR/CCPA. Raw emails and IPs are liabilities. | Consent gate before any cookie; hash identifiers; never log PII. |

If you can talk about these seven things in an interview, you sound like someone who
has thought about the domain rather than someone who followed a tutorial.

---

## 7. Where impact.com's products fit (so you can speak to it)

impact.com sells one platform with three products. All three sit on the *same*
tracking/attribution core we are building:

- **Performance** — classic affiliate: publishers, coupon sites, content sites.
- **Creator** — influencers; compensation may be per post *and* per sale.
- **Advocate** — existing customers referring friends (referral programs).

Their differentiators are exactly the hard parts above: a first-party Universal
Tracking Tag, server-to-server API tracking, a cross-device identity graph, and
"tracking efficacy" reporting. Our project mirrors that shape at 1/10000th the scale —
which is the point. We are not cloning their product; we are demonstrating we
understand the problems it solves.

---

## 8. If you remember only three things

1. **A click is a promise; a conversion is the bill.** The click says "partner 7 sent
   you this visitor." The conversion says "that visitor paid." Attribution is just
   matching the bill to the promise, with rules.
2. **The redirect and the tag are on someone else's critical path.** Every millisecond
   and every kilobyte is a product decision, not an implementation detail.
3. **Correctness here means money.** Idempotency, deduplication, and an auditable
   reason for every decision are not polish — they are the requirement.
