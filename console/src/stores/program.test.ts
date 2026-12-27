import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createPinia, setActivePinia } from 'pinia';
import { demoProgram, jsonResponse, stubFetch } from '../test/helpers';
import { PROGRAM_STORAGE_KEY, useProgramStore } from './program';

const secondProgram = {
  ...demoProgram,
  id: 2,
  name: 'Trail Co',
  slug: 'trail-co',
  trackingDomain: 'go.trail-co.test',
  siteDomain: 'shop.trail-co.test'
};

beforeEach(() => {
  localStorage.clear();
  setActivePinia(createPinia());
});

afterEach(() => {
  vi.unstubAllGlobals();
});

describe('program store', () => {
  it('loads programs and selects the first one by default', async () => {
    const calls = stubFetch(() => jsonResponse([demoProgram, secondProgram]));
    const store = useProgramStore();

    await store.load('token-1');

    expect(calls[0].url).toBe('/api/v1/programs');
    expect(calls[0].headers.Authorization).toBe('Bearer token-1');
    expect(store.programs).toHaveLength(2);
    expect(store.currentSlug).toBe('acme');
    expect(store.currentProgram?.name).toBe('Acme Outdoors');
    expect(localStorage.getItem(PROGRAM_STORAGE_KEY)).toBe('acme');
  });

  it('keeps a previously chosen program when it still exists', async () => {
    localStorage.setItem(PROGRAM_STORAGE_KEY, 'trail-co');
    setActivePinia(createPinia());
    stubFetch(() => jsonResponse([demoProgram, secondProgram]));
    const store = useProgramStore();

    await store.load('token-1');

    expect(store.currentSlug).toBe('trail-co');
    expect(store.currentProgram?.id).toBe(2);
  });

  it('falls back to the first program when the saved slug is gone', async () => {
    localStorage.setItem(PROGRAM_STORAGE_KEY, 'removed-program');
    setActivePinia(createPinia());
    stubFetch(() => jsonResponse([demoProgram]));
    const store = useProgramStore();

    await store.load('token-1');

    expect(store.currentSlug).toBe('acme');
    expect(localStorage.getItem(PROGRAM_STORAGE_KEY)).toBe('acme');
  });

  it('remembers a new selection and ignores unknown slugs', async () => {
    stubFetch(() => jsonResponse([demoProgram, secondProgram]));
    const store = useProgramStore();
    await store.load('token-1');

    store.select('trail-co');
    expect(store.currentSlug).toBe('trail-co');
    expect(localStorage.getItem(PROGRAM_STORAGE_KEY)).toBe('trail-co');

    store.select('does-not-exist');
    expect(store.currentSlug).toBe('trail-co');
  });

  it('does not refetch unless forced', async () => {
    const calls = stubFetch(() => jsonResponse([demoProgram]));
    const store = useProgramStore();

    await store.load('token-1');
    await store.load('token-1');
    expect(calls).toHaveLength(1);

    await store.load('token-1', true);
    expect(calls).toHaveLength(2);
  });

  it('records a load error without pretending programs loaded', async () => {
    stubFetch(() => jsonResponse({ title: 'Forbidden', detail: 'Admin only.' }, 403));
    const store = useProgramStore();

    await store.load('token-1');

    expect(store.loaded).toBe(false);
    expect(store.error).toBe('Admin only.');
    expect(store.programs).toHaveLength(0);
  });

  it('replaces a program in place and resets on sign-out', async () => {
    stubFetch(() => jsonResponse([demoProgram, secondProgram]));
    const store = useProgramStore();
    await store.load('token-1');

    store.replace({ ...demoProgram, name: 'Acme Renamed' });
    expect(store.programs[0].name).toBe('Acme Renamed');
    expect(store.programs).toHaveLength(2);
    expect(store.currentProgram?.name).toBe('Acme Renamed');

    store.replace({ ...secondProgram, id: 9, slug: 'new-co', name: 'New Co' });
    expect(store.programs).toHaveLength(3);

    store.reset();
    expect(store.programs).toHaveLength(0);
    expect(store.currentSlug).toBeNull();
    expect(store.loaded).toBe(false);
    expect(localStorage.getItem(PROGRAM_STORAGE_KEY)).toBeNull();
  });
});
