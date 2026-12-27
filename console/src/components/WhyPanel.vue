<script setup lang="ts">
import { computed } from 'vue';
import type { AttributionReason } from '../types/attribution';
import { policyLabels, readableReason } from '../utils/attribution';

const props = defineProps<{ reason: AttributionReason }>();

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
