<script setup lang="ts">
import { reactive, ref, watch } from 'vue';
import WhyPanel from '../components/WhyPanel.vue';
import { catalogApi } from '../api/catalog';
import { errorMessage } from '../api/http';
import { simulateAttribution } from '../api/simulation';
import type {
  EventType,
  Partner,
  PayoutType,
  SimulationRequest,
  SimulationResponse
} from '../api/types';
import { useAuthStore } from '../stores/auth';
import { useProgramStore } from '../stores/program';
import { policyLabels, readableReason } from '../utils/attribution';
import { formatMoney, formatPayout, fromDateTimeLocal, toDateTimeLocal } from '../utils/format';
import type { CreditPolicy } from '../types/attribution';

interface ClickRow {
  key: number;
  clickId: string;
  partnerId: string;
  clickedAt: string;
  cartAt: string;
  bot: boolean;
  partnerActive: boolean;
}

const auth = useAuthStore();
const program = useProgramStore();

const eventTypes = ref<EventType[]>([]);
const partners = ref<Partner[]>([]);
const clicks = ref<ClickRow[]>([]);
const result = ref<SimulationResponse | null>(null);
const error = ref('');
const formError = ref('');
const simulating = ref(false);
let nextRowKey = 1;
let requestId = 0;

type NumericField = string | number;

const form = reactive({
  eventType: '',
  amount: '200' as NumericField,
  occurredAt: toDateTimeLocal(new Date()),
  visitorId: 'shopper-1',
  policy: '',
  windowDays: '' as NumericField,
  payoutType: '' as '' | PayoutType,
  payoutValue: '' as NumericField
});

/** Number inputs hand back a number once touched, or '' when cleared. */
function text(value: NumericField): string {
  return value === '' || value === null || value === undefined ? '' : String(value).trim();
}

const tzNote = Intl.DateTimeFormat().resolvedOptions().timeZone || 'local time';

function clickIdFor(index: number): string {
  return `click-${String.fromCharCode(97 + (index % 26))}`;
}

function seedClicks() {
  const saleTime = new Date();
  const rows: ClickRow[] = [];
  const count = Math.min(2, partners.value.length);
  for (let index = 0; index < count; index++) {
    const clickedAt = new Date(saleTime.getTime() - (count - index) * 60 * 60 * 1000);
    rows.push({
      key: nextRowKey++,
      clickId: clickIdFor(index),
      partnerId: String(partners.value[index].id),
      clickedAt: toDateTimeLocal(clickedAt),
      cartAt: '',
      bot: false,
      partnerActive: true
    });
  }
  clicks.value = rows;
}

function addClick() {
  const index = clicks.value.length;
  const partner = partners.value.length > 0 ? partners.value[index % partners.value.length] : null;
  const base = fromDateTimeLocal(form.occurredAt);
  const when = base ? new Date(new Date(base).getTime() - 30 * 60 * 1000) : new Date();
  clicks.value.push({
    key: nextRowKey++,
    clickId: clickIdFor(index),
    partnerId: partner ? String(partner.id) : '',
    clickedAt: toDateTimeLocal(when),
    cartAt: '',
    bot: false,
    partnerActive: true
  });
}

function removeClick(index: number) {
  clicks.value.splice(index, 1);
}

async function loadCatalogAndReset() {
  const token = auth.token;
  const slug = program.currentSlug;
  result.value = null;
  error.value = '';
  formError.value = '';
  if (!token || !slug) return;
  const current = ++requestId;
  try {
    const [types, people] = await Promise.all([
      catalogApi.eventTypes(token, slug),
      catalogApi.partners(token, slug)
    ]);
    if (current !== requestId) return;
    eventTypes.value = types;
    partners.value = people;
    const preferred = types.find((type) => type.kind === 'SALE') ?? types[0];
    form.eventType = preferred ? preferred.name : '';
    form.amount = '200';
    form.occurredAt = toDateTimeLocal(new Date());
    form.visitorId = 'shopper-1';
    form.policy = '';
    form.windowDays = '';
    form.payoutType = '';
    form.payoutValue = '';
    seedClicks();
  } catch (failure) {
    if (current !== requestId) return;
    error.value = errorMessage(failure, 'Could not load the program setup.');
  }
}

function buildRequest(): SimulationRequest | string {
  const saleAt = fromDateTimeLocal(form.occurredAt);
  if (!saleAt) return 'Pick when the sale happened.';
  if (text(form.amount) === '' || Number.isNaN(Number(form.amount)) || Number(form.amount) < 0) {
    return 'Enter a sale amount of zero or more.';
  }
  if (!form.eventType) return 'Pick an event type.';

  const request: SimulationRequest = {
    program: program.currentSlug ?? '',
    eventType: form.eventType,
    amount: Number(form.amount),
    occurredAt: saleAt,
    visitorId: form.visitorId.trim() || undefined,
    clicks: [],
    cartTouches: []
  };
  if (form.policy) request.policy = form.policy as CreditPolicy;
  if (text(form.windowDays) !== '') {
    if (!Number.isInteger(Number(form.windowDays)) || Number(form.windowDays) < 1) {
      return 'Referral window must be a whole number of days, 1 or more.';
    }
    request.windowDays = Number(form.windowDays);
  }
  if (form.payoutType) request.payoutType = form.payoutType;
  if (text(form.payoutValue) !== '') {
    if (Number.isNaN(Number(form.payoutValue)) || Number(form.payoutValue) < 0) {
      return 'Payout value must be zero or more.';
    }
    request.payoutValue = Number(form.payoutValue);
  }

  for (const [index, row] of clicks.value.entries()) {
    const clickedAt = fromDateTimeLocal(row.clickedAt);
    if (!clickedAt) return `Click ${index + 1}: pick when it happened.`;
    if (!row.partnerId) return `Click ${index + 1}: pick a partner.`;
    request.clicks!.push({
      clickId: row.clickId.trim() || clickIdFor(index),
      partnerId: Number(row.partnerId),
      clickedAt,
      bot: row.bot,
      partnerActive: row.partnerActive
    });
    if (row.cartAt) {
      const cartAt = fromDateTimeLocal(row.cartAt);
      if (!cartAt) return `Click ${index + 1}: the add-to-cart time is not valid.`;
      request.cartTouches!.push({ clickId: row.clickId.trim() || clickIdFor(index), occurredAt: cartAt });
    }
  }
  return request;
}

async function run() {
  const token = auth.token;
  if (!token) return;
  formError.value = '';
  error.value = '';
  const request = buildRequest();
  if (typeof request === 'string') {
    formError.value = request;
    return;
  }
  simulating.value = true;
  try {
    result.value = await simulateAttribution(token, request);
  } catch (failure) {
    result.value = null;
    error.value = errorMessage(failure, 'The simulation could not run.');
  } finally {
    simulating.value = false;
  }
}

function partnerName(partnerId: number): string {
  if (result.value?.partnerNames) {
    const name = result.value.partnerNames[String(partnerId)];
    if (name) return name;
  }
  return partners.value.find((partner) => partner.id === partnerId)?.name ?? `Partner #${partnerId}`;
}

watch(() => [auth.token, program.currentSlug], () => {
  void loadCatalogAndReset();
}, { immediate: true });
</script>

<template>
  <div class="page">
    <header class="page-header">
      <div>
        <p class="eyebrow">Attribution simulator</p>
        <h1>Try the rules on a made-up journey</h1>
        <p class="hint">
          This runs the same attribution engine the worker uses, on clicks and a sale that
          are never saved. Change the policy or the click times and run it again.
        </p>
      </div>
    </header>

    <p v-if="error" class="error" role="alert">{{ error }}</p>

    <section class="card">
      <p class="eyebrow">The sale</p>
      <h2>What happened on the shop</h2>
      <form class="form-grid" @submit.prevent="run">
        <div class="field">
          <label for="sim-event-type">Event type</label>
          <select id="sim-event-type" v-model="form.eventType">
            <option v-for="type in eventTypes" :key="type.id" :value="type.name">
              {{ type.name }} · {{ formatPayout(type.payoutType, type.defaultPayout, type.payoutCurrency) }}
            </option>
          </select>
        </div>
        <div class="field">
          <label for="sim-amount">Sale amount ({{ program.currentProgram?.currencyCode ?? 'USD' }})</label>
          <input id="sim-amount" v-model="form.amount" type="number" min="0" step="0.01" />
        </div>
        <div class="field">
          <label for="sim-occurred">Sale occurred ({{ tzNote }})</label>
          <input id="sim-occurred" v-model="form.occurredAt" type="datetime-local" />
        </div>
        <div class="field">
          <label for="sim-visitor">Visitor ID (optional)</label>
          <input id="sim-visitor" v-model="form.visitorId" type="text" maxlength="128" />
        </div>
        <div class="field">
          <label for="sim-policy">Credit policy</label>
          <select id="sim-policy" v-model="form.policy">
            <option value="">Program default</option>
            <option value="LAST_CLICK">Last click</option>
            <option value="FIRST_CLICK">First click</option>
            <option value="LAST_TO_CART">Last to cart</option>
          </select>
        </div>
        <div class="field">
          <label for="sim-window">Referral window days</label>
          <input
            id="sim-window"
            v-model="form.windowDays"
            type="number"
            min="1"
            max="365"
            :placeholder="`Default (${program.currentProgram?.referralWindowDays ?? 30})`"
          />
        </div>
        <div class="field">
          <label for="sim-payout-type">Payout rule override</label>
          <select id="sim-payout-type" v-model="form.payoutType">
            <option value="">Event type default</option>
            <option value="PERCENT">Percent of sale</option>
            <option value="FLAT">Flat amount</option>
          </select>
        </div>
        <div class="field">
          <label for="sim-payout-value">Payout value override</label>
          <input
            id="sim-payout-value"
            v-model="form.payoutValue"
            type="number"
            min="0"
            step="0.01"
            placeholder="Event type default"
          />
        </div>
      </form>
    </section>

    <section class="card">
      <div class="section-head">
        <div>
          <p class="eyebrow">The journey</p>
          <h2>Clicks before the sale</h2>
        </div>
        <button type="button" class="secondary" @click="addClick">Add click</button>
      </div>
      <p class="hint">
        Each click belongs to the visitor above by default. Untick “Same visitor” to make a
        click come from someone else, or tick “Bot” to see it ignored. Fill in “Cart at” to
        give a click an add-to-cart event for the Last to cart policy. Times are
        {{ tzNote }}.
      </p>

      <p v-if="clicks.length === 0" class="empty">
        No clicks yet. With no eligible click the sale will be rejected.
      </p>

      <div v-for="(row, index) in clicks" :key="row.key" class="click-row">
        <div class="click-row-head">
          <strong>Click {{ index + 1 }}</strong>
          <button type="button" class="link-button" @click="removeClick(index)">Remove</button>
        </div>
        <div class="form-grid">
          <div class="field">
            <label :for="`click-${row.key}-id`">Label</label>
            <input :id="`click-${row.key}-id`" v-model="row.clickId" type="text" maxlength="40" />
          </div>
          <div class="field">
            <label :for="`click-${row.key}-partner`">Partner</label>
            <select :id="`click-${row.key}-partner`" v-model="row.partnerId">
              <option value="">Choose a partner…</option>
              <option v-for="partner in partners" :key="partner.id" :value="String(partner.id)">
                {{ partner.name }}
              </option>
            </select>
          </div>
          <div class="field">
            <label :for="`click-${row.key}-at`">Clicked at</label>
            <input :id="`click-${row.key}-at`" v-model="row.clickedAt" type="datetime-local" />
          </div>
          <div class="field">
            <label :for="`click-${row.key}-cart`">Cart at (optional)</label>
            <input :id="`click-${row.key}-cart`" v-model="row.cartAt" type="datetime-local" />
          </div>
          <div class="check-row">
            <label class="check">
              <input v-model="row.bot" type="checkbox" />
              Bot click
            </label>
            <label class="check">
              <input v-model="row.partnerActive" type="checkbox" />
              Partner active
            </label>
          </div>
        </div>
      </div>

      <p v-if="formError" class="error" role="alert">{{ formError }}</p>
      <div class="form-actions">
        <button type="button" class="primary" :disabled="simulating" @click="run">
          {{ simulating ? 'Running…' : 'Run simulation' }}
        </button>
        <span class="muted">Nothing is saved; this is a dry run.</span>
      </div>
    </section>

    <section v-if="result" class="card result-card" aria-label="Simulation result">
      <p class="eyebrow">Result</p>
      <h2 v-if="result.attributed && result.winner">
        {{ partnerName(result.winner.partnerId) }} wins the sale
      </h2>
      <h2 v-else>No partner is credited</h2>
      <p v-if="!result.attributed" class="rejection-lead">
        {{ readableReason(result.rejectionReason || 'NO_ELIGIBLE_CLICK') }}
      </p>

      <dl class="fact-grid">
        <div>
          <dt>Commission</dt>
          <dd>
            {{ formatMoney(result.commissionAmount, program.currentProgram?.currencyCode ?? 'USD') }}
          </dd>
        </div>
        <div>
          <dt>Policy used</dt>
          <dd>{{ policyLabels[result.policy] ?? result.policy }}</dd>
        </div>
        <div>
          <dt>Referral window</dt>
          <dd>{{ result.windowDays }} days</dd>
        </div>
        <div>
          <dt>Payout rule</dt>
          <dd>
            {{ formatPayout(result.payoutType, result.payoutValue, program.currentProgram?.currencyCode ?? 'USD') }}
            <span class="muted">({{ result.payoutType.toLowerCase() }})</span>
          </dd>
        </div>
      </dl>

      <WhyPanel :reason="result.reason" />
    </section>
  </div>
</template>
