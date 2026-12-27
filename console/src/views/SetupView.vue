<script setup lang="ts">
import { reactive, ref, watch } from 'vue';
import { catalogApi } from '../api/catalog';
import { errorMessage } from '../api/http';
import type { Partner } from '../api/types';
import { useAuthStore } from '../stores/auth';
import { useProgramStore } from '../stores/program';
import type { CreditPolicy } from '../types/attribution';
import { policyLabels } from '../utils/attribution';

const auth = useAuthStore();
const program = useProgramStore();

const partners = ref<Partner[]>([]);
const loadingPartners = ref(false);
const error = ref('');
const actionError = ref('');
const actionMessage = ref('');
const savingProgram = ref(false);
const savingPartner = ref(false);
const savingNewProgram = ref(false);
const newPartnerName = ref('');

const programForm = reactive({
  name: '',
  trackingDomain: '',
  siteDomain: '',
  referralWindowDays: '30',
  defaultCreditPolicy: 'LAST_CLICK' as CreditPolicy
});

const newProgram = reactive({
  name: '',
  slug: '',
  trackingDomain: '',
  siteDomain: '',
  referralWindowDays: '30',
  defaultCreditPolicy: 'LAST_CLICK' as CreditPolicy,
  currencyCode: 'USD'
});

let partnersRequest = 0;

function fillProgramForm() {
  const current = program.currentProgram;
  if (!current) return;
  programForm.name = current.name;
  programForm.trackingDomain = current.trackingDomain;
  programForm.siteDomain = current.siteDomain;
  programForm.referralWindowDays = String(current.referralWindowDays);
  programForm.defaultCreditPolicy = current.defaultCreditPolicy;
}

async function loadPartners() {
  const token = auth.token;
  const slug = program.currentSlug;
  if (!token || !slug) {
    partners.value = [];
    return;
  }
  const current = ++partnersRequest;
  loadingPartners.value = true;
  error.value = '';
  try {
    const rows = await catalogApi.partners(token, slug);
    if (current !== partnersRequest) return;
    partners.value = rows;
  } catch (failure) {
    if (current !== partnersRequest) return;
    error.value = errorMessage(failure, 'Could not load partners.');
  } finally {
    if (current === partnersRequest) loadingPartners.value = false;
  }
}

async function saveProgram() {
  const token = auth.token;
  const current = program.currentProgram;
  if (!token || !current) return;
  actionError.value = '';
  actionMessage.value = '';
  const windowDays = Number(programForm.referralWindowDays);
  if (!Number.isInteger(windowDays) || windowDays < 1 || windowDays > 365) {
    actionError.value = 'Referral window must be a whole number of days between 1 and 365.';
    return;
  }
  savingProgram.value = true;
  try {
    const updated = await catalogApi.updateProgram(token, current.id, {
      name: programForm.name.trim(),
      trackingDomain: programForm.trackingDomain.trim(),
      siteDomain: programForm.siteDomain.trim(),
      referralWindowDays: windowDays,
      defaultCreditPolicy: programForm.defaultCreditPolicy as typeof current.defaultCreditPolicy
    });
    program.replace(updated);
    fillProgramForm();
    actionMessage.value = `Saved ${updated.name}. New sales use the updated settings.`;
  } catch (failure) {
    actionError.value = errorMessage(failure, 'Could not save the program.');
  } finally {
    savingProgram.value = false;
  }
}

async function addPartner() {
  const token = auth.token;
  const current = program.currentProgram;
  if (!token || !current) return;
  actionError.value = '';
  actionMessage.value = '';
  if (!newPartnerName.value.trim()) {
    actionError.value = 'Enter a partner name.';
    return;
  }
  savingPartner.value = true;
  try {
    const created = await catalogApi.createPartner(token, {
      programId: current.id,
      name: newPartnerName.value.trim()
    });
    partners.value = [...partners.value, created];
    newPartnerName.value = '';
    actionMessage.value = `Added partner ${created.name} (${created.slug}).`;
  } catch (failure) {
    actionError.value = errorMessage(failure, 'Could not add the partner.');
  } finally {
    savingPartner.value = false;
  }
}

async function togglePartner(partner: Partner) {
  const token = auth.token;
  if (!token) return;
  actionError.value = '';
  actionMessage.value = '';
  const nextStatus = partner.status === 'ACTIVE' ? 'PAUSED' : 'ACTIVE';
  try {
    const updated = await catalogApi.updatePartner(token, partner.id, {
      name: partner.name,
      status: nextStatus
    });
    const index = partners.value.findIndex((entry) => entry.id === updated.id);
    if (index >= 0) partners.value.splice(index, 1, updated);
    actionMessage.value = `${updated.name} is now ${updated.status.toLowerCase()}.`;
  } catch (failure) {
    actionError.value = errorMessage(failure, 'Could not update the partner.');
  }
}

async function createProgram() {
  const token = auth.token;
  if (!token) return;
  actionError.value = '';
  actionMessage.value = '';
  const windowDays = Number(newProgram.referralWindowDays);
  if (!Number.isInteger(windowDays) || windowDays < 1 || windowDays > 365) {
    actionError.value = 'Referral window must be a whole number of days between 1 and 365.';
    return;
  }
  savingNewProgram.value = true;
  try {
    const created = await catalogApi.createProgram(token, {
      name: newProgram.name.trim(),
      slug: newProgram.slug.trim().toLowerCase(),
      trackingDomain: newProgram.trackingDomain.trim(),
      siteDomain: newProgram.siteDomain.trim(),
      referralWindowDays: windowDays,
      defaultCreditPolicy: newProgram.defaultCreditPolicy as typeof newProgram.defaultCreditPolicy,
      currencyCode: newProgram.currencyCode.trim().toUpperCase()
    });
    program.replace(created);
    program.select(created.slug);
    newProgram.name = '';
    newProgram.slug = '';
    newProgram.trackingDomain = '';
    newProgram.siteDomain = '';
    newProgram.referralWindowDays = '30';
    newProgram.defaultCreditPolicy = 'LAST_CLICK';
    newProgram.currencyCode = 'USD';
    actionMessage.value = `Created ${created.name} and switched to it. Add an event type and partner to get started.`;
  } catch (failure) {
    actionError.value = errorMessage(failure, 'Could not create the program.');
  } finally {
    savingNewProgram.value = false;
  }
}

watch(
  () => program.currentProgram,
  () => {
    fillProgramForm();
  },
  { immediate: true }
);

watch(
  () => program.currentSlug,
  () => {
    actionError.value = '';
    actionMessage.value = '';
    void loadPartners();
  },
  { immediate: true }
);
</script>

<template>
  <div class="page">
    <header class="page-header">
      <div>
        <p class="eyebrow">Setup</p>
        <h1>Program and partners</h1>
        <p class="hint">
          A program is one brand's setup: its domains, its referral window and the policy
          used when several clicks could claim a sale.
        </p>
      </div>
      <span v-if="loadingPartners" class="muted" role="status">Loading…</span>
    </header>

    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <p v-if="actionError" class="error" role="alert">{{ actionError }}</p>
    <p v-if="actionMessage" class="notice" role="status">{{ actionMessage }}</p>
    <p v-if="!auth.isAdmin" class="notice" role="note">
      You are signed in as a viewer. Settings are read-only; only an admin can change them.
    </p>

    <section v-if="program.currentProgram" class="card">
      <p class="eyebrow">Current program</p>
      <h2>{{ program.currentProgram.name }} <span class="muted">({{ program.currentProgram.slug }})</span></h2>
      <form class="form-grid" @submit.prevent="saveProgram">
        <div class="field field-wide">
          <label for="program-name">Name</label>
          <input id="program-name" v-model="programForm.name" type="text" maxlength="120" :disabled="!auth.isAdmin" required />
        </div>
        <div class="field">
          <label for="program-tracking">Tracking domain</label>
          <input id="program-tracking" v-model="programForm.trackingDomain" type="text" maxlength="190" :disabled="!auth.isAdmin" required />
        </div>
        <div class="field">
          <label for="program-site">Shop site domain (CORS allowlist)</label>
          <input id="program-site" v-model="programForm.siteDomain" type="text" maxlength="190" :disabled="!auth.isAdmin" required />
        </div>
        <div class="field">
          <label for="program-window">Referral window days</label>
          <input id="program-window" v-model="programForm.referralWindowDays" type="number" min="1" max="365" :disabled="!auth.isAdmin" required />
        </div>
        <div class="field">
          <label for="program-policy">Default credit policy</label>
          <select id="program-policy" v-model="programForm.defaultCreditPolicy" :disabled="!auth.isAdmin">
            <option v-for="(label, value) in policyLabels" :key="value" :value="value">{{ label }}</option>
          </select>
        </div>
        <div class="field">
          <label for="program-currency">Currency</label>
          <input id="program-currency" :value="program.currentProgram.currencyCode" type="text" disabled />
        </div>
        <div v-if="auth.isAdmin" class="form-actions">
          <button class="primary" type="submit" :disabled="savingProgram">
            {{ savingProgram ? 'Saving…' : 'Save program' }}
          </button>
        </div>
      </form>
      <p class="hint">
        Changing the credit policy or window only affects future attribution decisions;
        past decisions stay as they were.
      </p>
    </section>

    <section class="card">
      <div class="section-head">
        <div>
          <p class="eyebrow">Partners</p>
          <h2>Who can send traffic</h2>
        </div>
        <span class="muted">{{ partners.length }} partner{{ partners.length === 1 ? '' : 's' }}</span>
      </div>

      <form v-if="auth.isAdmin" class="inline-form" @submit.prevent="addPartner">
        <div class="field field-grow">
          <label for="partner-name">New partner name</label>
          <input id="partner-name" v-model="newPartnerName" type="text" maxlength="120" placeholder="e.g. Trail Guides" />
        </div>
        <button class="primary" type="submit" :disabled="savingPartner">
          {{ savingPartner ? 'Adding…' : 'Add partner' }}
        </button>
      </form>

      <div class="table-wrap">
        <table class="data-table">
          <thead>
            <tr>
              <th scope="col">Partner</th>
              <th scope="col">Slug</th>
              <th scope="col">Status</th>
              <th v-if="auth.isAdmin" scope="col">Actions</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="partner in partners" :key="partner.id">
              <th scope="row">{{ partner.name }}</th>
              <td><code>{{ partner.slug }}</code></td>
              <td>
                <span class="badge" :class="`partner-${partner.status.toLowerCase()}`">
                  {{ partner.status.toLowerCase() }}
                </span>
              </td>
              <td v-if="auth.isAdmin">
                <button type="button" class="link-button" @click="togglePartner(partner)">
                  {{ partner.status === 'ACTIVE' ? 'Pause partner' : 'Activate partner' }}
                </button>
              </td>
            </tr>
            <tr v-if="partners.length === 0 && !loadingPartners">
              <td :colspan="auth.isAdmin ? 4 : 3" class="empty">No partners yet.</td>
            </tr>
          </tbody>
        </table>
      </div>
      <p class="hint">
        Paused partners keep their old clicks and commissions, but new clicks from them are
        not eligible for attribution.
      </p>
    </section>

    <details v-if="auth.isAdmin" class="card">
      <summary><strong>Create another program</strong></summary>
      <p class="hint">
        Each program has its own partners, links, event types and sales. A second program
        makes the program switcher useful for comparing setups.
      </p>
      <form class="form-grid" @submit.prevent="createProgram">
        <div class="field">
          <label for="new-program-name">Name</label>
          <input id="new-program-name" v-model="newProgram.name" type="text" maxlength="120" required />
        </div>
        <div class="field">
          <label for="new-program-slug">Slug</label>
          <input id="new-program-slug" v-model="newProgram.slug" type="text" maxlength="60" pattern="[a-z0-9][a-z0-9-]{1,59}" placeholder="e.g. trail-co" required />
        </div>
        <div class="field">
          <label for="new-program-tracking">Tracking domain</label>
          <input id="new-program-tracking" v-model="newProgram.trackingDomain" type="text" maxlength="190" placeholder="go.trail-co.test" required />
        </div>
        <div class="field">
          <label for="new-program-site">Shop site domain</label>
          <input id="new-program-site" v-model="newProgram.siteDomain" type="text" maxlength="190" placeholder="shop.trail-co.test" required />
        </div>
        <div class="field">
          <label for="new-program-window">Referral window days</label>
          <input id="new-program-window" v-model="newProgram.referralWindowDays" type="number" min="1" max="365" required />
        </div>
        <div class="field">
          <label for="new-program-policy">Default credit policy</label>
          <select id="new-program-policy" v-model="newProgram.defaultCreditPolicy">
            <option v-for="(label, value) in policyLabels" :key="value" :value="value">{{ label }}</option>
          </select>
        </div>
        <div class="field">
          <label for="new-program-currency">Currency</label>
          <input id="new-program-currency" v-model="newProgram.currencyCode" type="text" maxlength="3" required />
        </div>
        <div class="form-actions">
          <button class="primary" type="submit" :disabled="savingNewProgram">
            {{ savingNewProgram ? 'Creating…' : 'Create program' }}
          </button>
        </div>
      </form>
    </details>
  </div>
</template>
