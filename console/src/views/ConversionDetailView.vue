<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { RouterLink, useRoute } from 'vue-router';
import WhyPanel from '../components/WhyPanel.vue';
import { errorMessage } from '../api/http';
import { reportingApi } from '../api/reporting';
import type { ConversionDetail } from '../api/types';
import { useAuthStore } from '../stores/auth';
import { readableReason, statusLabels } from '../utils/attribution';
import { formatDateTime, formatMoney, formatPayout } from '../utils/format';

const auth = useAuthStore();
const route = useRoute();

const detail = ref<ConversionDetail | null>(null);
const loading = ref(false);
const error = ref('');
let requestId = 0;

const rejectionSentence = computed(() => {
  if (!detail.value || detail.value.attribution) return '';
  const code = detail.value.rejectionReason || 'NO_ELIGIBLE_CLICK';
  return readableReason(code);
});

async function load() {
  const token = auth.token;
  const id = route.params.id;
  if (!token || typeof id !== 'string' || !id) return;
  const current = ++requestId;
  loading.value = true;
  error.value = '';
  try {
    const response = await reportingApi.conversion(token, id);
    if (current !== requestId) return;
    detail.value = response;
  } catch (failure) {
    if (current !== requestId) return;
    detail.value = null;
    error.value = errorMessage(failure, 'Could not load this conversion.');
  } finally {
    if (current === requestId) loading.value = false;
  }
}

watch(() => [auth.token, route.params.id], load, { immediate: true });
</script>

<template>
  <div class="page">
    <p>
      <RouterLink :to="{ name: 'conversions' }" class="back-link">← All conversions</RouterLink>
    </p>

    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <p v-else-if="loading && !detail" class="muted" role="status">Loading conversion…</p>

    <template v-if="detail">
      <header class="page-header">
        <div>
          <p class="eyebrow">Conversion #{{ detail.id }}</p>
          <h1>
            {{ detail.orderRef }}
            <span class="badge" :class="`status-${detail.status.toLowerCase()}`">
              {{ statusLabels[detail.status] }}
            </span>
          </h1>
          <p class="hint">
            {{ detail.eventTypeName }} at {{ detail.programName }} ·
            {{ formatDateTime(detail.occurredAt) }}
          </p>
        </div>
      </header>

      <section class="card">
        <p class="eyebrow">Sale</p>
        <dl class="fact-grid">
          <div>
            <dt>Amount</dt>
            <dd>{{ formatMoney(detail.amount, detail.currency) }}</dd>
          </div>
          <div>
            <dt>Status</dt>
            <dd>{{ statusLabels[detail.status] }}</dd>
          </div>
          <div>
            <dt>Event type</dt>
            <dd>{{ detail.eventTypeName }}</dd>
          </div>
          <div>
            <dt>Source</dt>
            <dd>{{ detail.source === 'TAG' ? 'Shop tag' : 'Server report' }}</dd>
          </div>
          <div>
            <dt>Occurred</dt>
            <dd>{{ formatDateTime(detail.occurredAt) }}</dd>
          </div>
          <div>
            <dt>Received</dt>
            <dd>{{ formatDateTime(detail.receivedAt) }}</dd>
          </div>
          <div class="fact-wide">
            <dt>Click ID on the report</dt>
            <dd><code v-if="detail.clickId">{{ detail.clickId }}</code><span v-else>None</span></dd>
          </div>
        </dl>
      </section>

      <section v-if="detail.attribution" class="card">
        <p class="eyebrow">Attribution</p>
        <dl class="fact-grid">
          <div>
            <dt>Partner</dt>
            <dd>{{ detail.attribution.partnerName }}</dd>
          </div>
          <div>
            <dt>Commission</dt>
            <dd>
              {{ formatMoney(detail.attribution.commissionAmount, detail.attribution.commissionCurrency) }}
            </dd>
          </div>
          <div>
            <dt>Payout rule</dt>
            <dd>
              {{ formatPayout(detail.attribution.payoutType, detail.attribution.payoutValue, detail.attribution.commissionCurrency) }}
              <span class="muted">({{ detail.attribution.payoutType.toLowerCase() }})</span>
            </dd>
          </div>
          <div>
            <dt>Decided</dt>
            <dd>{{ formatDateTime(detail.attribution.decidedAt) }}</dd>
          </div>
        </dl>
        <WhyPanel :reason="detail.attribution.reason" />
      </section>

      <section v-else-if="detail.status === 'REJECTED'" class="card why-panel">
        <header>
          <p class="eyebrow">Attribution reasoning</p>
          <h2>Why this sale was not attributed</h2>
        </header>
        <p class="rejection-lead">{{ rejectionSentence }}</p>
        <p class="hint">
          Relay stores the full click-by-click reasoning when a click wins. For a rejected
          sale it keeps the final rejection code, shown above in plain words.
        </p>
      </section>

      <section v-else-if="detail.status === 'PENDING'" class="card">
        <p class="eyebrow">Attribution</p>
        <h2>Waiting for the worker</h2>
        <p class="hint">
          No decision has been written yet. If the outbox note below keeps failing, it will
          appear under failed notes on the dashboard.
        </p>
      </section>

      <section class="card">
        <p class="eyebrow">Items</p>
        <h2>What was purchased</h2>
        <div v-if="detail.items.length > 0" class="table-wrap">
          <table class="data-table">
            <thead>
              <tr>
                <th scope="col">SKU</th>
                <th scope="col" class="num">Quantity</th>
                <th scope="col" class="num">Price</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="(item, index) in detail.items" :key="`${item.sku}-${index}`">
                <td><code>{{ item.sku }}</code></td>
                <td class="num">{{ item.quantity }}</td>
                <td class="num">{{ formatMoney(item.price, detail.currency) }}</td>
              </tr>
            </tbody>
          </table>
        </div>
        <p v-else class="empty">This report did not include line items.</p>
      </section>

      <section class="card">
        <p class="eyebrow">Action ledger</p>
        <h2>Money written for this sale</h2>
        <p class="hint">
          The ledger is append-only. A reversal adds an opposite row instead of editing the
          original credit.
        </p>
        <div v-if="detail.ledger.length > 0" class="table-wrap">
          <table class="data-table">
            <thead>
              <tr>
                <th scope="col">Kind</th>
                <th scope="col" class="num">Amount</th>
                <th scope="col">Occurred</th>
                <th scope="col">Recorded</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="entry in detail.ledger" :key="entry.id">
                <td>
                  <span class="badge" :class="`ledger-${entry.kind.toLowerCase()}`">
                    {{ entry.kind }}
                  </span>
                </td>
                <td class="num">{{ formatMoney(entry.amount, entry.currency) }}</td>
                <td>{{ formatDateTime(entry.occurredAt) }}</td>
                <td>{{ formatDateTime(entry.createdAt) }}</td>
              </tr>
            </tbody>
          </table>
        </div>
        <p v-else class="empty">No money has been written for this sale.</p>
      </section>

      <section class="card">
        <p class="eyebrow">Outbox</p>
        <h2>Background note</h2>
        <div v-if="detail.outbox.length > 0" class="table-wrap">
          <table class="data-table">
            <thead>
              <tr>
                <th scope="col">Event</th>
                <th scope="col">Status</th>
                <th scope="col" class="num">Attempts</th>
                <th scope="col">Next attempt</th>
                <th scope="col">Processed</th>
                <th scope="col">Last error</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="note in detail.outbox" :key="note.id">
                <td><code>{{ note.eventType }}</code></td>
                <td>
                  <span class="badge" :class="`outbox-${note.status.toLowerCase()}`">
                    {{ note.status }}
                  </span>
                </td>
                <td class="num">{{ note.attempts }}</td>
                <td>{{ formatDateTime(note.nextAttemptAt) }}</td>
                <td>{{ formatDateTime(note.processedAt) }}</td>
                <td>{{ note.lastError || '—' }}</td>
              </tr>
            </tbody>
          </table>
        </div>
        <p v-else class="empty">No outbox note was recorded for this sale.</p>
      </section>
    </template>
  </div>
</template>
