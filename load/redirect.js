/**
 * k6 load test for Relay's hot paths.
 *
 * Two scenarios run side by side, like real traffic would:
 *
 *   redirect — GET /c/{token}: the write path. Every request mints a signed
 *              click ID, INSERTs a click row (dedupe-checked), and answers 302.
 *   tag      — GET /tag.js: the read path. Serve the static tag from the jar.
 *
 * Each redirect request presents a unique `relay_pid` cookie, so every
 * iteration looks like a brand-new visitor. Without that, all load-test
 * traffic would hash to one visitor key and the 30-minute dedupe window
 * would collapse the test into a single cached lookup — measuring almost
 * nothing.
 *
 * Env overrides:
 *   TARGET   base URL of the backend   (default http://localhost:8080)
 *   TOKEN    tracking link token       (default demoAcme0001, from the dev seed)
 *   RAMP     ramp-up duration          (default 20s)
 *   HOLD     steady-state duration     (default 40s)
 *   MAX_VUS  peak virtual users        (default 20)
 *   SUMMARY  path to write summary JSON (default: not written)
 *
 * The thresholds are gates for shared CI hardware, not performance claims:
 * they only fail when something is genuinely broken or regressed. The real
 * local numbers are recorded in docs/03-environment.md.
 */
import http from 'k6/http';
import { check } from 'k6';
import { textSummary } from 'https://jslib.k6.io/k6-summary/0.1.0/index.js';

const TARGET = (__ENV.TARGET || 'http://localhost:8080').replace(/\/$/, '');
const TOKEN = __ENV.TOKEN || 'demoAcme0001';
const RAMP = __ENV.RAMP || '20s';
const HOLD = __ENV.HOLD || '40s';
const MAX_VUS = Number(__ENV.MAX_VUS || 20);
const TAG_VUS = Math.max(1, Math.round(MAX_VUS / 4));

// One id per test run: two runs in the same half hour must not share visitors.
const RUN_ID = `${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 8)}`;

export const options = {
  scenarios: {
    redirect: {
      executor: 'ramping-vus',
      exec: 'redirect',
      startVUs: 1,
      stages: [
        { duration: RAMP, target: MAX_VUS },
        { duration: HOLD, target: MAX_VUS }
      ],
      gracefulRampDown: '10s'
    },
    tag: {
      executor: 'ramping-vus',
      exec: 'tagServe',
      startVUs: 0,
      stages: [
        { duration: RAMP, target: TAG_VUS },
        { duration: HOLD, target: TAG_VUS }
      ]
    }
  },
  thresholds: {
    http_req_failed: ['rate<0.01'],
    checks: ['rate>0.99'],
    'http_req_duration{scenario:redirect}': ['p(95)<500', 'p(99)<1000'],
    'http_req_duration{scenario:tag}': ['p(95)<200']
  },
  // Keeps the summary focused on the numbers worth recording. Thresholds
  // are unaffected: they still check p(95) and p(99).
  summaryTrendStats: ['p(50)', 'p(95)', 'p(99)']
};

/** Every iteration is a visitor nobody has seen before. */
function freshVisitor() {
  return `load-${RUN_ID}-${__VU}-${__ITER}`;
}

export function redirect() {
  const response = http.get(`${TARGET}/c/${TOKEN}`, {
    headers: { Cookie: `relay_pid=${freshVisitor()}` },
    // The redirect is the product; following it to the demo shop (which may
    // not even be running under load) would measure somebody else's server.
    redirects: 0
  });

  check(response, {
    'redirect answered 302': (res) => res.status === 302,
    'redirect carries a click ID': (res) =>
      (res.headers.Location || '').includes('relaycid='),
    'redirect body is empty': (res) => res.body === null || res.body.length === 0
  });
}

export function tagServe() {
  const response = http.get(`${TARGET}/tag.js`);

  check(response, {
    'tag answered 200': (res) => res.status === 200,
    'tag is JavaScript': (res) =>
      (res.headers['Content-Type'] || '').includes('javascript'),
    'tag body looks like the relay tag': (res) => res.body.includes('relay')
  });
}

/** Compact end-of-test report: the four numbers worth writing down. */
export function handleSummary(data) {
  const lines = [];
  for (const name of ['redirect', 'tag']) {
    const duration = data.metrics[`http_req_duration{scenario:${name}}`];
    if (!duration) continue;
    lines.push(
      `${name}: p50=${duration.values['p(50)']}ms` +
      ` p95=${duration.values['p(95)']}ms p99=${duration.values['p(99)']}ms`
    );
  }
  lines.push(
    `requests=${data.metrics.http_reqs.values.count}` +
    ` error-rate=${(data.metrics.http_req_failed.values.rate * 100).toFixed(3)}%`
  );
  console.log('--- load test headline numbers ---\n' + lines.join('\n'));

  const result = { 'stdout text': textSummary(data, { indent: ' ', enableColors: false }) };
  if (__ENV.SUMMARY) {
    result[__ENV.SUMMARY] = JSON.stringify(data, null, 2);
  }
  return result;
}
