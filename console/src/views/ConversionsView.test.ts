import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { flushPromises, mount } from '@vue/test-utils';
import { createPinia, setActivePinia } from 'pinia';
import { createMemoryHistory } from 'vue-router';
import { createAppRouter } from '../router';
import { useAuthStore } from '../stores/auth';
import { useProgramStore } from '../stores/program';
import { adminUser, demoProgram, jsonResponse, seedSession, stubFetch } from '../test/helpers';
import ConversionsView from './ConversionsView.vue';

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

const partners = [{ id: 2, programId: 1, name: 'Trail Guides', slug: 'trail-guides', status: 'ACTIVE' }];

function conversionRow(id: number, orderRef: string, status: string) {
  return {
    id,
    orderRef,
    eventTypeId: 1,
    eventTypeName: 'Online Sale',
    eventTypeKind: 'SALE',
    amount: 129.5,
    currency: 'USD',
    status,
    rejectionReason: status === 'REJECTED' ? 'OUTSIDE_REFERRAL_WINDOW' : null,
    source: 'TAG',
    clickId: 'click-1',
    occurredAt: '2026-12-20T10:00:00Z',
    receivedAt: '2026-12-20T10:00:02Z',
    partnerId: status === 'REJECTED' ? null : 2,
    partnerName: status === 'REJECTED' ? null : 'Trail Guides',
    commissionAmount: status === 'REJECTED' ? null : 10.36,
    commissionCurrency: status === 'REJECTED' ? null : 'USD'
  };
}

function page(items: ReturnType<typeof conversionRow>[], pageNumber = 2, total = 41) {
  return {
    items,
    page: pageNumber,
    pageSize: 20,
    total,
    totalPages: Math.ceil(total / 20)
  };
}

beforeEach(() => {
  localStorage.clear();
  vi.unstubAllGlobals();
});

afterEach(() => {
  vi.unstubAllGlobals();
});

async function mountConversions(path: string) {
  seedSession(adminUser);
  const pinia = createPinia();
  setActivePinia(pinia);
  const auth = useAuthStore();
  const program = useProgramStore();
  program.programs = [demoProgram];
  program.currentSlug = 'acme';
  expect(auth.token).toBe('session-token-123');

  const router = createAppRouter(createMemoryHistory());
  await router.push(path);
  await router.isReady();
  const wrapper = mount(ConversionsView, { global: { plugins: [pinia, router] } });
  await flushPromises();
  return { wrapper, router, program };
}

describe('ConversionsView', () => {
  it('reads filters from the URL query and sends them to the server', async () => {
    const calls = stubFetch((call) => {
      const url = new URL(call.url, 'http://localhost');
      if (url.pathname === '/api/v1/event-types') return jsonResponse(eventTypes);
      if (url.pathname === '/api/v1/partners') return jsonResponse(partners);
      if (url.pathname === '/api/v1/conversions') {
        if (url.searchParams.get('status') === 'REJECTED') {
          return jsonResponse(page([conversionRow(11, 'ORD-9001', 'REJECTED')], 1, 1));
        }
        return jsonResponse(page([conversionRow(10, 'ORD-1042', 'ATTRIBUTED')], 2, 41));
      }
      throw new Error(`Unexpected call ${call.url}`);
    });

    const { wrapper } = await mountConversions(
      '/conversions?status=ATTRIBUTED&partnerId=2&from=2026-12-01&to=2026-12-27&q=ORD&page=2'
    );

    const listCall = calls.find((call) => call.url.startsWith('/api/v1/conversions'));
    expect(listCall).toBeDefined();
    const listUrl = new URL(listCall!.url, 'http://localhost');
    expect(listUrl.searchParams.get('program')).toBe('acme');
    expect(listUrl.searchParams.get('status')).toBe('ATTRIBUTED');
    expect(listUrl.searchParams.get('partnerId')).toBe('2');
    expect(listUrl.searchParams.get('from')).toBe('2026-12-01');
    expect(listUrl.searchParams.get('to')).toBe('2026-12-27');
    expect(listUrl.searchParams.get('q')).toBe('ORD');
    expect(listUrl.searchParams.get('page')).toBe('2');
    expect(listUrl.searchParams.get('pageSize')).toBe('20');
    expect(listCall!.headers.Authorization).toBe('Bearer session-token-123');

    expect((wrapper.find('#filter-status').element as HTMLSelectElement).value).toBe('ATTRIBUTED');
    expect((wrapper.find('#filter-partner').element as HTMLSelectElement).value).toBe('2');
    expect((wrapper.find('#filter-q').element as HTMLInputElement).value).toBe('ORD');

    expect(wrapper.text()).toContain('ORD-1042');
    expect(wrapper.text()).toContain('Trail Guides');
    expect(wrapper.text()).toContain('Attributed');
    expect(wrapper.text()).toContain('Page 2 of 3');
    expect(wrapper.text()).toContain('41 conversions');
    expect(wrapper.find('a[href="/conversions/10"]').exists()).toBe(true);
    wrapper.unmount();
  });

  it('applies filters by changing the URL query and resets to page one', async () => {
    const calls = stubFetch((call) => {
      const url = new URL(call.url, 'http://localhost');
      if (url.pathname === '/api/v1/event-types') return jsonResponse(eventTypes);
      if (url.pathname === '/api/v1/partners') return jsonResponse(partners);
      if (url.pathname === '/api/v1/conversions') {
        if (url.searchParams.get('status') === 'REJECTED') {
          return jsonResponse(page([conversionRow(11, 'ORD-9001', 'REJECTED')], 1, 1));
        }
        return jsonResponse(page([conversionRow(10, 'ORD-1042', 'ATTRIBUTED')], 2, 41));
      }
      throw new Error(`Unexpected call ${call.url}`);
    });

    const { wrapper, router } = await mountConversions(
      '/conversions?status=ATTRIBUTED&partnerId=2&from=2026-12-01&to=2026-12-27&q=ORD&page=2'
    );

    await wrapper.find('#filter-status').setValue('REJECTED');
    await wrapper.find('#filter-q').setValue('  ORD-9  ');
    await wrapper.find('form').trigger('submit');
    await flushPromises();

    expect(router.currentRoute.value.fullPath).toBe(
      '/conversions?status=REJECTED&partnerId=2&from=2026-12-01&to=2026-12-27&q=ORD-9'
    );
    const lastListCall = calls.filter((call) => call.url.startsWith('/api/v1/conversions')).at(-1)!;
    const lastUrl = new URL(lastListCall.url, 'http://localhost');
    expect(lastUrl.searchParams.get('status')).toBe('REJECTED');
    expect(lastUrl.searchParams.get('q')).toBe('ORD-9');
    expect(lastUrl.searchParams.get('page')).toBe('1');

    expect(wrapper.text()).toContain('ORD-9001');
    expect(wrapper.text()).toContain('OUTSIDE_REFERRAL_WINDOW');
    expect(wrapper.text()).toContain('Page 1 of 1');
    wrapper.unmount();
  });

  it('keeps filters when paging and clears them all with Clear', async () => {
    stubFetch((call) => {
      const url = new URL(call.url, 'http://localhost');
      if (url.pathname === '/api/v1/event-types') return jsonResponse(eventTypes);
      if (url.pathname === '/api/v1/partners') return jsonResponse(partners);
      if (url.pathname === '/api/v1/conversions') {
        return jsonResponse(page([conversionRow(10, 'ORD-1042', 'ATTRIBUTED')], 2, 41));
      }
      throw new Error(`Unexpected call ${call.url}`);
    });

    const { wrapper, router } = await mountConversions('/conversions?status=ATTRIBUTED&page=2');

    const buttons = wrapper.findAll('.pager button');
    const next = buttons.find((button) => button.text() === 'Next')!;
    const previous = buttons.find((button) => button.text() === 'Previous')!;
    expect(previous.attributes('disabled')).toBeUndefined();
    expect(next.attributes('disabled')).toBeUndefined();

    await next.trigger('click');
    await flushPromises();
    expect(router.currentRoute.value.fullPath).toBe('/conversions?status=ATTRIBUTED&page=3');

    await wrapper.findAll('.filter-actions button').find((button) => button.text() === 'Clear')!.trigger('click');
    await flushPromises();
    expect(router.currentRoute.value.fullPath).toBe('/conversions');
    wrapper.unmount();
  });

  it('shows an empty state and an error from the server', async () => {
    let fail = false;
    stubFetch((call) => {
      const url = new URL(call.url, 'http://localhost');
      if (url.pathname === '/api/v1/event-types') return jsonResponse(eventTypes);
      if (url.pathname === '/api/v1/partners') return jsonResponse(partners);
      if (url.pathname === '/api/v1/conversions') {
        if (fail) return jsonResponse({ title: 'Invalid request', detail: 'from must be on or before to' }, 400);
        return jsonResponse({ items: [], page: 1, pageSize: 20, total: 0, totalPages: 0 });
      }
      throw new Error(`Unexpected call ${call.url}`);
    });

    const { wrapper } = await mountConversions('/conversions');
    expect(wrapper.text()).toContain('No conversions match these filters.');

    fail = true;
    await wrapper.find('#filter-from').setValue('2026-12-27');
    await wrapper.find('#filter-to').setValue('2026-12-01');
    await wrapper.find('form').trigger('submit');
    await flushPromises();

    expect(wrapper.find('[role="alert"]').text()).toBe('from must be on or before to');
    wrapper.unmount();
  });
});
