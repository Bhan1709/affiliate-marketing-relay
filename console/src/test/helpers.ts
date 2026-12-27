import { vi } from 'vitest';
import type { LoginResponse, Program, User } from '../api/types';
import { SESSION_STORAGE_KEY } from '../stores/auth';

/** A tiny stand-in for a fetch Response; enough for apiRequest without a server. */
export function jsonResponse(body: unknown, status = 200): Response {
  return {
    ok: status >= 200 && status < 300,
    status,
    json: async () => body
  } as unknown as Response;
}

export function emptyResponse(status = 204): Response {
  return {
    ok: status >= 200 && status < 300,
    status,
    json: async () => {
      throw new Error('No body expected');
    }
  } as unknown as Response;
}

export const adminUser: User = {
  id: 1,
  email: 'admin@relay.test',
  displayName: 'Demo Admin',
  role: 'admin'
};

export const viewerUser: User = {
  id: 2,
  email: 'viewer@relay.test',
  displayName: 'Demo Viewer',
  role: 'viewer'
};

export const demoProgram: Program = {
  id: 1,
  name: 'Acme Outdoors',
  slug: 'acme',
  trackingDomain: 'go.acme.test',
  siteDomain: 'shop.acme.test',
  referralWindowDays: 30,
  defaultCreditPolicy: 'LAST_CLICK',
  currencyCode: 'USD'
};

export function loginPayload(user: User = adminUser, token = 'session-token-123'): LoginResponse {
  return {
    token,
    expiresAt: new Date(Date.now() + 8 * 60 * 60 * 1000).toISOString(),
    user
  };
}

export function seedSession(user: User = adminUser, token = 'session-token-123'): void {
  localStorage.setItem(
    SESSION_STORAGE_KEY,
    JSON.stringify({
      token,
      expiresAt: new Date(Date.now() + 8 * 60 * 60 * 1000).toISOString(),
      user
    })
  );
}

export interface RecordedCall {
  url: string;
  method: string;
  headers: Record<string, string>;
  body: unknown;
}

/** Routes fetch calls to a small table of method+path handlers and records each call. */
export function stubFetch(
  handler: (call: RecordedCall) => Response | Promise<Response>
): RecordedCall[] {
  const calls: RecordedCall[] = [];
  vi.stubGlobal(
    'fetch',
    vi.fn(async (input: RequestInfo | URL, init: RequestInit = {}) => {
      const url = typeof input === 'string' ? input : input.toString();
      const method = (init.method ?? 'GET').toUpperCase();
      const headers = (init.headers ?? {}) as Record<string, string>;
      let body: unknown;
      if (typeof init.body === 'string') {
        try {
          body = JSON.parse(init.body);
        } catch {
          body = init.body;
        }
      }
      const call: RecordedCall = { url, method, headers, body };
      calls.push(call);
      return handler(call);
    })
  );
  return calls;
}
