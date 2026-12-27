<script setup lang="ts">
import { reactive, ref, watch } from 'vue';
import { RouterLink, useRoute, useRouter, type LocationQueryValue } from 'vue-router';
import { catalogApi } from '../api/catalog';
import { errorMessage } from '../api/http';
import { reportingApi } from '../api/reporting';
import type { ConversionsPage, EventType, Partner } from '../api/types';
import { useAuthStore } from '../stores/auth';
import { useProgramStore } from '../stores/program';
import { statusLabels } from '../utils/attribution';
import { formatDateTime, formatMoney } from '../utils/format';

const PAGE_SIZE = 20;
const STATUSES = ['PENDING', 'ATTRIBUTED', 'REJECTED', 'REVERSED'] as const;

const auth = useAuthStore();
const program = useProgramStore();
const route = useRoute();
const router = useRouter();

const form = reactive({
  status: '',
  eventTypeId: '',
  partnerId: '',
  from: '',
  to: '',
  q: ''
});
const eventTypes = ref<EventType[]>([]);
const partners = ref<Partner[]>([]);
const result = ref<ConversionsPage | null>(null);
const loading = ref(false);
const error = ref('');

let requestId = 0;

function queryText(value: LocationQueryValue | LocationQueryValue[] | undefined): string {
  if (Array.isArray(value)) return queryText(value[0]);
  return typeof value === 'string' ? value : '';
}

function currentPage(): number {
  const parsed = Number(queryText(route.query.page));
  return Number.isInteger(parsed) && parsed > 0 ? parsed : 1;
}

function syncFormFromRoute() {
  form.status = queryText(route.query.status);
  form.eventTypeId = queryText(route.query.eventTypeId);
  form.partnerId = queryText(route.query.partnerId);
  form.from = queryText(route.query.from);
  form.to = queryText(route.query.to);
  form.q = queryText(route.query.q);
}

async function loadFilters() {
  const token = auth.token;
  const slug = program.currentSlug;
  if (!token || !slug) return;
  try {
    const [types, people] = await Promise.all([
      catalogApi.eventTypes(token, slug),
      catalogApi.partners(token, slug)
    ]);
    eventTypes.value = types;
    partners.value = people;
  } catch {
    // The table below still works; the dropdowns just stay empty.
    eventTypes.value = [];
    partners.value = [];
  }
}

async function loadConversions() {
  const token = auth.token;
  const slug = program.currentSlug;
  if (!token || !slug) return;
  const current = ++requestId;
  loading.value = true;
  error.value = '';
  try {
    const page = await reportingApi.conversions(token, {
      program: slug,
      status: form.status,
      eventTypeId: form.eventTypeId,
      partnerId: form.partnerId,
      from: form.from,
      to: form.to,
      q: form.q,
      page: currentPage(),
      pageSize: PAGE_SIZE
    });
    if (current !== requestId) return;
    result.value = page;
  } catch (failure) {
    if (current !== requestId) return;
    error.value = errorMessage(failure, 'Could not load conversions.');
    result.value = null;
  } finally {
    if (current === requestId) loading.value = false;
  }
}

function applyFilters() {
  const query: Record<string, string> = {};
  if (form.status) query.status = form.status;
  if (form.eventTypeId) query.eventTypeId = form.eventTypeId;
  if (form.partnerId) query.partnerId = form.partnerId;
  if (form.from) query.from = form.from;
  if (form.to) query.to = form.to;
  if (form.q.trim()) query.q = form.q.trim();
  void router.push({ name: 'conversions', query });
}

function clearFilters() {
  void router.push({ name: 'conversions', query: {} });
}

function goToPage(page: number) {
  const query: Record<string, string> = {};
  for (const key of ['status', 'eventTypeId', 'partnerId', 'from', 'to', 'q'] as const) {
    const value = queryText(route.query[key]);
    if (value) query[key] = value;
  }
  if (page > 1) query.page = String(page);
  void router.push({ name: 'conversions', query });
}

watch(
  () => program.currentSlug,
  () => {
    void loadFilters();
  },
  { immediate: true }
);

watch(
  () => [program.currentSlug, route.query] as const,
  () => {
    syncFormFromRoute();
    void loadConversions();
  },
  { immediate: true }
);
</script>

<template>
  <div class="page">
    <header class="page-header">
      <div>
        <p class="eyebrow">Conversions</p>
        <h1>Sales and signups</h1>
        <p class="hint">
          Filters live in the address bar, so a filtered view can be reloaded, bookmarked
          or shared.
        </p>
      </div>
      <span v-if="loading" class="muted" role="status">Loading…</span>
    </header>

    <form class="card filter-bar" aria-label="Filter conversions" @submit.prevent="applyFilters">
      <div class="field">
        <label for="filter-status">Status</label>
        <select id="filter-status" v-model="form.status">
          <option value="">Any status</option>
          <option v-for="status in STATUSES" :key="status" :value="status">
            {{ statusLabels[status] }}
          </option>
        </select>
      </div>
      <div class="field">
        <label for="filter-event-type">Event type</label>
        <select id="filter-event-type" v-model="form.eventTypeId">
          <option value="">Any type</option>
          <option v-for="type in eventTypes" :key="type.id" :value="String(type.id)">
            {{ type.name }}
          </option>
        </select>
      </div>
      <div class="field">
        <label for="filter-partner">Partner</label>
        <select id="filter-partner" v-model="form.partnerId">
          <option value="">Any partner</option>
          <option v-for="partner in partners" :key="partner.id" :value="String(partner.id)">
            {{ partner.name }}
          </option>
        </select>
      </div>
      <div class="field">
        <label for="filter-from">From</label>
        <input id="filter-from" v-model="form.from" type="date" />
      </div>
      <div class="field">
        <label for="filter-to">To</label>
        <input id="filter-to" v-model="form.to" type="date" />
      </div>
      <div class="field field-grow">
        <label for="filter-q">Order reference</label>
        <input id="filter-q" v-model="form.q" type="search" placeholder="e.g. ORD-1042" />
      </div>
      <div class="filter-actions">
        <button class="primary" type="submit">Apply filters</button>
        <button class="secondary" type="button" @click="clearFilters">Clear</button>
      </div>
    </form>

    <p v-if="error" class="error" role="alert">{{ error }}</p>

    <section v-if="result" class="card">
      <div class="table-wrap">
        <table class="data-table">
          <thead>
            <tr>
              <th scope="col">Occurred</th>
              <th scope="col">Order</th>
              <th scope="col">Event</th>
              <th scope="col">Partner</th>
              <th scope="col" class="num">Amount</th>
              <th scope="col">Status</th>
              <th scope="col" class="num">Commission</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="conversion in result.items" :key="conversion.id">
              <td>{{ formatDateTime(conversion.occurredAt) }}</td>
              <td>
                <RouterLink
                  :to="{ name: 'conversion-detail', params: { id: conversion.id } }"
                  class="row-link"
                >
                  {{ conversion.orderRef }}
                </RouterLink>
              </td>
              <td>{{ conversion.eventTypeName }}</td>
              <td>{{ conversion.partnerName ?? '—' }}</td>
              <td class="num">{{ formatMoney(conversion.amount, conversion.currency) }}</td>
              <td>
                <span class="badge" :class="`status-${conversion.status.toLowerCase()}`">
                  {{ statusLabels[conversion.status] }}
                </span>
                <span v-if="conversion.rejectionReason" class="muted reason-code">
                  {{ conversion.rejectionReason }}
                </span>
              </td>
              <td class="num">
                {{
                  conversion.commissionAmount === null
                    ? '—'
                    : formatMoney(conversion.commissionAmount, conversion.commissionCurrency ?? conversion.currency)
                }}
              </td>
            </tr>
            <tr v-if="result.items.length === 0">
              <td colspan="7" class="empty">
                No conversions match these filters. Try clearing the dates or status.
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <footer class="pager">
        <span class="muted">
          Page {{ result.page }} of {{ Math.max(result.totalPages, 1) }} · {{ result.total }}
          conversion{{ result.total === 1 ? '' : 's' }}
        </span>
        <div class="pager-buttons">
          <button
            class="secondary"
            type="button"
            :disabled="result.page <= 1"
            @click="goToPage(result.page - 1)"
          >
            Previous
          </button>
          <button
            class="secondary"
            type="button"
            :disabled="result.page >= result.totalPages"
            @click="goToPage(result.page + 1)"
          >
            Next
          </button>
        </div>
      </footer>
    </section>
  </div>
</template>
