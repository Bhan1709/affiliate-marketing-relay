import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createPinia, setActivePinia } from 'pinia';
import { ApiError } from '../api/http';
import { adminUser, emptyResponse, jsonResponse, loginPayload, seedSession, stubFetch, viewerUser } from '../test/helpers';
import { SESSION_STORAGE_KEY, useAuthStore } from './auth';

beforeEach(() => {
  localStorage.clear();
  setActivePinia(createPinia());
});

afterEach(() => {
  vi.unstubAllGlobals();
});

describe('auth store', () => {
  it('starts signed out', () => {
    const auth = useAuthStore();

    expect(auth.token).toBeNull();
    expect(auth.email).toBeNull();
    expect(auth.isAuthenticated).toBe(false);
    expect(auth.isAdmin).toBe(false);
  });

  it('logs in through the real endpoint and saves the session', async () => {
    const calls = stubFetch((call) => {
      expect(call.method).toBe('POST');
      expect(call.url).toBe('/api/v1/auth/login');
      expect(call.body).toEqual({ email: 'admin@relay.test', password: 'relay-demo-123' });
      return jsonResponse(loginPayload(adminUser));
    });
    const auth = useAuthStore();

    await auth.login('  admin@relay.test ', 'relay-demo-123');

    expect(calls).toHaveLength(1);
    expect(auth.isAuthenticated).toBe(true);
    expect(auth.token).toBe('session-token-123');
    expect(auth.email).toBe('admin@relay.test');
    expect(auth.displayName).toBe('Demo Admin');
    expect(auth.role).toBe('admin');
    expect(auth.isAdmin).toBe(true);
    expect(JSON.parse(localStorage.getItem(SESSION_STORAGE_KEY)!)).toMatchObject({
      token: 'session-token-123',
      user: { email: 'admin@relay.test', role: 'admin' }
    });
  });

  it('marks viewer accounts as read-only', async () => {
    stubFetch(() => jsonResponse(loginPayload(viewerUser)));

    const auth = useAuthStore();
    await auth.login('viewer@relay.test', 'relay-demo-123');

    expect(auth.role).toBe('viewer');
    expect(auth.isAdmin).toBe(false);
  });

  it('restores a saved session into a fresh store', () => {
    seedSession(viewerUser, 'saved-token');
    setActivePinia(createPinia());

    const auth = useAuthStore();

    expect(auth.isAuthenticated).toBe(true);
    expect(auth.token).toBe('saved-token');
    expect(auth.email).toBe('viewer@relay.test');
    expect(auth.isAdmin).toBe(false);
  });

  it('drops an expired saved session', () => {
    localStorage.setItem(
      SESSION_STORAGE_KEY,
      JSON.stringify({
        token: 'old-token',
        expiresAt: new Date(Date.now() - 60_000).toISOString(),
        user: adminUser
      })
    );
    setActivePinia(createPinia());

    expect(useAuthStore().isAuthenticated).toBe(false);
    expect(localStorage.getItem(SESSION_STORAGE_KEY)).toBeNull();
  });

  it('ignores corrupt or incomplete saved sessions', () => {
    localStorage.setItem(SESSION_STORAGE_KEY, '{not json');
    setActivePinia(createPinia());
    expect(useAuthStore().isAuthenticated).toBe(false);

    localStorage.setItem(SESSION_STORAGE_KEY, JSON.stringify({ token: 'only-token' }));
    setActivePinia(createPinia());
    expect(useAuthStore().isAuthenticated).toBe(false);
  });

  it('logs out locally and tells the server to revoke the token', async () => {
    seedSession(adminUser, 'live-token');
    setActivePinia(createPinia());
    const calls = stubFetch(() => emptyResponse(204));
    const auth = useAuthStore();

    await auth.logout();

    expect(auth.isAuthenticated).toBe(false);
    expect(auth.token).toBeNull();
    expect(localStorage.getItem(SESSION_STORAGE_KEY)).toBeNull();
    expect(calls).toHaveLength(1);
    expect(calls[0].url).toBe('/api/v1/auth/logout');
    expect(calls[0].method).toBe('POST');
    expect(calls[0].headers.Authorization).toBe('Bearer live-token');
  });

  it('still clears the local session when the revoke call fails', async () => {
    seedSession(adminUser, 'live-token');
    setActivePinia(createPinia());
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => {
        throw new TypeError('Failed to fetch');
      })
    );
    const auth = useAuthStore();

    await auth.logout();

    expect(auth.isAuthenticated).toBe(false);
    expect(localStorage.getItem(SESSION_STORAGE_KEY)).toBeNull();
  });

  it('expire clears the local session without calling the server', () => {
    seedSession(adminUser, 'live-token');
    setActivePinia(createPinia());
    const fetchSpy = vi.fn();
    vi.stubGlobal('fetch', fetchSpy);
    const auth = useAuthStore();

    auth.expire();

    expect(auth.isAuthenticated).toBe(false);
    expect(localStorage.getItem(SESSION_STORAGE_KEY)).toBeNull();
    expect(fetchSpy).not.toHaveBeenCalled();
  });

  it('stays signed out when login is rejected', async () => {
    stubFetch(() =>
      jsonResponse({ title: 'Unauthorized', detail: 'Invalid email or password.' }, 401)
    );
    const auth = useAuthStore();

    await expect(auth.login('admin@relay.test', 'wrong-password')).rejects.toMatchObject({
      status: 401,
      message: 'Invalid email or password.'
    });
    await expect(auth.login('admin@relay.test', 'wrong-password')).rejects.toBeInstanceOf(ApiError);

    expect(auth.isAuthenticated).toBe(false);
    expect(localStorage.getItem(SESSION_STORAGE_KEY)).toBeNull();
  });
});
