(function () {
  'use strict';

  if (window.relay && window.relay.loaded) return;

  const script = document.currentScript;
  let scriptUrl = null;
  if (script && script.src) {
    try { scriptUrl = new URL(script.src, location.href); } catch (ignored) {}
  }
  const attr = (name) => (script && script.getAttribute ? script.getAttribute(name) : null);
  const config = {
    api: attr('data-api') || (scriptUrl ? scriptUrl.origin : ''),
    program: attr('data-program') || (scriptUrl ? scriptUrl.searchParams.get('program') : '') || '',
    eventType: attr('data-event-type') || (scriptUrl ? scriptUrl.searchParams.get('eventType') : '') || '',
    currency: attr('data-currency') || 'USD'
  };

  const CLICK_ID = /^[0-9A-Z]{26}\.[A-Za-z0-9_-]{6}$/;
  const CID_KEY = 'relay_cid';
  const PID_KEY = 'relay_pid';
  const CID_MAX_AGE = 30 * 24 * 60 * 60;
  const PID_MAX_AGE = 365 * 24 * 60 * 60;

  let analyticsConsent = false;
  let storedClickId = null;
  let pendingClickId = null;
  let profileId = null;
  let lastPageloadUrl = null;

  function warn(message) {
    if (window.console && console.warn) console.warn('[relay] ' + message);
  }

  function readCookie(name) {
    const parts = document.cookie ? document.cookie.split('; ') : [];
    for (const part of parts) {
      const eq = part.indexOf('=');
      if (eq > 0 && part.slice(0, eq) === name) {
        try { return decodeURIComponent(part.slice(eq + 1)); } catch (ignored) { return null; }
      }
    }
    return null;
  }

  function writeCookie(name, value, maxAge) {
    let cookie = name + '=' + encodeURIComponent(value)
      + '; Path=/; Max-Age=' + maxAge + '; SameSite=Lax';
    if (location.protocol === 'https:') cookie += '; Secure';
    document.cookie = cookie;
  }

  function readStore(name) {
    const fromCookie = readCookie(name);
    if (fromCookie) return fromCookie;
    try { return window.localStorage.getItem(name); } catch (ignored) { return null; }
  }

  function writeStore(name, value, maxAge) {
    if (readCookie(name) !== value) writeCookie(name, value, maxAge);
    try {
      if (window.localStorage.getItem(name) !== value) window.localStorage.setItem(name, value);
    } catch (ignored) {}
  }

  function isClickId(value) {
    return typeof value === 'string' && CLICK_ID.test(value);
  }

  function captureUrlClick() {
    let fromUrl = null;
    try { fromUrl = new URLSearchParams(location.search).get('relaycid'); } catch (ignored) {}
    if (!isClickId(fromUrl)) return;
    if (!analyticsConsent) {
      pendingClickId = fromUrl;
      return;
    }
    storedClickId = fromUrl;
    pendingClickId = null;
    writeStore(CID_KEY, fromUrl, CID_MAX_AGE);
  }

  function currentClickId() {
    if (isClickId(pendingClickId)) return pendingClickId;
    return isClickId(storedClickId) ? storedClickId : null;
  }

  function newProfileId() {
    if (window.crypto && typeof window.crypto.randomUUID === 'function') {
      return window.crypto.randomUUID();
    }
    if (window.crypto && window.crypto.getRandomValues) {
      const bytes = new Uint8Array(16);
      window.crypto.getRandomValues(bytes);
      return Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('');
    }
    return 'p-' + Date.now().toString(36) + '-' + Math.random().toString(36).slice(2);
  }

  function currentProfileId() {
    if (profileId) return profileId;
    const stored = readStore(PID_KEY);
    profileId = stored && stored.length <= 128 ? stored : newProfileId();
    return profileId;
  }

  function activate() {
    if (isClickId(pendingClickId)) {
      storedClickId = pendingClickId;
      pendingClickId = null;
    }
    if (isClickId(storedClickId)) writeStore(CID_KEY, storedClickId, CID_MAX_AGE);
    writeStore(PID_KEY, currentProfileId(), PID_MAX_AGE);
  }

  function postJson(path, body) {
    if (typeof window.fetch !== 'function') return;
    try {
      window.fetch(config.api + path, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(body),
        keepalive: true,
        credentials: 'omit'
      }).catch(function () {});
    } catch (ignored) {}
  }

  function sendPageload() {
    if (!analyticsConsent) return;
    if (!config.program) {
      warn('missing data-program on the tag script');
      return;
    }
    const url = location.href;
    if (lastPageloadUrl === url) return;
    lastPageloadUrl = url;
    postJson('/api/v1/pageload', {
      program: config.program,
      clickId: currentClickId(),
      visitorId: currentProfileId(),
      url: url,
      referer: document.referrer || null
    });
  }

  function sendConversion(body) {
    const url = config.api + '/api/v1/conversions';
    const json = JSON.stringify(body);
    // A keepalive fetch behaves like a beacon (it survives the page going
    // away) but speaks CORS properly. A beacon carrying an application/json
    // body needs a CORS preflight, which beacons cannot perform, so browsers
    // can silently drop it. Fetch first; the beacon is a last resort.
    if (typeof window.fetch === 'function') {
      try {
        window.fetch(url, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: json,
          keepalive: true,
          credentials: 'omit'
        }).catch(function () {});
        return;
      } catch (ignored) {}
    }
    if (navigator.sendBeacon) {
      try {
        if (navigator.sendBeacon(url, new Blob([json], { type: 'application/json' }))) return;
      } catch (ignored) {}
    }
  }

  function trackConversion(options) {
    const opts = options || {};
    if (!analyticsConsent) return;
    if (!config.program) {
      warn('missing data-program on the tag script');
      return;
    }
    const eventType = opts.eventType || config.eventType;
    const orderRef = opts.orderId != null ? opts.orderId : opts.orderRef;
    if (!eventType || orderRef == null || orderRef === '') {
      warn('trackConversion needs an event type and an orderId');
      return;
    }
    captureUrlClick();
    const amount = Number(opts.amount);
    const body = {
      program: config.program,
      eventType: String(eventType),
      orderRef: String(orderRef),
      amount: Number.isFinite(amount) ? amount : 0,
      currency: String(opts.currency || config.currency).toUpperCase(),
      clickId: currentClickId(),
      visitorId: currentProfileId(),
      occurredAt: opts.occurredAt || new Date().toISOString()
    };
    if (Array.isArray(opts.items) && opts.items.length > 0) {
      body.items = opts.items.map(function (item) {
        return {
          sku: String(item.sku || ''),
          quantity: Number(item.quantity || 1),
          price: Number(item.price != null ? item.price : 0)
        };
      });
    }
    sendConversion(body);
  }

  function setConsent(options) {
    analyticsConsent = !!(options && options.analytics);
    if (!analyticsConsent) return;
    activate();
    sendPageload();
  }

  function identify(options) {
    if (!options || typeof options.profileId !== 'string' || !options.profileId) return;
    profileId = options.profileId.slice(0, 128);
    if (analyticsConsent) writeStore(PID_KEY, profileId, PID_MAX_AGE);
  }

  function generateClickId(callback) {
    captureUrlClick();
    if (typeof callback === 'function') callback(currentClickId());
  }

  function onRouteChange() {
    captureUrlClick();
    if (analyticsConsent) sendPageload();
  }

  function hookHistory() {
    if (!window.history) return;
    ['pushState', 'replaceState'].forEach(function (method) {
      const original = window.history[method];
      if (typeof original !== 'function') return;
      window.history[method] = function () {
        const result = original.apply(this, arguments);
        onRouteChange();
        return result;
      };
    });
    window.addEventListener('popstate', onRouteChange);
  }

  const queued = window.relay && window.relay.q
    ? Array.prototype.slice.call(window.relay.q)
    : [];

  const savedClickId = readStore(CID_KEY);
  if (isClickId(savedClickId)) storedClickId = savedClickId;
  captureUrlClick();

  function relay() {
    const args = Array.prototype.slice.call(arguments);
    const command = args.shift();
    if (command === 'setConsent') setConsent(args[0]);
    else if (command === 'identify') identify(args[0]);
    else if (command === 'trackConversion') trackConversion(args[0]);
    else if (command === 'generateClickId') generateClickId(args[0]);
    else warn('unknown command "' + command + '"');
  }
  relay.v = 1;
  relay.loaded = true;

  hookHistory();
  window.relay = relay;
  queued.forEach(function (args) { relay.apply(null, args); });
})();