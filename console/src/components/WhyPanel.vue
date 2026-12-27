<script setup lang="ts">
import { computed } from 'vue';
import type { AttributionReason, CreditPolicy } from '../types/attribution';

const props = defineProps<{ reason: AttributionReason }>();

const policyLabels: Record<CreditPolicy, string> = {
  LAST_CLICK: 'Last click',
  FIRST_CLICK: 'First click',
  LAST_TO_CART: 'Last to cart'
};

const reasonLabels: Record<string, string> = {
  NO_ELIGIBLE_CLICK: 'No eligible click was found for this sale.',
  WRONG_PROGRAM: 'This click belongs to another program.',
  DIFFERENT_VISITOR: 'This click belongs to a different visitor.',
  BOT_CLICK: 'This click was flagged as a bot.',
  PARTNER_NOT_ACTIVE: 'The partner is no longer active.',
  CLICK_AFTER_CONVERSION: 'The click happened after the sale.',
  OUTSIDE_REFERRAL_WINDOW: 'The click is outside the referral window.',
  NO_CART_EVENT: 'There was no add-to-cart event tied to this click.',
  SUPERSEDED_BY_LATER_CLICK: 'Superseded by a later click.',
  SUPERSEDED_BY_EARLIER_CLICK: 'Superseded by an earlier click.',
  SUPERSEDED_BY_LATER_CART: 'Superseded by a later add-to-cart event.'
};

function readableReason(code: string): string {
  if (reasonLabels[code]) return reasonLabels[code];
  return code
    .toLowerCase()
    .split('_')
    .filter(Boolean)
    .join(' ')
    .replace(/^./, (letter) => letter.toUpperCase()) + '.';
}

const policyLabel = computed(() => policyLabels[props.reason.policy] ?? props.reason.policy);
const rejectionLabel = computed(() =>
  props.reason.rejectionReason ? readableReason(props.reason.rejectionReason) : ''
);
const rejectedRows = computed(() =>
  (props.reason.rejected ?? []).map((entry) => ({
    ...entry,
    explanation: readableReason(entry.reason)
  }))
);
</script>

<template>
  <section class="why-panel" aria-labelledby="why-panel-title">
    <header>
      <p class="eyebrow">Attribution reasoning</p>
      <h2 id="why-panel-title">
        {{ reason.winner ? 'Why this partner won' : 'Why this sale was not attributed' }}
      </h2>
    </header>

    <dl class="why-facts">
      <div>
        <dt>Policy</dt>
        <dd>{{ policyLabel }}</dd>
      </div>
      <div>
        <dt>Referral window</dt>
        <dd>{{ reason.windowDays }} days</dd>
      </div>
      <div>
        <dt>Clicks considered</dt>
        <dd>{{ reason.candidateCount }}</dd>
      </div>
    </dl>

    <div v-if="reason.winner" class="why-winner">
      <h3>Winner</h3>
      <p>
        <strong>Partner #{{ reason.winner.partnerId }}</strong>
        earned the sale with click
        <code>{{ reason.winner.clickId }}</code>.
      </p>
    </div>

    <div v-else class="why-rejected">
      <h3>Rejected</h3>
      <p>{{ rejectionLabel || 'No eligible click was found for this sale.' }}</p>
    </div>

    <div v-if="rejectedRows.length > 0" class="why-rejected-list">
      <h3>Other clicks considered</h3>
      <ul>
        <li v-for="entry in rejectedRows" :key="`${entry.clickId}-${entry.reason}`">
          <span class="why-click">{{ entry.clickId }}</span>
          <span class="why-partner">Partner #{{ entry.partnerId }}</span>
          <span class="why-reason">{{ entry.explanation }}</span>
        </li>
      </ul>
    </div>
  </section>
</template>
