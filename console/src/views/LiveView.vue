<script setup lang="ts">
import { computed, onBeforeUnmount, watch } from 'vue';
import { useLiveStream, type LiveFeedItem, type LiveStatus } from '../composables/useLiveStream';
import { useAuthStore } from '../stores/auth';
import { useProgramStore } from '../stores/program';
import { readableReason } from '../utils/attribution';
import { formatDateTime } from '../utils/format';

const auth = useAuthStore();
const program = useProgramStore();

const token = computed(() => auth.token);
const programSlug = computed(() => program.currentSlug);
const { items, status, error, connectedAt, connect, disconnect, clear } =
  useLiveStream(token, programSlug);

const statusLabels: Record<LiveStatus, string> = {
  offline: 'Offline',
  connecting: 'Connecting…',
  live: 'Live',
  reconnecting: 'Reconnecting…'
};

const typeLabels: Record<string, string> = {
  CLICK: 'Click',
  PAGELOAD: 'Page load',
  CONVERSION_RECEIVED: 'Sale received',
  CONVERSION_ATTRIBUTED: 'Sale attributed',
  CONVERSION_REJECTED: 'Sale rejected',
  CONVERSION_REVERSED: 'Sale reversed'
};

function describe(item: LiveFeedItem): string {
  const data = item.data;
  const text = (key: string) => (data[key] === null || data[key] === undefined ? '' : String(data[key]));
  switch (item.type) {
    case 'CLICK':
      return `Click from partner #${text('partnerId')} toward ${text('destinationUrl') || 'its destination'}`;
    case 'PAGELOAD':
      return `Page load on ${text('url')} ${data.matchedClick ? '(click matched)' : '(no click matched)'}`;
    case 'CONVERSION_RECEIVED':
      return `${text('orderRef')} received · ${text('eventType')} · ${text('amount')} ${text('currency')}`;
    case 'CONVERSION_ATTRIBUTED':
      return `${text('orderRef')} attributed to partner #${text('partnerId')} · commission ${text('commissionAmount')} ${text('currency')}`;
    case 'CONVERSION_REJECTED':
      return `${text('orderRef')} rejected · ${readableReason(text('rejectionReason') || 'NO_ELIGIBLE_CLICK')}`;
    case 'CONVERSION_REVERSED':
      return `${text('orderRef')} reversed (was ${text('previousStatus').toLowerCase()})`;
    default:
      return item.type;
  }
}

watch(
  () => [auth.token, program.currentSlug],
  () => {
    void connect();
  },
  { immediate: true }
);

onBeforeUnmount(disconnect);
</script>

<template>
  <div class="page">
    <header class="page-header">
      <div>
        <p class="eyebrow">Live inspector</p>
        <h1>As it happens</h1>
        <p class="hint">
          <template v-if="program.currentProgram">
            Watching {{ program.currentProgram.name }}. Open a tracking link or make a test
            purchase in the demo shop in another tab.
          </template>
          Events stream over server-sent events using a one-minute ticket, never the login
          token.
        </p>
      </div>
      <div class="live-controls">
        <span class="live-status" :class="`live-${status}`" role="status">
          <span class="live-dot" aria-hidden="true"></span>
          {{ statusLabels[status] }}
        </span>
        <button type="button" class="secondary" :disabled="items.length === 0" @click="clear">
          Clear feed
        </button>
      </div>
    </header>

    <p v-if="error" class="error" role="alert">{{ error }}</p>

    <p v-if="connectedAt" class="muted live-since">
      Connected {{ formatDateTime(connectedAt) }} · newest first · keeps the latest 100 events
    </p>

    <section class="card live-card" aria-label="Live events">
      <ol v-if="items.length > 0" class="live-feed">
        <li v-for="item in items" :key="item.id" class="live-item" :class="`event-${item.type.toLowerCase()}`">
          <div class="live-item-head">
            <span class="event-badge">{{ typeLabels[item.type] ?? item.type }}</span>
            <span class="muted">{{ formatDateTime(item.at) }}</span>
          </div>
          <p class="live-summary">{{ describe(item) }}</p>
          <details>
            <summary>Raw event</summary>
            <pre class="payload">{{ JSON.stringify(item, null, 2) }}</pre>
          </details>
        </li>
      </ol>
      <p v-else class="empty">
        {{
          status === 'live'
            ? 'Connected. Waiting for a click or a sale…'
            : 'Waiting for the live feed to connect…'
        }}
      </p>
    </section>
  </div>
</template>
