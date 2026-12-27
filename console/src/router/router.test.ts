import { beforeEach, describe, expect, it } from 'vitest';
import { createPinia, setActivePinia } from 'pinia';
import { createMemoryHistory } from 'vue-router';
import { adminUser, seedSession } from '../test/helpers';
import { createAppRouter, safeRedirect } from './index';

beforeEach(() => {
  localStorage.clear();
  setActivePinia(createPinia());
});

describe('router auth guard', () => {
  it('sends an unauthenticated visitor to login and remembers the target', async () => {
    const router = createAppRouter(createMemoryHistory());

    await router.push('/conversions?status=ATTRIBUTED');

    expect(router.currentRoute.value.name).toBe('login');
    expect(router.currentRoute.value.query.redirect).toBe('/conversions?status=ATTRIBUTED');
  });

  it('lets a signed-in user reach every console screen and keeps them away from login', async () => {
    seedSession(adminUser);
    setActivePinia(createPinia());
    const router = createAppRouter(createMemoryHistory());

    const targets = [
      ['/dashboard', 'dashboard'],
      ['/conversions', 'conversions'],
      ['/conversions/42', 'conversion-detail'],
      ['/live', 'live'],
      ['/links', 'links'],
      ['/event-types', 'event-types'],
      ['/simulator', 'simulator'],
      ['/setup', 'setup']
    ] as const;

    for (const [path, name] of targets) {
      await router.push(path);
      expect(router.currentRoute.value.name).toBe(name);
    }

    await router.push('/login');
    expect(router.currentRoute.value.name).toBe('dashboard');
  });

  it('honours a safe redirect after login, but not an external one', async () => {
    seedSession(adminUser);
    setActivePinia(createPinia());
    const router = createAppRouter(createMemoryHistory());

    await router.push('/login?redirect=%2Fdashboard%3Ftab%3Drecent');
    expect(router.currentRoute.value.fullPath).toBe('/dashboard?tab=recent');

    await router.push('/login?redirect=https://evil.test/phish');
    expect(router.currentRoute.value.name).toBe('dashboard');
  });

  it('keeps conversion detail URLs numeric', async () => {
    seedSession(adminUser);
    setActivePinia(createPinia());
    const router = createAppRouter(createMemoryHistory());

    await router.push('/conversions/not-a-number');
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
