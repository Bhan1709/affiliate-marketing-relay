import { describe, expect, it } from 'vitest';
import { mount } from '@vue/test-utils';
import WhyPanel from './WhyPanel.vue';
import type { AttributionReason } from '../types/attribution';

describe('WhyPanel', () => {
  it('explains a winning click and every rejected candidate in readable words', () => {
    const reason: AttributionReason = {
      policy: 'LAST_CLICK',
      windowDays: 30,
      candidateCount: 3,
      winner: { clickId: '01J8ZK4M2Q7X9P3N6T1W8Y5B0R.4c1a9f', partnerId: 7 },
      rejected: [
        { clickId: '01J8ZA1234567890ABCDEFGHJK.9d3e12', partnerId: 9, reason: 'SUPERSEDED_BY_LATER_CLICK' },
        { clickId: '01J8QW1234567890ABCDEFGHJK.ba71c0', partnerId: 2, reason: 'OUTSIDE_REFERRAL_WINDOW' }
      ]
    };

    const wrapper = mount(WhyPanel, { props: { reason } });

    expect(wrapper.get('#why-panel-title').text()).toBe('Why this partner won');
    expect(wrapper.text()).toContain('Last click');
    expect(wrapper.text()).toContain('30 days');
    expect(wrapper.text()).toContain('Partner #7');
    expect(wrapper.text()).toContain('01J8ZK4M2Q7X9P3N6T1W8Y5B0R.4c1a9f');
    expect(wrapper.text()).toContain('Superseded by a later click.');
    expect(wrapper.text()).toContain('The click is outside the referral window.');
    expect(wrapper.text()).not.toContain('SUPERSEDED_BY_LATER_CLICK');
    expect(wrapper.findAll('li')).toHaveLength(2);
  });

  it('explains a rejected sale without showing raw json', () => {
    const reason: AttributionReason = {
      policy: 'LAST_TO_CART',
      windowDays: 14,
      candidateCount: 1,
      winner: null,
      rejected: [{ clickId: 'click-1', partnerId: 4, reason: 'NO_CART_EVENT' }],
      rejectionReason: 'NO_ELIGIBLE_CLICK'
    };

    const wrapper = mount(WhyPanel, { props: { reason } });

    expect(wrapper.get('#why-panel-title').text()).toBe('Why this sale was not attributed');
    expect(wrapper.text()).toContain('Last to cart');
    expect(wrapper.text()).toContain('14 days');
    expect(wrapper.text()).toContain('No eligible click was found for this sale.');
    expect(wrapper.text()).toContain('There was no add-to-cart event tied to this click.');
    expect(wrapper.text()).not.toContain('{');
  });

  it('falls back to a title-cased sentence for unknown reason codes', () => {
    const reason: AttributionReason = {
      policy: 'FIRST_CLICK',
      windowDays: 30,
      candidateCount: 2,
      winner: { clickId: 'click-win', partnerId: 1 },
      rejected: [{ clickId: 'click-2', partnerId: 3, reason: 'NEW_RULE_SAYS_NO' }]
    };

    const wrapper = mount(WhyPanel, { props: { reason } });

    expect(wrapper.text()).toContain('New rule says no.');
  });
});
