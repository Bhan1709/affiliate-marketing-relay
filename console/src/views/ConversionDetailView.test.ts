import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { flushPromises, mount } from '@vue/test-utils';
import { createPinia, setActivePinia } from 'pinia';
import { createMemoryHistory } from 'vue-router';
import { createAppRouter } from '../router';
import { adminUser, jsonResponse, seedSession, stubFetch } from '../test/helpers';
import ConversionDetailView from './ConversionDetailView.vue';

const baseDetail = {
  id: 10,
  programId: 1,
  program: 'acme',
  programName: 'Acme Outdoors',
  eventTypeId: 1,
  eventTypeName: 'Online Sale',
  eventTypeKind: 'SALE',
  orderRef: 'ORD-1042',
  amount: 129.5,
  currency: 'USD',
  status: 'ATTRIBUTED',
  rejectionReason: null,
  source: 'TAG',
  clickId: 'click-b',
  occurredAt: '2026-12-20T10:00:00Z',
  receivedAt: '2026-12-20T10:00:02Z',
  attribution: {
    id: 5,
    clickId: 'click-b',
    partnerId: 2,
    partnerName: 'Trail Guides',
    policy: 'LAST_CLICK',
    referralWindowDays: 30,
    payoutType: 'PERCENT',
    payoutValue: 8,
    commissionAmount: 10.36,
    commissionCurrency: 'USD',
    decidedAt: '2026-12-20T10:00:05Z',
    reason: {
      policy: 'LAST_CLICK',
      windowDays: 30,
      candidateCount: 2,
      winner: { clickId: 'click-b', partnerId: 2 },
      rejected: [{ clickId: 'click-a', partnerId: 3, reason: 'SUPERSEDED_BY_LATER_CLICK' }]
    }
  },
  items: [{ sku: 'PACK-40', quantity: 2, price: 64.75 }],
  ledger: [
    {
      id: 7,
      kind: 'CREDIT',
      amount: 10.36,
      currency: 'USD',
      occurredAt: '2026-12-20T10:00:00Z',
      createdAt: '2026-12-20T10:00:05Z'
    }
  ],
  outbox: [
    {
      id: 3,
      eventType: 'ATTRIBUTION_DECIDED',
      status: 'DONE',
      attempts: 1,
      nextAttemptAt: null,
      processedAt: '2026-12-20T10:00:06Z',
      createdAt: '2026-12-20T10:00:02Z',
      lastError: null
    }
  ]
};

async function mountDetail(path: string) {
  seedSession(adminUser);
  const pinia = createPinia();
  setActivePinia(pinia);
  const router = createAppRouter(createMemoryHistory());
  await router.push(path);
  await router.isReady();
  const wrapper = mount(ConversionDetailView, { global: { plugins: [pinia, router] } });
  await flushPromises();
  return { wrapper, router };
}

beforeEach(() => {
  localStorage.clear();
});

afterEach(() => {
  vi.unstubAllGlobals();
});

describe('ConversionDetailView', () => {
  it('shows the sale, the Why panel, items, ledger and outbox', async () => {
    const calls = stubFetch((call) => {
      expect(call.url).toBe('/api/v1/conversions/10');
      expect(call.headers.Authorization).toBe('Bearer session-token-123');
      return jsonResponse(baseDetail);
    });

    const { wrapper } = await mountDetail('/conversions/10');

    expect(calls).toHaveLength(1);
    const text = wrapper.text();
    expect(text).toContain('ORD-1042');
    expect(text).toContain('Acme Outdoors');
    expect(text).toContain('$129.50');
    expect(text).toContain('Trail Guides');
    expect(text).toContain('$10.36');

    // The shared Why panel explains the stored decision.
    expect(wrapper.find('.why-panel').exists()).toBe(true);
    expect(wrapper.get('#why-panel-title').text()).toBe('Why this partner won');
    expect(text).toContain('Last click');
    expect(text).toContain('Superseded by a later click.');

    expect(text).toContain('PACK-40');
    expect(text).toContain('CREDIT');
    expect(text).toContain('ATTRIBUTION_DECIDED');
    expect(text).toContain('DONE');

    expect(wrapper.find('a[href="/conversions"]').exists()).toBe(true);
    wrapper.unmount();
  });

  it('explains a rejected sale in words instead of a Why panel', async () => {
    stubFetch(() =>
      jsonResponse({
        ...baseDetail,
        id: 11,
        status: 'REJECTED',
        rejectionReason: 'OUTSIDE_REFERRAL_WINDOW',
        attribution: null,
        ledger: [],
        outbox: [],
        items: []
      })
    );

    const { wrapper } = await mountDetail('/conversions/11');

    const text = wrapper.text();
    expect(text).toContain('Why this sale was not attributed');
    expect(text).toContain('The click is outside the referral window.');
    // No stored reasoning to show, so the shared Why panel is not rendered.
    expect(wrapper.find('#why-panel-title').exists()).toBe(false);
    expect(text).toContain('No money has been written for this sale.');
    expect(text).toContain('This report did not include line items.');
    wrapper.unmount();
  });

  it('shows a waiting message while attribution is still pending', async () => {
    stubFetch(() =>
      jsonResponse({
        ...baseDetail,
        id: 12,
        status: 'PENDING',
        attribution: null,
        ledger: [],
        outbox: [
          {
            id: 9,
            eventType: 'ATTRIBUTION_DECIDED',
            status: 'NEW',
            attempts: 0,
            nextAttemptAt: '2026-12-20T10:00:04Z',
            processedAt: null,
            createdAt: '2026-12-20T10:00:02Z',
            lastError: null
          }
        ]
      })
    );

    const { wrapper } = await mountDetail('/conversions/12');

    expect(wrapper.text()).toContain('Waiting for the worker');
    expect(wrapper.text()).toContain('Pending');
    expect(wrapper.text()).toContain('NEW');
    wrapper.unmount();
  });

  it('shows a friendly error when the conversion does not exist', async () => {
    stubFetch(() => jsonResponse({ title: 'Not found', detail: 'Conversion 999 not found' }, 404));

    const { wrapper } = await mountDetail('/conversions/999');

    expect(wrapper.find('[role="alert"]').text()).toBe('Conversion 999 not found');
    wrapper.unmount();
  });
});
