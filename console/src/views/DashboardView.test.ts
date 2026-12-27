import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { flushPromises, mount } from '@vue/test-utils';
import { createPinia, setActivePinia } from 'pinia';
import { createMemoryHistory } from 'vue-router';
import { createAppRouter } from '../router';
import { useProgramStore } from '../stores/program';
import { adminUser, demoProgram, jsonResponse, seedSession, stubFetch } from '../test/helpers';
import DashboardView from './DashboardView.vue';

function efficacy(days: number) {
  return {
    program: 'acme',
    currency: 'USD',
    from: '2026-12-01',
    to: '2026-12-27',
    days: [
      {
        date: '2026-12-26',
        initiated: 10,
        attributable: 8,
        efficacy: 0.8,
        conversions: 2,
        attributedConversions: 2,
        attributedSalesAmount: 300
      },
      {
        date: '2026-12-27',
        initiated: 0,
        attributable: 0,
        efficacy: null,
        conversions: 0,
        attributedConversions: 0,
        attributedSalesAmount: 0
      }
    ],
    totals: {
      initiated: 10,
      attributable: 8,
      efficacy: 0.8,
      conversions: 2,
      attributedConversions: 2,
      attributedSalesAmount: 300
    },
    requestedDays: days
  };
}

const leaderboard = {
  program: 'acme',
  currency: 'USD',
  partners: [
    {
      id: 2,
      name: 'Trail Guides',
      slug: 'trail-guides',
      status: 'ACTIVE',
      clicks: 10,
      attributedConversions: 2,
      attributedSalesAmount: 300,
      credited: 24,
      reversed: 0,
      netOwed: 24
    }
  ],
  totalNetOwed: 24
};

const failedNotes = [
  {
    id: 9,
    eventType: 'ATTRIBUTION_DECIDED',
    aggregateId: 42,
    status: 'FAILED',
    attempts: 5,
    nextAttemptAt: null,
    createdAt: '2026-12-27T09:00:00Z',
    processedAt: '2026-12-27T09:00:20Z',
    lastError: 'Simulated failure',
    programId: 1,
    orderRef: 'ORD-1042'
  }
];

async function mountDashboard() {
  seedSession(adminUser);
  const pinia = createPinia();
  setActivePinia(pinia);
  const program = useProgramStore();
  program.programs = [demoProgram];
  program.currentSlug = 'acme';
  const router = createAppRouter(createMemoryHistory());
  await router.push('/dashboard');
  await router.isReady();
  const wrapper = mount(DashboardView, { global: { plugins: [pinia, router] } });
  await flushPromises();
  return { wrapper };
}

beforeEach(() => {
  localStorage.clear();
});

afterEach(() => {
  vi.unstubAllGlobals();
});

describe('DashboardView', () => {
  it('renders efficacy, the leaderboard and failed outbox notes, and reloads when the range changes', async () => {
    const calls = stubFetch((call) => {
      const url = new URL(call.url, 'http://localhost');
      if (url.pathname === '/api/v1/reports/efficacy') {
        return jsonResponse(efficacy(Number(url.searchParams.get('days'))));
      }
      if (url.pathname === '/api/v1/reports/partners') return jsonResponse(leaderboard);
      if (url.pathname === '/api/v1/outbox/failed') return jsonResponse(failedNotes);
      throw new Error(`Unexpected call ${call.url}`);
    });
    const { wrapper } = await mountDashboard();

    const text = wrapper.text();
    expect(text).toContain('80.0%');
    expect(text).toContain('8 of 10 clicks reached the tag');
    expect(text).toContain('$300.00');
    expect(text).toContain('2 of 2 conversions credited');
    expect(text).toContain('Trail Guides');
    expect(text).toContain('$24.00');
    expect(text).toContain('ORD-1042');
    expect(text).toContain('Simulated failure');
    expect(text).toContain('5 attempts');

    const efficacyCall = calls.find((call) => call.url.startsWith('/api/v1/reports/efficacy'))!;
    expect(efficacyCall.url).toContain('program=acme');
    expect(efficacyCall.url).toContain('days=14');
    expect(calls.some((call) => call.url.includes('/api/v1/outbox/failed?program=acme'))).toBe(true);
    expect(wrapper.find('a[href="/conversions/42"]').exists()).toBe(true);
    expect(wrapper.find('a[href="/conversions?status=PENDING"]').exists()).toBe(true);

    const thirty = wrapper.findAll('.toolbar button').find((button) => button.text() === '30 days')!;
    await thirty.trigger('click');
    await flushPromises();

    const efficacyCalls = calls.filter((call) => call.url.startsWith('/api/v1/reports/efficacy'));
    expect(efficacyCalls).toHaveLength(2);
    expect(efficacyCalls[1].url).toContain('days=30');
    expect(thirty.attributes('aria-pressed')).toBe('true');
    wrapper.unmount();
  });

  it('shows an empty failed-notes message and a server error', async () => {
    let broken = false;
    stubFetch((call) => {
      const url = new URL(call.url, 'http://localhost');
      if (broken) return jsonResponse({ title: 'Not found', detail: "Unknown program 'acme'" }, 404);
      if (url.pathname === '/api/v1/reports/efficacy') return jsonResponse(efficacy(14));
      if (url.pathname === '/api/v1/reports/partners') return jsonResponse({ ...leaderboard, partners: [], totalNetOwed: 0 });
      if (url.pathname === '/api/v1/outbox/failed') return jsonResponse([]);
      throw new Error(`Unexpected call ${call.url}`);
    });
    const { wrapper } = await mountDashboard();

    expect(wrapper.text()).toContain('No failed notes');
    expect(wrapper.text()).toContain('No partners have been added');

    broken = true;
    await wrapper.findAll('.toolbar button').find((button) => button.text() === '7 days')!.trigger('click');
    await flushPromises();
    expect(wrapper.find('[role="alert"]').text()).toBe("Unknown program 'acme'");
    wrapper.unmount();
  });
});
