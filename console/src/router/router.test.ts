import { beforeEach, describe, expect, it } from 'vitest';
import { createPinia, setActivePinia } from 'pinia';
import { createMemoryHistory } from 'vue-router';
import { SESSION_STORAGE_KEY } from '../stores/auth';
import { createAppRouter, safeRedirect } from './index';

beforeEach(() => {
  localStorage.clear();
  setActivePinia(createPinia());
});

describe('router auth guard', () => {
  it('sends an unauthenticated visitor to login and remembers the target', async () => {
    const router = createAppRouter(createMemoryHistory());

    await router.push('/dashboard');

    expect(router.currentRoute.value.name).toBe('login');
    expect(router.currentRoute.value.query.redirect).toBe('/dashboard');
  });

  it('lets a signed-in user reach the dashboard and keeps them away from login', async () => {
    localStorage.setItem(
      SESSION_STORAGE_KEY,
      JSON.stringify({ token: 'saved-token', email: 'operator@acme.test' })
    );
    setActivePinia(createPinia());
    const router = createAppRouter(createMemoryHistory());

    await router.push('/dashboard');
    expect(router.currentRoute.value.name).toBe('dashboard');

    await router.push('/login');
    expect(router.currentRoute.value.name).toBe('dashboard');
  });

  it('honours a safe redirect after login, but not an external one', async () => {
    localStorage.setItem(
      SESSION_STORAGE_KEY,
      JSON.stringify({ token: 'saved-token', email: 'operator@acme.test' })
    );
    setActivePinia(createPinia());
    const router = createAppRouter(createMemoryHistory());

    await router.push('/login?redirect=%2Fdashboard%3Ftab%3Drecent');
    expect(router.currentRoute.value.fullPath).toBe('/dashboard?tab=recent');

    await router.push('/login?redirect=https://evil.test/phish');
    expect(router.currentRoute.value.name).toBe('dashboard');
  });
});

describe('safeRedirect', () => {
  it('accepts internal paths', () => {
    expect(safeRedirect('/reports?status=FAILED')).toBe('/reports?status=FAILED');
  });

  it('rejects external, protocol-relative, backslash and login loops', () => {
    expect(safeRedirect(undefined)).toBeNull();
    expect(safeRedirect(['/dashboard'])).toBeNull();
    expect(safeRedirect('https://evil.test')).toBeNull();
    expect(safeRedirect('//evil.test')).toBeNull();
    expect(safeRedirect('/\\evil.test')).toBeNull();
    expect(safeRedirect('/login')).toBeNull();
    expect(safeRedirect('/login?redirect=/dashboard')).toBeNull();
  });
});