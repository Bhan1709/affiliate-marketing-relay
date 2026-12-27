<script setup lang="ts">
import { watch } from 'vue';
import { RouterLink, RouterView, useRouter } from 'vue-router';
import { useAuthStore } from './stores/auth';
import { useProgramStore } from './stores/program';

const auth = useAuthStore();
const programs = useProgramStore();
const router = useRouter();

const navItems = [
  { name: 'dashboard', label: 'Dashboard' },
  { name: 'conversions', label: 'Conversions' },
  { name: 'live', label: 'Live' },
  { name: 'links', label: 'Links' },
  { name: 'event-types', label: 'Event types' },
  { name: 'simulator', label: 'Simulator' },
  { name: 'setup', label: 'Setup' }
];

watch(
  () => auth.isAuthenticated,
  (signedIn) => {
    if (signedIn && auth.token) {
      void programs.load(auth.token);
    } else if (!signedIn) {
      programs.reset();
    }
  },
  { immediate: true }
);

function switchProgram(event: Event) {
  programs.select((event.target as HTMLSelectElement).value);
}

async function signOut() {
  await auth.logout();
  await router.push({ name: 'login' });
}
</script>

<template>
  <div class="app-shell">
    <header class="topbar">
      <div class="topbar-row">
        <RouterLink
          :to="auth.isAuthenticated ? { name: 'dashboard' } : { name: 'login' }"
          class="brand"
        >
          Relay <span>console</span>
        </RouterLink>

        <div v-if="auth.isAuthenticated" class="session">
          <label v-if="programs.programs.length > 0" class="program-switch">
            <span>Program</span>
            <select
              :value="programs.currentSlug ?? ''"
              aria-label="Active program"
              @change="switchProgram"
            >
              <option v-for="item in programs.programs" :key="item.id" :value="item.slug">
                {{ item.name }}
              </option>
            </select>
          </label>
          <span class="session-email">{{ auth.displayName }}</span>
          <span class="role-badge" :class="`role-${auth.role}`">{{ auth.role }}</span>
          <button type="button" class="link-button" @click="signOut">Sign out</button>
        </div>
      </div>

      <nav v-if="auth.isAuthenticated" class="main-nav" aria-label="Console sections">
        <RouterLink
          v-for="item in navItems"
          :key="item.name"
          :to="{ name: item.name }"
          class="nav-link"
        >
          {{ item.label }}
        </RouterLink>
      </nav>
    </header>

    <main class="content">
      <p v-if="auth.isAuthenticated && programs.error" class="error" role="alert">
        {{ programs.error }}
      </p>
      <RouterView />
    </main>
  </div>
</template>
