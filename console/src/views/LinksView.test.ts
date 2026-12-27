import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { flushPromises, mount } from '@vue/test-utils';
import { createPinia, setActivePinia } from 'pinia';
import { createMemoryHistory } from 'vue-router';
import { createAppRouter } from '../router';
import { useProgramStore } from '../stores/program';
import { adminUser, demoProgram, jsonResponse, seedSession, stubFetch, viewerUser } from '../test/helpers';
import LinksView from './LinksView.vue';

const partners = [
  { id: 2, programId: 1, name: 'Trail Guides', slug: 'trail-guides', status: 'ACTIVE' },
  { id: 3, programId: 1, name: 'Peak Gear', slug: 'peak-gear', status: 'PAUSED' }
];
const eventTypes = [
  {
    id: 1,
    programId: 1,
    name: 'Online Sale',
    kind: 'SALE',
    defaultPayout: 8,
    payoutType: 'PERCENT',
    payoutCurrency: 'USD'
  }
];

const existingLink = {
  id: 5,
  programId: 1,
  partnerId: 2,
  partnerName: 'Trail Guides',
  eventTypeId: 1,
  eventTypeName: 'Online Sale',
  token: 'demoAcme0001',
  destinationUrl: 'https://shop.acme.test/landing',
  campaign: 'spring',
  priority: 4,
  active: true,
  url: 'http://localhost:8080/c/demoAcme0001',
  tagSnippet: '<script src="http://localhost:8080/tag.js" data-program="acme" data-event-type="1"></script>',
  createdAt: '2026-12-20T09:00:00Z'
};

async function mountLinks(user = adminUser) {
  seedSession(user);
  const pinia = createPinia();
  setActivePinia(pinia);
  const program = useProgramStore();
  program.programs = [demoProgram];
  program.currentSlug = 'acme';
  const router = createAppRouter(createMemoryHistory());
  await router.push('/links');
  await router.isReady();
  const wrapper = mount(LinksView, { global: { plugins: [pinia, router] } });
  await flushPromises();
  return { wrapper };
}

beforeEach(() => {
  localStorage.clear();
});

afterEach(() => {
  vi.unstubAllGlobals();
});

describe('LinksView', () => {
  it('lists links with copyable URLs and lets an admin create a new link', async () => {
    const created = {
      ...existingLink,
      id: 6,
      partnerId: 3,
      partnerName: 'Peak Gear',
      token: 'newToken1234',
      destinationUrl: 'https://shop.acme.test/new',
      campaign: 'winter',
      priority: 2,
      url: 'http://localhost:8080/c/newToken1234'
    };
    const calls = stubFetch((call) => {
      const url = new URL(call.url, 'http://localhost');
      if (call.method === 'GET' && url.pathname === '/api/v1/links') return jsonResponse([existingLink]);
      if (call.method === 'GET' && url.pathname === '/api/v1/partners') return jsonResponse(partners);
      if (call.method === 'GET' && url.pathname === '/api/v1/event-types') return jsonResponse(eventTypes);
      if (call.method === 'POST' && url.pathname === '/api/v1/links') return jsonResponse(created);
      throw new Error(`Unexpected call ${call.method} ${call.url}`);
    });
    const { wrapper } = await mountLinks(adminUser);

    expect(wrapper.text()).toContain('Trail Guides');
    expect(wrapper.text()).toContain('http://localhost:8080/c/demoAcme0001');
    expect(wrapper.find('form').exists()).toBe(true);
    expect((wrapper.find('#link-partner').element as HTMLSelectElement).value).toBe('2');
    expect((wrapper.find('#link-event').element as HTMLSelectElement).value).toBe('1');

    await wrapper.find('#link-partner').setValue('3');
    await wrapper.find('#link-destination').setValue(' https://shop.acme.test/new ');
    await wrapper.find('#link-campaign').setValue(' winter ');
    await wrapper.find('#link-priority').setValue('2');
    await wrapper.find('form').trigger('submit');
    await flushPromises();

    const post = calls.find((call) => call.method === 'POST' && call.url === '/api/v1/links')!;
    expect(post.body).toEqual({
      programId: 1,
      partnerId: 3,
      eventTypeId: 1,
      destinationUrl: 'https://shop.acme.test/new',
      campaign: 'winter',
      priority: 2
    });
    expect(post.headers.Authorization).toBe('Bearer session-token-123');

    expect(wrapper.text()).toContain('New link ready');
    expect(wrapper.text()).toContain('http://localhost:8080/c/newToken1234');
    expect(wrapper.text()).toContain('data-program="acme"');
    expect(wrapper.find('.created-card').exists()).toBe(true);
    wrapper.unmount();
  });

  it('shows server validation errors next to the create form', async () => {
    stubFetch((call) => {
      const url = new URL(call.url, 'http://localhost');
      if (url.pathname === '/api/v1/links' && call.method === 'GET') return jsonResponse([]);
      if (url.pathname === '/api/v1/partners') return jsonResponse(partners);
      if (url.pathname === '/api/v1/event-types') return jsonResponse(eventTypes);
      if (url.pathname === '/api/v1/links' && call.method === 'POST') {
        return jsonResponse(
          {
            title: 'Invalid request',
            detail: 'One or more fields are invalid',
            errors: [{ field: 'destinationUrl', message: 'must be an absolute http(s) URL' }]
          },
          400
        );
      }
      throw new Error(`Unexpected call ${call.method} ${call.url}`);
    });
    const { wrapper } = await mountLinks(adminUser);

    await wrapper.find('#link-destination').setValue('ftp://wrong');
    await wrapper.find('form').trigger('submit');
    await flushPromises();

    expect(wrapper.find('[role="alert"]').text()).toContain('destinationUrl must be an absolute http(s) URL');
    expect(wrapper.find('.created-card').exists()).toBe(false);
    wrapper.unmount();
  });

  it('shows a read-only note and no create form to a viewer', async () => {
    stubFetch((call) => {
      const url = new URL(call.url, 'http://localhost');
      if (url.pathname === '/api/v1/links') return jsonResponse([existingLink]);
      if (url.pathname === '/api/v1/partners') return jsonResponse(partners);
      if (url.pathname === '/api/v1/event-types') return jsonResponse(eventTypes);
      throw new Error(`Unexpected call ${call.url}`);
    });
    const { wrapper } = await mountLinks(viewerUser);

    expect(wrapper.text()).toContain('Creating links needs an admin');
    expect(wrapper.find('form').exists()).toBe(false);
    expect(wrapper.text()).not.toContain('Create link');
    expect(wrapper.text()).toContain('http://localhost:8080/c/demoAcme0001');
    wrapper.unmount();
  });
});
