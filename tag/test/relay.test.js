import { describe, expect, it } from 'vitest';
import {
  API,
  CLICK_ID,
  OTHER_CLICK_ID,
  SHOP,
  bootRelay
} from './relay-harness.js';

describe('relay tag consent gate', () => {
  it('writes no cookies or storage and makes no requests before analytics consent', () => {
    const env = bootRelay();

    env.relay('trackConversion', { orderId: 'ORD-1', amount: 180 });
    env.relay('setConsent', { analytics: false });

    expect(env.cookieWrites).toEqual([]);
    expect(env.document.cookie).toBe('');
    expect(env.window.localStorage.length).toBe(0);
    expect(env.fetchCalls).toEqual([]);
    expect(env.beaconCalls).toEqual([]);
  });

  it('does not read or forward a malformed relaycid', () => {
    const env = bootRelay({ url: `${SHOP}/jackets/alpine?relaycid=not-a-click-id` });
    let generated = 'unset';
    env.relay('generateClickId', (clickId) => { generated = clickId; });

    env.relay('setConsent', { analytics: true });

    expect(generated).toBeNull();
    expect(env.window.localStorage.getItem('relay_cid')).toBeNull();
    expect(env.cookieWrites.some((c) => c.startsWith('relay_cid='))).toBe(false);
    expect(bodyOf(env.fetchCalls[0]).clickId).toBeNull();
  });
});

describe('relay tag identity', () => {
  it('activates the pending click on consent: cookies, localStorage, and first pageload', () => {
    const env = bootRelay();
    const url = `${SHOP}/jackets/alpine?relaycid=${CLICK_ID}`;

    env.relay('setConsent', { analytics: true });

    const cidWrite = env.cookieWrites.find((c) => c.startsWith('relay_cid='));
    const pidWrite = env.cookieWrites.find((c) => c.startsWith('relay_pid='));
    expect(cidWrite).toBe(
      `relay_cid=${CLICK_ID}; Path=/; Max-Age=2592000; SameSite=Lax`
    );
    expect(pidWrite).toMatch(
      /^relay_pid=[0-9a-f-]+; Path=\/; Max-Age=31536000; SameSite=Lax$/
    );

    const visitorId = env.window.localStorage.getItem('relay_pid');
    expect(visitorId).toMatch(/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/);
    expect(env.window.localStorage.getItem('relay_cid')).toBe(CLICK_ID);

    expect(env.fetchCalls).toHaveLength(1);
    expect(env.fetchCalls[0].url).toBe(`${API}/api/v1/pageload`);
    expect(env.fetchCalls[0].init).toMatchObject({
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      keepalive: true,
      credentials: 'omit'
    });
    expect(bodyOf(env.fetchCalls[0])).toEqual({
      program: 'acme',
      clickId: CLICK_ID,
      visitorId,
      url,
      referer: null
    });

    // Calling setConsent again is harmless: no duplicate pageload for the same URL.
    env.relay('setConsent', { analytics: true });
    expect(env.fetchCalls).toHaveLength(1);
  });

  it('marks cookies Secure when the shop page is served over https', () => {
    const env = bootRelay({
      url: `https://shop.acme.test/jackets/alpine?relaycid=${CLICK_ID}`
    });

    env.relay('setConsent', { analytics: true });

    expect(env.cookieWrites).toHaveLength(2);
    for (const write of env.cookieWrites) {
      expect(write).toContain('; Secure');
    }
  });

  it('falls back to localStorage when cookies are missing', () => {
    const env = bootRelay({
      url: `${SHOP}/jackets/alpine`,
      beforeTag(window) {
        window.localStorage.setItem('relay_cid', OTHER_CLICK_ID);
        window.localStorage.setItem('relay_pid', 'profile-from-storage');
      }
    });

    env.relay('setConsent', { analytics: true });

    const body = bodyOf(env.fetchCalls[0]);
    expect(body.clickId).toBe(OTHER_CLICK_ID);
    expect(body.visitorId).toBe('profile-from-storage');
    expect(env.cookieWrites).toContain(
      `relay_cid=${OTHER_CLICK_ID}; Path=/; Max-Age=2592000; SameSite=Lax`
    );
    expect(env.cookieWrites).toContain(
      'relay_pid=profile-from-storage; Path=/; Max-Age=31536000; SameSite=Lax'
    );
  });

  it('prefers a fresh relaycid in the URL over an older stored click', () => {
    const env = bootRelay({
      url: `${SHOP}/jackets/alpine?relaycid=${CLICK_ID}`,
      beforeTag(window) {
        window.localStorage.setItem('relay_cid', OTHER_CLICK_ID);
      }
    });

    env.relay('setConsent', { analytics: true });

    expect(env.window.localStorage.getItem('relay_cid')).toBe(CLICK_ID);
    expect(bodyOf(env.fetchCalls[0]).clickId).toBe(CLICK_ID);
  });

  it('runs queued commands on load and identify stores only profileId', () => {
    const env = bootRelay({
      beforeTag(window) {
        const queue = function () { (window.relay.q = window.relay.q || []).push(arguments); };
        queue.v = 1;
        window.relay = queue;
        window.relay('identify', {
          profileId: 'profile-42',
          customerId: 'CUSTOMER-9',
          emailSha1: 'a'.repeat(40)
        });
        window.relay('setConsent', { analytics: true });
      }
    });

    const body = bodyOf(env.fetchCalls[0]);
    expect(body.visitorId).toBe('profile-42');
    expect(env.window.localStorage.getItem('relay_pid')).toBe('profile-42');
    expect(env.cookieWrites).toContain(
      'relay_pid=profile-42; Path=/; Max-Age=31536000; SameSite=Lax'
    );

    const stored = [
      env.document.cookie,
      ...Array.from({ length: env.window.localStorage.length }, (_, i) =>
        env.window.localStorage.getItem(env.window.localStorage.key(i)))
    ].join(' ');
    expect(stored).not.toContain('CUSTOMER-9');
    expect(stored).not.toContain('a'.repeat(40));
  });
});

describe('relay tag single-page navigation', () => {
  it('sends one pageload per SPA route change and skips duplicate URLs', () => {
    const env = bootRelay();
    env.relay('setConsent', { analytics: true });
    expect(env.fetchCalls).toHaveLength(1);

    env.window.history.pushState({}, '', '/cart');
    env.window.history.pushState({}, '', '/checkout');
    env.window.history.replaceState({}, '', '/checkout');
    env.window.history.pushState({}, '', '/cart');

    expect(env.fetchCalls).toHaveLength(4);
    expect(env.fetchCalls.map((call) => bodyOf(call).url)).toEqual([
      `${SHOP}/jackets/alpine?relaycid=${CLICK_ID}`,
      `${SHOP}/cart`,
      `${SHOP}/checkout`,
      `${SHOP}/cart`
    ]);
    const visitorId = env.window.localStorage.getItem('relay_pid');
    for (const call of env.fetchCalls) {
      expect(bodyOf(call)).toMatchObject({
        program: 'acme',
        clickId: CLICK_ID,
        visitorId
      });
    }
  });

  it('sends a pageload on popstate (browser back and forward)', () => {
    const env = bootRelay();
    env.relay('setConsent', { analytics: true });

    env.rawPushState({}, '', '/cart');
    env.window.dispatchEvent(new env.window.PopStateEvent('popstate'));

    expect(env.fetchCalls).toHaveLength(2);
    expect(bodyOf(env.fetchCalls[1]).url).toBe(`${SHOP}/cart`);
  });

  it('picks up a relaycid that appears on a later SPA route', () => {
    const env = bootRelay({ url: `${SHOP}/` });
    env.relay('setConsent', { analytics: true });
    expect(bodyOf(env.fetchCalls[0]).clickId).toBeNull();

    env.window.history.pushState({}, '', `/jackets/alpine?relaycid=${OTHER_CLICK_ID}`);

    expect(env.window.localStorage.getItem('relay_cid')).toBe(OTHER_CLICK_ID);
    expect(bodyOf(env.fetchCalls[1]).clickId).toBe(OTHER_CLICK_ID);
    expect(bodyOf(env.fetchCalls[1]).url).toBe(
      `${SHOP}/jackets/alpine?relaycid=${OTHER_CLICK_ID}`
    );
  });
});

describe('relay tag conversions', () => {
  it('sends trackConversion with sendBeacon as a JSON Blob', async () => {
    const env = bootRelay({ currency: 'EUR' });
    env.relay('setConsent', { analytics: true });
    env.relay('trackConversion', {
      orderId: 'ORD-1001',
      amount: '180.50',
      currency: 'usd',
      items: [
        { sku: 'JACKET-ALPINE', quantity: 1, price: 180.5 },
        { sku: 'PATCH', price: '5' }
      ],
      occurredAt: '2026-01-01T12:00:00.000Z'
    });

    expect(env.beaconCalls).toHaveLength(1);
    const beacon = env.beaconCalls[0];
    expect(beacon.url).toBe(`${API}/api/v1/conversions`);
    expect(beacon.body).toBeInstanceOf(env.window.Blob);
    expect(beacon.body.type).toBe('application/json');
    expect(await beacon.body.text()).toBe(JSON.stringify({
      program: 'acme',
      eventType: 'Online Sale',
      orderRef: 'ORD-1001',
      amount: 180.5,
      currency: 'USD',
      clickId: CLICK_ID,
      visitorId: env.window.localStorage.getItem('relay_pid'),
      occurredAt: '2026-01-01T12:00:00.000Z',
      items: [
        { sku: 'JACKET-ALPINE', quantity: 1, price: 180.5 },
        { sku: 'PATCH', quantity: 1, price: 5 }
      ]
    }));

    const conversionFetches = env.fetchCalls.filter((c) => c.url.includes('/conversions'));
    expect(conversionFetches).toEqual([]);
  });

  it('falls back to fetch keepalive when sendBeacon refuses the request', async () => {
    const env = bootRelay({ beaconAccepts: false });
    env.relay('setConsent', { analytics: true });
    env.relay('trackConversion', {
      eventType: 'Lead',
      orderRef: 'LEAD-7',
      amount: 'not-a-number',
      currency: 'gbp'
    });

    expect(env.beaconCalls).toHaveLength(1);
    expect(env.fetchCalls).toHaveLength(2);
    const fallback = env.fetchCalls[1];
    expect(fallback.url).toBe(`${API}/api/v1/conversions`);
    expect(fallback.init).toMatchObject({
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      keepalive: true,
      credentials: 'omit'
    });
    expect(JSON.parse(fallback.init.body)).toMatchObject({
      program: 'acme',
      eventType: 'Lead',
      orderRef: 'LEAD-7',
      amount: 0,
      currency: 'GBP',
      clickId: CLICK_ID,
      visitorId: env.window.localStorage.getItem('relay_pid')
    });
  });

  it('sends no conversion without consent or without required fields', () => {
    const env = bootRelay();
    env.relay('trackConversion', { orderId: 'ORD-NO-CONSENT', amount: 10 });
    expect(env.beaconCalls).toEqual([]);
    expect(env.fetchCalls).toEqual([]);

    env.relay('setConsent', { analytics: true });
    env.relay('trackConversion', { amount: 10 });
    expect(env.beaconCalls).toEqual([]);

    const noEventType = bootRelay({ eventType: null });
    noEventType.relay('setConsent', { analytics: true });
    noEventType.relay('trackConversion', { orderId: 'ORD-2', amount: 10 });
    expect(noEventType.beaconCalls).toEqual([]);
  });
});

function bodyOf(call) {
  return JSON.parse(call.init.body);
}