<script setup lang="ts">
import { ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ApiError } from '../api/http';
import { usesMockAuth } from '../api/auth';
import { safeRedirect } from '../router';
import { useAuthStore } from '../stores/auth';

const auth = useAuthStore();
const route = useRoute();
const router = useRouter();

const email = ref('');
const password = ref('');
const submitting = ref(false);
const errorMessage = ref('');
const mockAuth = usesMockAuth();

async function submit() {
  errorMessage.value = '';
  submitting.value = true;
  try {
    await auth.login(email.value, password.value);
    const target = safeRedirect(route.query.redirect) ?? '/dashboard';
    await router.push(target);
  } catch (error) {
    if (error instanceof ApiError) errorMessage.value = error.message;
    else errorMessage.value = 'Something went wrong while signing in.';
  } finally {
    submitting.value = false;
  }
}
</script>

<template>
  <section class="auth-layout">
    <form class="card auth-card" @submit.prevent="submit">
      <p class="eyebrow">Relay console</p>
      <h1>Sign in</h1>
      <p class="hint">Use your operator account to manage programs, links and conversions.</p>

      <p v-if="mockAuth" class="notice" role="note">
        Milestone 2 preview: login is mocked in development. Any email and a password of
        8 or more characters works until the backend auth endpoint exists.
      </p>

      <p v-if="errorMessage" class="error" role="alert">{{ errorMessage }}</p>

      <label for="email">Email</label>
      <input
        id="email"
        v-model.trim="email"
        name="email"
        type="email"
        autocomplete="username"
        required
        :disabled="submitting"
      />

      <label for="password">Password</label>
      <input
        id="password"
        v-model="password"
        name="password"
        type="password"
        autocomplete="current-password"
        minlength="8"
        required
        :disabled="submitting"
      />

      <button class="primary" type="submit" :disabled="submitting">
        {{ submitting ? 'Signing in…' : 'Sign in' }}
      </button>
    </form>
  </section>
</template>