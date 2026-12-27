import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { flushPromises, mount } from '@vue/test-utils';
import { createPinia, setActivePinia } from 'pinia';
import { createMemoryHistory } from 'vue-router';
import { createAppRouter } from '../router';
import { useProgramStore } from '../stores/program';
import { adminUser, demoProgram, jsonResponse, seedSession, stubFetch, viewerUser } from '../test/helpers';
import SimulatorView from './SimulatorView.vue';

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

const partners = [
  { id: 2, programId: 1, name: 'Trail Guides', slug: 'trail-guides', status: 'ACTIVE' },
  { id: 3, programId: 1, name: 'Peak Gear', slug: 'peak-gear', status: 'ACTIVE' }
];

const attributed = {
  attributed: true,
  rejectionReason: null,
  policy: 'LAST_CLICK',
  windowDays: 30,
  winner: { clickId: 'click-b', partnerId: 3 },
  payoutType: 'PERCENT',
  payoutValue: 8,
  commissionAmount: 16,
  reason: {
    policy: 'LAST_CLICK',
    windowDays: 30,
    candidateCount: 2,
    winner: { clickId: 'click-b', partnerId: 3 },
    rejected: [{ clickId: 'click-a', partnerId: 2, reason: 'SUPERSEDED_BY_LATER_CLICK' }]
  },
  partnerNames: { '2': 'Trail Guides', '3': 'Peak Gear' }
};

async function mountSimulator(user = adminUser) {
  seedSession(user);
  const pinia = createPinia();
  setActivePinia(pinia);
  const program = useProgramStore();
  program.programs = [demoProgram];
  program.currentSlug = 'acme';
  const router = createAppRouter(createMemoryHistory());
  await router.push('/simulator');
  await router.isReady();
  const wrapper = mount(SimulatorView, { global: { plugins: [pinia, router] } });
  await flushPromises();
  return { wrapper, router };
}

function simulateCalls(calls: { url: string; method: string }[]) {
  return calls.filter((call) => call.url === '/api/v1/simulations/attribution');
}

beforeEach(() => {
  localStorage.clear();
});

afterEach(() => {
  vi.unstubAllGlobals();
});

describe('SimulatorView', () => {
  it('sends a journey to the dry-run endpoint and shows the decision with a Why panel', async () => {
    const calls = stubFetch((call) => {
      const url = new URL(call.url, 'http://localhost');
      if (url.pathname === '/api/v1/event-types') return jsonResponse(eventTypes);
      if (url.pathname === '/api/v1/partners') return jsonResponse(partners);
      if (url.pathname === '/api/v1/simulations/attribution') {
        return jsonResponse(attributed);
      }
      throw new Error(`Unexpected call ${call.url}`);
    });
    const { wrapper } = await mountSimulator();

    expect(wrapper.findAll('.click-row')).toHaveLength(2);
    expect(wrapper.find('#sim-event-type').element).toHaveProperty('value', 'Online Sale');

    await wrapper.find('#sim-amount').setValue('200');
    await wrapper.findAll('button').find((button) => button.text() === 'Run simulation')!.trigger('click');
    await flushPromises();

    const simulations = simulateCalls(calls);
    expect(simulations).toHaveLength(1);
    const request = calls.find((call) => call.url === '/api/v1/simulations/attribution')!.body as Record<
      string,
      unknown
    >;
    expect(request.program).toBe('acme');
    expect(request.eventType).toBe('Online Sale');
    expect(request.amount).toBe(200);
    expect(request.visitorId).toBe('shopper-1');
    expect(typeof request.occurredAt).toBe('string');
    expect(Number.isNaN(Date.parse(request.occurredAt as string))).toBe(false);
    expect(request.policy).toBeUndefined();
    expect(request.cartTouches).toEqual([]);
    const clicks = request.clicks as Record<string, unknown>[];
    expect(clicks).toHaveLength(2);
    expect(clicks.map((click) => click.clickId)).toEqual(['click-a', 'click-b']);
    expect(clicks.map((click) => click.partnerId)).toEqual([2, 3]);
    expect(clicks.every((click) => click.bot === false && click.partnerActive === true)).toBe(true);
    expect(clicks.every((click) => !Number.isNaN(Date.parse(click.clickedAt as string)))).toBe(true);

    const text = wrapper.text();
    expect(text).toContain('Peak Gear wins the sale');
    expect(text).toContain('$16.00');
    expect(text).toContain('Last click');
    expect(wrapper.get('#why-panel-title').text()).toBe('Why this partner won');
    expect(text).toContain('Superseded by a later click.');
    wrapper.unmount();
  });

  it('allows a viewer to dry-run a rejected journey and explains the rejection', async () => {
    const calls = stubFetch((call) => {
      const url = new URL(call.url, 'http://localhost');
      if (url.pathname === '/api/v1/event-types') return jsonResponse(eventTypes);
      if (url.pathname === '/api/v1/partners') return jsonResponse(partners);
      if (url.pathname === '/api/v1/simulations/attribution') {
        return jsonResponse({
          attributed: false,
          rejectionReason: 'NO_ELIGIBLE_CLICK',
          policy: 'LAST_TO_CART',
          windowDays: 14,
          winner: null,
          payoutType: 'PERCENT',
          payoutValue: 8,
          commissionAmount: 0,
          reason: {
            policy: 'LAST_TO_CART',
            windowDays: 14,
            candidateCount: 1,
            winner: null,
            rejected: [{ clickId: 'click-a', partnerId: 2, reason: 'NO_CART_EVENT' }],
            rejectionReason: 'NO_ELIGIBLE_CLICK'
          },
          partnerNames: {}
        });
      }
      throw new Error(`Unexpected call ${call.url}`);
    });
    const { wrapper } = await mountSimulator(viewerUser);

    // Remove both seeded clicks.
    while (wrapper.findAll('.click-row').length > 0) {
      const remove = wrapper.findAll('.click-row button').find((button) => button.text() === 'Remove')!;
      await remove.trigger('click');
    }
    await wrapper.find('#sim-policy').setValue('LAST_TO_CART');
    await wrapper.findAll('button').find((button) => button.text() === 'Run simulation')!.trigger('click');
    await flushPromises();

    const request = calls.find((call) => call.url === '/api/v1/simulations/attribution')!.body as Record<
      string,
      unknown
    >;
    expect(request.clicks).toEqual([]);
    expect(request.policy).toBe('LAST_TO_CART');

    const text = wrapper.text();
    expect(text).toContain('No partner is credited');
    expect(text).toContain('No eligible click was found for this sale.');
    expect(text).toContain('There was no add-to-cart event tied to this click.');
    expect(wrapper.get('#why-panel-title').text()).toBe('Why this sale was not attributed');
    wrapper.unmount();
  });

  it('validates the form before calling the server and sends optional overrides', async () => {
    const calls = stubFetch((call) => {
      const url = new URL(call.url, 'http://localhost');
      if (url.pathname === '/api/v1/event-types') return jsonResponse(eventTypes);
      if (url.pathname === '/api/v1/partners') return jsonResponse(partners);
      if (url.pathname === '/api/v1/simulations/attribution') return jsonResponse(attributed);
      throw new Error(`Unexpected call ${call.url}`);
    });
    const { wrapper } = await mountSimulator();

    await wrapper.find('#sim-amount').setValue('');
    await wrapper.findAll('button').find((button) => button.text() === 'Run simulation')!.trigger('click');
    await flushPromises();
    expect(wrapper.find('[role="alert"]').text()).toBe('Enter a sale amount of zero or more.');
    expect(simulateCalls(calls)).toHaveLength(0);

    await wrapper.find('#sim-amount').setValue('250');
    await wrapper.find('#sim-window').setValue('7');
    await wrapper.find('#sim-payout-type').setValue('FLAT');
    await wrapper.find('#sim-payout-value').setValue('12.5');
    const firstClick = wrapper.findAll('.click-row')[0];
    await firstClick.find('input[type="checkbox"]').setValue(true);
    await wrapper.findAll('button').find((button) => button.text() === 'Run simulation')!.trigger('click');
    await flushPromises();

    const request = calls.find((call) => call.url === '/api/v1/simulations/attribution')!.body as Record<
      string,
      unknown
    >;
    expect(request.windowDays).toBe(7);
    expect(request.payoutType).toBe('FLAT');
    expect(request.payoutValue).toBe(12.5);
    expect((request.clicks as Record<string, unknown>[])[0].bot).toBe(true);
    wrapper.unmount();
  });
});
