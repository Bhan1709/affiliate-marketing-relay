<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { RouterLink } from 'vue-router';
import { errorMessage } from '../api/http';
import { reportingApi } from '../api/reporting';
import type { EfficacyReport, FailedOutboxNote, PartnerLeaderboard } from '../api/types';
import { useAuthStore } from '../stores/auth';
import { useProgramStore } from '../stores/program';
import { formatDate, formatDateTime, formatEfficacy, formatMoney, formatNumber, percentWidth } from '../utils/format';

const auth = useAuthStore();
const program = useProgramStore();

const dayOptions = [7, 14, 30];
const days = ref(14);
const efficacy = ref<EfficacyReport | null>(null);
const leaderboard = ref<PartnerLeaderboard | null>(null);
const failedNotes = ref<FailedOutboxNote[]>([]);
const loading = ref(false);
const error = ref('');

let requestId = 0;

const currency = computed(
  () => efficacy.value?.currency ?? program.currentProgram?.currencyCode ?? 'USD'
);

async function load() {
  const token = auth.token;
  const slug = program.currentSlug;
  if (!token || !slug) return;
  const current = ++requestId;
  loading.value = true;
  error.value = '';
  try {
    const [report, partners, notes] = await Promise.all([
      reportingApi.efficacy(token, slug, days.value),
      reportingApi.partners(token, slug),
      reportingApi.failedOutbox(token, slug)
    ]);
    if (current !== requestId) return;
    efficacy.value = report;
    leaderboard.value = partners;
    failedNotes.value = notes;
  } catch (failure) {
    if (current !== requestId) return;
    error.value = errorMessage(failure, 'Could not load the dashboard.');
  } finally {
    if (current === requestId) loading.value = false;
  }
}

watch(() => [auth.token, program.currentSlug, days.value], load, { immediate: true });
</script>

<template>
  <div class="page">
    <header class="page-header">
      <div>
        <p class="eyebrow">Dashboard</p>
        <h1>Tracking health</h1>
        <p class="hint">
          <template v-if="program.currentProgram">
            {{ program.currentProgram.name }} · {{ program.currentProgram.referralWindowDays }}-day
            {{ program.currentProgram.defaultCreditPolicy.replace('_', ' ').toLowerCase() }} window
          </template>
          <template v-else>Choose a program to see its numbers.</template>
        </p>
      </div>
      <div class="toolbar" role="group" aria-label="Report length">
        <button
          v-for="option in dayOptions"
          :key="option"
          type="button"
          class="chip"
          :class="{ active: days === option }"
          :aria-pressed="days === option"
          @click="days = option"
        >
          {{ option }} days
        </button>
      </div>
    </header>

    <p v-if="error" class="error" role="alert">{{ error }}</p>

    <template v-if="efficacy && efficacy.totals">
      <section class="stat-grid" aria-label="Totals for the selected period">
        <article class="stat">
          <p class="eyebrow">Tracking efficacy</p>
          <p class="stat-value">{{ formatEfficacy(efficacy.totals.efficacy) }}</p>
          <p class="hint">
            {{ formatNumber(efficacy.totals.attributable) }} of
            {{ formatNumber(efficacy.totals.initiated) }} clicks reached the tag
          </p>
        </article>
        <article class="stat">
          <p class="eyebrow">Initiated clicks</p>
          <p class="stat-value">{{ formatNumber(efficacy.totals.initiated) }}</p>
          <p class="hint">Redirects recorded, bots excluded</p>
        </article>
        <article class="stat">
          <p class="eyebrow">Attributed sales</p>
          <p class="stat-value">{{ formatMoney(efficacy.totals.attributedSalesAmount, currency) }}</p>
          <p class="hint">
            {{ formatNumber(efficacy.totals.attributedConversions) }} of
            {{ formatNumber(efficacy.totals.conversions) }} conversions credited
          </p>
        </article>
      </section>

      <section class="card">
        <div class="section-head">
          <div>
            <p class="eyebrow">Efficacy over time</p>
            <h2>Clicks vs sales, day by day</h2>
          </div>
          <span v-if="loading" class="muted" role="status">Refreshing…</span>
        </div>
        <p class="hint">
          The gap between initiated and attributable clicks is tracking loss. If that gap
          grows, the tag is not loading on the shop's landing pages.
        </p>
        <div class="table-wrap">
          <table class="data-table">
            <thead>
              <tr>
                <th scope="col">Day</th>
                <th scope="col" class="num">Initiated</th>
                <th scope="col" class="num">Attributable</th>
                <th scope="col">Efficacy</th>
                <th scope="col" class="num">Conversions</th>
                <th scope="col" class="num">Attributed sales</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="day in efficacy.days" :key="day.date">
                <th scope="row">{{ formatDate(day.date) }}</th>
                <td class="num">{{ formatNumber(day.initiated) }}</td>
                <td class="num">{{ formatNumber(day.attributable) }}</td>
                <td>
                  <div class="efficacy-cell">
                    <div
                      class="bar-track"
                      role="img"
                      :aria-label="`Efficacy ${formatEfficacy(day.efficacy)}`"
                    >
                      <div class="bar-fill" :style="{ width: `${percentWidth(day.efficacy)}%` }"></div>
                    </div>
                    <span>{{ formatEfficacy(day.efficacy) }}</span>
                  </div>
                </td>
                <td class="num">{{ formatNumber(day.conversions) }}</td>
                <td class="num">{{ formatMoney(day.attributedSalesAmount, currency) }}</td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>
    </template>

    <section v-if="leaderboard" class="card">
      <div class="section-head">
        <div>
          <p class="eyebrow">Partners</p>
          <h2>Leaderboard and what each partner is owed</h2>
        </div>
        <p class="total-pill">
          Total owed <strong>{{ formatMoney(leaderboard.totalNetOwed, leaderboard.currency) }}</strong>
        </p>
      </div>
      <p class="hint">
        Net owed is the ledger's credits plus reversals. A refunded sale leaves both rows
        in the ledger so the history stays auditable.
      </p>
      <div class="table-wrap">
        <table class="data-table">
          <thead>
            <tr>
              <th scope="col">Partner</th>
              <th scope="col">Status</th>
              <th scope="col" class="num">Clicks</th>
              <th scope="col" class="num">Attributed sales</th>
              <th scope="col" class="num">Credited</th>
              <th scope="col" class="num">Reversed</th>
              <th scope="col" class="num">Net owed</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="partner in leaderboard.partners" :key="partner.id">
              <th scope="row">{{ partner.name }}</th>
              <td>
                <span class="badge" :class="`partner-${partner.status.toLowerCase()}`">
                  {{ partner.status.toLowerCase() }}
                </span>
              </td>
              <td class="num">{{ formatNumber(partner.clicks) }}</td>
              <td class="num">
                {{ formatNumber(partner.attributedConversions) }}
                <span class="muted">
                  ({{ formatMoney(partner.attributedSalesAmount, leaderboard.currency) }})
                </span>
              </td>
              <td class="num">{{ formatMoney(partner.credited, leaderboard.currency) }}</td>
              <td class="num">{{ formatMoney(partner.reversed, leaderboard.currency) }}</td>
              <td class="num"><strong>{{ formatMoney(partner.netOwed, leaderboard.currency) }}</strong></td>
            </tr>
            <tr v-if="leaderboard.partners.length === 0">
              <td colspan="7" class="empty">No partners have been added to this program yet.</td>
            </tr>
          </tbody>
        </table>
      </div>
    </section>

    <section class="card">
      <div class="section-head">
        <div>
          <p class="eyebrow">Background work</p>
          <h2>Failed outbox notes</h2>
        </div>
        <RouterLink :to="{ name: 'conversions', query: { status: 'PENDING' } }" class="link-button">
          Waiting conversions
        </RouterLink>
      </div>
      <p class="hint">
        Each sale writes an outbox note in the same transaction. If the worker fails five
        times the note stops here so a person can look at it.
      </p>
      <ul v-if="failedNotes.length > 0" class="note-list">
        <li v-for="note in failedNotes" :key="note.id" class="note-card">
          <div>
            <RouterLink
              v-if="note.orderRef"
              :to="{ name: 'conversion-detail', params: { id: note.aggregateId } }"
              class="note-title"
            >
              {{ note.orderRef }}
            </RouterLink>
            <span v-else class="note-title">Conversion #{{ note.aggregateId }}</span>
            <p class="muted">
              {{ note.eventType }} · {{ note.attempts }} attempts · created
              {{ formatDateTime(note.createdAt) }}
            </p>
          </div>
          <p class="note-error">{{ note.lastError || 'No error message was recorded.' }}</p>
        </li>
      </ul>
      <p v-else class="empty">No failed notes — the worker is keeping up.</p>
    </section>
  </div>
</template>
