<script setup lang="ts">
import { onBeforeUnmount, reactive, ref, watch } from 'vue';
import { catalogApi } from '../api/catalog';
import { errorMessage } from '../api/http';
import type { EventType, Partner, TrackingLink } from '../api/types';
import { useAuthStore } from '../stores/auth';
import { useProgramStore } from '../stores/program';
import { formatDateTime } from '../utils/format';

const auth = useAuthStore();
const program = useProgramStore();

const links = ref<TrackingLink[]>([]);
const partners = ref<Partner[]>([]);
const eventTypes = ref<EventType[]>([]);
const loading = ref(false);
const error = ref('');
const actionError = ref('');
const saving = ref(false);
const createdLink = ref<TrackingLink | null>(null);
const copiedKey = ref<string | null>(null);
const copyMessage = ref('');
let copyTimer: ReturnType<typeof setTimeout> | null = null;
let requestId = 0;

const form = reactive({
  partnerId: '',
  eventTypeId: '',
  destinationUrl: '',
  campaign: '',
  priority: 0
});

async function load() {
  const token = auth.token;
  const slug = program.currentSlug;
  if (!token || !slug) return;
  const current = ++requestId;
  loading.value = true;
  error.value = '';
  try {
    const [linkRows, partnerRows, typeRows] = await Promise.all([
      catalogApi.links(token, slug),
      catalogApi.partners(token, slug),
      catalogApi.eventTypes(token, slug)
    ]);
    if (current !== requestId) return;
    links.value = linkRows;
    partners.value = partnerRows;
    eventTypes.value = typeRows;
    ensureSelections();
  } catch (failure) {
    if (current !== requestId) return;
    error.value = errorMessage(failure, 'Could not load tracking links.');
  } finally {
    if (current === requestId) loading.value = false;
  }
}

function ensureSelections() {
  if (!partners.value.some((partner) => String(partner.id) === form.partnerId)) {
    form.partnerId = partners.value.length > 0 ? String(partners.value[0].id) : '';
  }
  if (!eventTypes.value.some((type) => String(type.id) === form.eventTypeId)) {
    form.eventTypeId = eventTypes.value.length > 0 ? String(eventTypes.value[0].id) : '';
  }
}

async function createLink() {
  const token = auth.token;
  const currentProgram = program.currentProgram;
  if (!token || !currentProgram) return;
  actionError.value = '';
  createdLink.value = null;
  if (!form.partnerId || !form.eventTypeId) {
    actionError.value = 'Pick a partner and an event type first.';
    return;
  }
  saving.value = true;
  try {
    const link = await catalogApi.createLink(token, {
      programId: currentProgram.id,
      partnerId: Number(form.partnerId),
      eventTypeId: Number(form.eventTypeId),
      destinationUrl: form.destinationUrl.trim(),
      campaign: form.campaign.trim() || undefined,
      priority: Number(form.priority) || 0
    });
    links.value = [link, ...links.value];
    createdLink.value = link;
    form.destinationUrl = '';
    form.campaign = '';
    form.priority = 0;
  } catch (failure) {
    actionError.value = errorMessage(failure, 'Could not create the link.');
  } finally {
    saving.value = false;
  }
}

async function copy(text: string, key: string) {
  copyMessage.value = '';
  try {
    await navigator.clipboard.writeText(text);
    copiedKey.value = key;
    copyMessage.value = 'Copied to clipboard.';
    if (copyTimer) clearTimeout(copyTimer);
    copyTimer = setTimeout(() => {
      copiedKey.value = null;
    }, 2000);
  } catch {
    copyMessage.value = 'Copy failed — select the text and copy it by hand.';
  }
}

onBeforeUnmount(() => {
  if (copyTimer) clearTimeout(copyTimer);
});

watch(() => [auth.token, program.currentSlug], load, { immediate: true });
</script>

<template>
  <div class="page">
    <header class="page-header">
      <div>
        <p class="eyebrow">Tracking links</p>
        <h1>Links and tag snippets</h1>
        <p class="hint">
          A tracking link sends a visitor through Relay, drops a signed click ID into the
          destination URL, and the tag installed on the shop reports page loads and sales.
        </p>
      </div>
      <span v-if="loading" class="muted" role="status">Loading…</span>
    </header>

    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <p v-if="copyMessage" class="notice" role="status">{{ copyMessage }}</p>

    <section v-if="createdLink" class="card created-card" aria-label="New tracking link">
      <p class="eyebrow">New link ready</p>
      <h2>{{ createdLink.partnerName }} → {{ createdLink.eventTypeName }}</h2>
      <div class="copy-block">
        <p class="copy-label">Tracking URL</p>
        <div class="copy-row">
          <code class="copy-value">{{ createdLink.url }}</code>
          <button type="button" class="secondary" @click="copy(createdLink.url, `new-url-${createdLink.id}`)">
            {{ copiedKey === `new-url-${createdLink.id}` ? 'Copied' : 'Copy URL' }}
          </button>
        </div>
      </div>
      <div class="copy-block">
        <p class="copy-label">Tag snippet for the shop's pages</p>
        <pre class="snippet">{{ createdLink.tagSnippet }}</pre>
        <button
          type="button"
          class="secondary"
          @click="copy(createdLink.tagSnippet, `new-snippet-${createdLink.id}`)"
        >
          {{ copiedKey === `new-snippet-${createdLink.id}` ? 'Copied' : 'Copy snippet' }}
        </button>
      </div>
      <p class="hint">
        Put the snippet in the shop's <code>&lt;head&gt;</code>. It loads Relay's tag without
        blocking the page and remembers the program and event type for this shop.
      </p>
    </section>

    <section v-if="auth.isAdmin" class="card">
      <p class="eyebrow">Create a link</p>
      <h2>New tracking link</h2>
      <p v-if="actionError" class="error" role="alert">{{ actionError }}</p>
      <form class="form-grid" @submit.prevent="createLink">
        <div class="field">
          <label for="link-partner">Partner</label>
          <select id="link-partner" v-model="form.partnerId" required>
            <option v-for="partner in partners" :key="partner.id" :value="String(partner.id)">
              {{ partner.name }} ({{ partner.status.toLowerCase() }})
            </option>
          </select>
        </div>
        <div class="field">
          <label for="link-event">Event type</label>
          <select id="link-event" v-model="form.eventTypeId" required>
            <option v-for="type in eventTypes" :key="type.id" :value="String(type.id)">
              {{ type.name }}
            </option>
          </select>
        </div>
        <div class="field field-wide">
          <label for="link-destination">Destination URL</label>
          <input
            id="link-destination"
            v-model="form.destinationUrl"
            type="url"
            placeholder="https://shop.example.com/landing"
            required
          />
        </div>
        <div class="field">
          <label for="link-campaign">Campaign (optional)</label>
          <input id="link-campaign" v-model="form.campaign" type="text" maxlength="120" />
        </div>
        <div class="field">
          <label for="link-priority">Priority (ties go to the higher number)</label>
          <input id="link-priority" v-model.number="form.priority" type="number" min="0" max="100000" />
        </div>
        <div class="form-actions">
          <button class="primary" type="submit" :disabled="saving || partners.length === 0">
            {{ saving ? 'Creating…' : 'Create link' }}
          </button>
        </div>
      </form>
      <p v-if="partners.length === 0 || eventTypes.length === 0" class="hint">
        Add at least one partner and one event type in Setup before creating links.
      </p>
    </section>

    <section v-else class="card">
      <p class="eyebrow">Read-only account</p>
      <h2>Creating links needs an admin</h2>
      <p class="hint">
        You are signed in as a viewer. You can browse links and copy their URLs, but the
        server refuses writes from viewer accounts.
      </p>
    </section>

    <section class="card">
      <p class="eyebrow">All links</p>
      <h2>{{ links.length }} tracking link{{ links.length === 1 ? '' : 's' }}</h2>
      <div v-if="links.length > 0" class="table-wrap">
        <table class="data-table">
          <thead>
            <tr>
              <th scope="col">Partner / event</th>
              <th scope="col">Campaign</th>
              <th scope="col" class="num">Priority</th>
              <th scope="col">Tracking URL &amp; snippet</th>
              <th scope="col">Created</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="link in links" :key="link.id">
              <th scope="row">
                {{ link.partnerName }}
                <span class="muted">· {{ link.eventTypeName }}</span>
                <span class="muted mono-destination">{{ link.destinationUrl }}</span>
              </th>
              <td>{{ link.campaign || '—' }}</td>
              <td class="num">{{ link.priority }}</td>
              <td>
                <div class="copy-row">
                  <code class="copy-value">{{ link.url }}</code>
                  <button type="button" class="link-button" @click="copy(link.url, `url-${link.id}`)">
                    {{ copiedKey === `url-${link.id}` ? 'Copied' : 'Copy URL' }}
                  </button>
                </div>
                <details>
                  <summary>Tag snippet</summary>
                  <pre class="snippet">{{ link.tagSnippet }}</pre>
                  <button
                    type="button"
                    class="link-button"
                    @click="copy(link.tagSnippet, `snippet-${link.id}`)"
                  >
                    {{ copiedKey === `snippet-${link.id}` ? 'Copied' : 'Copy snippet' }}
                  </button>
                </details>
              </td>
              <td>{{ formatDateTime(link.createdAt) }}</td>
            </tr>
          </tbody>
        </table>
      </div>
      <p v-else-if="!loading" class="empty">No tracking links yet for this program.</p>
    </section>
  </div>
</template>
