import { readFileSync } from 'node:fs';
import { JSDOM } from 'jsdom';

export const CLICK_ID = '01J8ZK3M4N5P6Q7R8S9T0V1W2X.a1b2c3';
export const OTHER_CLICK_ID = '01J8ZK4M2Q7X9P3N6T1W8Y5B0R.4c1a9f';
export const API = 'http://localhost:8080';
export const SHOP = 'http://localhost:4173';

const SOURCE = readFileSync(new URL('../src/relay.js', import.meta.url), 'utf8');

/**
 * Loads the tag into a brand-new jsdom window, like a shop page would.
 * Every test gets its own window, cookies, storage and history methods.
 */
export function bootRelay({
  url = `${SHOP}/jackets/alpine?relaycid=${CLICK_ID}`,
  api = API,
  program = 'acme',
  eventType = 'Online Sale',
  currency = null,
  beaconAccepts = true,
  beforeTag = null
} = {}) {
  const dom = new JSDOM('<!doctype html><html><head></head><body></body></html>', {
    url,
    runScripts: 'dangerously',
    pretendToBeVisual: true
  });
  const { window } = dom;
  const { document } = window;

  const cookieWrites = captureCookieWrites(window);
  const fetchCalls = [];
  const beaconCalls = [];

  window.fetch = (input, init) => {
    fetchCalls.push({ url: String(input), init });
    return Promise.resolve({ ok: true, status: 202 });
  };
  window.navigator.sendBeacon = (target, body) => {
    beaconCalls.push({ url: String(target), body });
    return beaconAccepts;
  };

  const rawPushState = window.history.pushState.bind(window.history);
  const rawReplaceState = window.history.replaceState.bind(window.history);

  if (beforeTag) beforeTag(window);

  const script = document.createElement('script');
  if (api !== null) script.setAttribute('data-api', api);
  if (program !== null) script.setAttribute('data-program', program);
  if (eventType !== null) script.setAttribute('data-event-type', eventType);
  if (currency !== null) script.setAttribute('data-currency', currency);
  // An inline script with attributes: document.currentScript points at it while
  // it runs, just as it does for a real tag <script> element.
  script.textContent = SOURCE;
  document.head.appendChild(script);

  return {
    window,
    document,
    cookieWrites,
    fetchCalls,
    beaconCalls,
    rawPushState,
    rawReplaceState,
    relay: (...args) => window.relay(...args)
  };
}

/** Records every raw Set-Cookie style string instead of relying on jsdom's jar. */
function captureCookieWrites(window) {
  const jar = new Map();
  const writes = [];
  Object.defineProperty(window.document, 'cookie', {
    configurable: true,
    get() {
      return Array.from(jar, ([name, value]) => `${name}=${value}`).join('; ');
    },
    set(raw) {
      writes.push(String(raw));
      const pair = String(raw).split(';')[0];
      const eq = pair.indexOf('=');
      if (eq > 0) jar.set(pair.slice(0, eq).trim(), pair.slice(eq + 1).trim());
    }
  });
  return writes;
}