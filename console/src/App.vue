<script setup lang="ts">
import { RouterLink, RouterView, useRouter } from 'vue-router';
import { useAuthStore } from './stores/auth';

const auth = useAuthStore();
const router = useRouter();

function signOut() {
  auth.logout();
  router.push({ name: 'login' });
}
</script>

<template>
  <div class="app-shell">
    <header class="topbar">
      <RouterLink
        :to="auth.isAuthenticated ? { name: 'dashboard' } : { name: 'login' }"
        class="brand"
      >
        Relay <span>console</span>
      </RouterLink>

      <div v-if="auth.isAuthenticated" class="session">
        <span class="session-email">{{ auth.email }}</span>
        <button type="button" class="link-button" @click="signOut">Sign out</button>
      </div>
    </header>

    <main class="content">
      <RouterView />
    </main>
  </div>
</template>