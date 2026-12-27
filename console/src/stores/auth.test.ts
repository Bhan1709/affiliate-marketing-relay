import { beforeEach, describe, expect, it } from 'vitest';
import { createPinia, setActivePinia } from 'pinia';
import { ApiError } from '../api/http';
import { SESSION_STORAGE_KEY, useAuthStore } from './auth';

beforeEach(() => {
  localStorage.clear();
  setActivePinia(createPinia());
});

describe('auth store', () => {
  it('starts signed out', () => {
    const auth = useAuthStore();

    expect(auth.token).toBeNull();
    expect(auth.email).toBeNull();
    expect(auth.isAuthenticated).toBe(false);
  });

  it('logs in and saves the session for the next visit', async () => {
    const auth = useAuthStore();

    await auth.login('operator@acme.test', 'correct-horse');

    expect(auth.isAuthenticated).toBe(true);
    expect(auth.token).toMatch(/^mock\.[0-9a-f-]+$/);
    expect(auth.email).toBe('operator@acme.test');
    expect(JSON.parse(localStorage.getItem(SESSION_STORAGE_KEY)!)).toEqual({
      token: auth.token,
      email: 'operator@acme.test'
    });
  });

  it('restores a saved session into a fresh store', () => {
    localStorage.setItem(
      SESSION_STORAGE_KEY,
      JSON.stringify({ token: 'saved-token', email: 'saved@acme.test' })
    );
    setActivePinia(createPinia());

    const auth = useAuthStore();

    expect(auth.isAuthenticated).toBe(true);
    expect(auth.token).toBe('saved-token');
    expect(auth.email).toBe('saved@acme.test');
  });

  it('ignores corrupt or incomplete saved sessions', () => {
    localStorage.setItem(SESSION_STORAGE_KEY, '{not json');
    setActivePinia(createPinia());
    expect(useAuthStore().isAuthenticated).toBe(false);

    localStorage.setItem(SESSION_STORAGE_KEY, JSON.stringify({ token: 'only-token' }));
    setActivePinia(createPinia());
    expect(useAuthStore().isAuthenticated).toBe(false);
  });

  it('logs out and clears the saved session', async () => {
    const auth = useAuthStore();
    await auth.login('operator@acme.test', 'correct-horse');

    auth.logout();

    expect(auth.isAuthenticated).toBe(false);
    expect(auth.token).toBeNull();
    expect(localStorage.getItem(SESSION_STORAGE_KEY)).toBeNull();
  });

  it('stays signed out when login is rejected', async () => {
    const auth = useAuthStore();

    await expect(auth.login('operator@acme.test', 'short')).rejects.toBeInstanceOf(ApiError);

    expect(auth.isAuthenticated).toBe(false);
    expect(localStorage.getItem(SESSION_STORAGE_KEY)).toBeNull();
  });
});