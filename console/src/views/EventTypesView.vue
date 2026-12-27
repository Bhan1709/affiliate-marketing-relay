<script setup lang="ts">
import { reactive, ref, watch } from 'vue';
import { catalogApi } from '../api/catalog';
import { errorMessage } from '../api/http';
import type { EventKind, EventType, PayoutType } from '../api/types';
import { useAuthStore } from '../stores/auth';
import { useProgramStore } from '../stores/program';
import { eventKindLabels } from '../utils/attribution';
import { formatPayout } from '../utils/format';

const KINDS: EventKind[] = ['SALE', 'LEAD', 'SIGNUP', 'CART'];
const PAYOUT_TYPES: PayoutType[] = ['PERCENT', 'FLAT'];

const auth = useAuthStore();
const program = useProgramStore();

const eventTypes = ref<EventType[]>([]);
const loading = ref(false);
const error = ref('');
const actionError = ref('');
const actionMessage = ref('');
const saving = ref(false);
const editingId = ref<number | null>(null);
let requestId = 0;

const form = reactive({
  name: '',
  kind: 'SALE' as EventKind,
  payoutType: 'PERCENT' as PayoutType,
  defaultPayout: ''
});

function resetForm() {
  editingId.value = null;
  form.name = '';
  form.kind = 'SALE';
  form.payoutType = 'PERCENT';
  form.defaultPayout = '';
}

async function load() {
  const token = auth.token;
  const slug = program.currentSlug;
  if (!token || !slug) return;
  const current = ++requestId;
  loading.value = true;
  error.value = '';
  try {
    const rows = await catalogApi.eventTypes(token, slug);
    if (current !== requestId) return;
    eventTypes.value = rows;
  } catch (failure) {
    if (current !== requestId) return;
    error.value = errorMessage(failure, 'Could not load event types.');
  } finally {
    if (current === requestId) loading.value = false;
  }
}

function startEdit(type: EventType) {
  actionError.value = '';
  actionMessage.value = '';
  editingId.value = type.id;
  form.name = type.name;
  form.kind = type.kind;
  form.payoutType = type.payoutType;
  form.defaultPayout = String(type.defaultPayout);
}

async function save() {
  const token = auth.token;
  const currentProgram = program.currentProgram;
  if (!token || !currentProgram) return;
  actionError.value = '';
  actionMessage.value = '';
  if (form.defaultPayout === '' || Number.isNaN(Number(form.defaultPayout))) {
    actionError.value = 'Enter a payout amount (use 0 for no commission).';
    return;
  }
  saving.value = true;
  try {
    const payload = {
      name: form.name.trim(),
      kind: form.kind,
      defaultPayout: Number(form.defaultPayout),
      payoutType: form.payoutType
    };
    if (editingId.value !== null) {
      const updated = await catalogApi.updateEventType(token, editingId.value, payload);
      const index = eventTypes.value.findIndex((entry) => entry.id === updated.id);
      if (index >= 0) eventTypes.value.splice(index, 1, updated);
      actionMessage.value = `Saved “${updated.name}”. New sales of this type use the updated payout.`;
    } else {
      const created = await catalogApi.createEventType(token, {
        ...payload,
        programId: currentProgram.id
      });
      eventTypes.value = [...eventTypes.value, created];
      actionMessage.value = `Added “${created.name}”.`;
    }
    resetForm();
  } catch (failure) {
    actionError.value = errorMessage(failure, 'Could not save the event type.');
  } finally {
    saving.value = false;
  }
}

watch(() => [auth.token, program.currentSlug], () => {
  resetForm();
  actionError.value = '';
  actionMessage.value = '';
  void load();
}, { immediate: true });
</script>

<template>
  <div class="page">
    <header class="page-header">
      <div>
        <p class="eyebrow">Event types</p>
        <h1>What a shop can report</h1>
        <p class="hint">
          An event type is something a shop reports, like a sale or a newsletter signup,
          with the payout rule used when it is attributed.
        </p>
      </div>
      <span v-if="loading" class="muted" role="status">Loading…</span>
    </header>

    <p v-if="error" class="error" role="alert">{{ error }}</p>

    <section v-if="auth.isAdmin" class="card">
      <p class="eyebrow">{{ editingId === null ? 'Add an event type' : `Editing #${editingId}` }}</p>
      <h2>{{ editingId === null ? 'New conversion type' : 'Edit event type' }}</h2>
      <p v-if="actionError" class="error" role="alert">{{ actionError }}</p>
      <form class="form-grid" @submit.prevent="save">
        <div class="field field-wide">
          <label for="event-name">Name</label>
          <input
            id="event-name"
            v-model="form.name"
            type="text"
            maxlength="80"
            placeholder="e.g. Online Sale"
            required
          />
        </div>
        <div class="field">
          <label for="event-kind">Kind</label>
          <select id="event-kind" v-model="form.kind">
            <option v-for="kind in KINDS" :key="kind" :value="kind">
              {{ eventKindLabels[kind] }} ({{ kind }})
            </option>
          </select>
        </div>
        <div class="field">
          <label for="event-payout-type">Payout type</label>
          <select id="event-payout-type" v-model="form.payoutType">
            <option v-for="type in PAYOUT_TYPES" :key="type" :value="type">
              {{ type === 'PERCENT' ? 'Percent of sale' : 'Flat amount' }}
            </option>
          </select>
        </div>
        <div class="field">
          <label for="event-payout">
            {{ form.payoutType === 'PERCENT' ? 'Percent (0–100)' : `Amount (${program.currentProgram?.currencyCode ?? 'USD'})` }}
          </label>
          <input
            id="event-payout"
            v-model="form.defaultPayout"
            type="number"
            min="0"
            step="0.0001"
            required
          />
        </div>
        <div class="form-actions">
          <button class="primary" type="submit" :disabled="saving">
            {{ saving ? 'Saving…' : editingId === null ? 'Add event type' : 'Save changes' }}
          </button>
          <button v-if="editingId !== null" type="button" class="secondary" @click="resetForm">
            Cancel
          </button>
        </div>
      </form>
      <p class="hint">
        Changing a payout rule affects future attributions. Sales that were already
        attributed keep the rule they were decided with.
      </p>
    </section>

    <section v-else class="card">
      <p class="eyebrow">Read-only account</p>
      <h2>Editing event types needs an admin</h2>
      <p class="hint">You are signed in as a viewer. The server refuses writes from viewer accounts.</p>
    </section>

    <p v-if="actionMessage" class="notice" role="status">{{ actionMessage }}</p>

    <section class="card">
      <p class="eyebrow">Configured types</p>
      <h2>{{ eventTypes.length }} event type{{ eventTypes.length === 1 ? '' : 's' }}</h2>
      <div v-if="eventTypes.length > 0" class="table-wrap">
        <table class="data-table">
          <thead>
            <tr>
              <th scope="col">Name</th>
              <th scope="col">Kind</th>
              <th scope="col">Payout</th>
              <th scope="col">Currency</th>
              <th v-if="auth.isAdmin" scope="col">Actions</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="type in eventTypes" :key="type.id">
              <th scope="row">{{ type.name }}</th>
              <td>{{ eventKindLabels[type.kind] ?? type.kind }}</td>
              <td>
                {{ formatPayout(type.payoutType, type.defaultPayout, type.payoutCurrency) }}
                <span class="muted">({{ type.payoutType.toLowerCase() }})</span>
              </td>
              <td>{{ type.payoutCurrency }}</td>
              <td v-if="auth.isAdmin">
                <button type="button" class="link-button" @click="startEdit(type)">Edit</button>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
      <p v-else-if="!loading" class="empty">No event types yet. Add one above so links and sales can use it.</p>
    </section>
  </div>
</template>
