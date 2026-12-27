<script setup lang="ts">
import { useAuthStore } from '../stores/auth';

const auth = useAuthStore();
</script>

<template>
  <section class="card dashboard">
    <p class="eyebrow">Signed in</p>
    <h1>Welcome back</h1>
    <p>You are signed in as <strong>{{ auth.email }}</strong>.</p>
    <p class="hint">
      The console shell is working: Vite and TypeScript, Pinia holding the session token,
      and a router guard protecting this page. Program, link and conversion screens
      arrive in Milestone 4.
    </p>
  </section>
</template>