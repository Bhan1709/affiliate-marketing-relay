import { computed, ref } from 'vue';
import { defineStore } from 'pinia';
import { loginRequest } from '../api/auth';

export const SESSION_STORAGE_KEY = 'relay_console_session';

interface StoredSession {
  token: string;
  email: string;
}

function readStoredSession(): StoredSession | null {
  try {
    const raw = localStorage.getItem(SESSION_STORAGE_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as Partial<StoredSession>;
    if (typeof parsed.token !== 'string' || !parsed.token) return null;
    if (typeof parsed.email !== 'string' || !parsed.email) return null;
    return { token: parsed.token, email: parsed.email };
  } catch {
    return null;
  }
}

function saveStoredSession(session: StoredSession | null): void {
  try {
    if (session) localStorage.setItem(SESSION_STORAGE_KEY, JSON.stringify(session));
    else localStorage.removeItem(SESSION_STORAGE_KEY);
  } catch {
    // Storage can be blocked; the in-memory session still works for this tab.
  }
}

export const useAuthStore = defineStore('auth', () => {
  const saved = readStoredSession();
  const token = ref<string | null>(saved?.token ?? null);
  const email = ref<string | null>(saved?.email ?? null);
  const isAuthenticated = computed(() => Boolean(token.value));

  async function login(userEmail: string, password: string): Promise<void> {
    const response = await loginRequest(userEmail.trim(), password);
    token.value = response.token;
    email.value = response.user?.email ?? userEmail.trim();
    saveStoredSession({ token: token.value, email: email.value });
  }

  function logout(): void {
    token.value = null;
    email.value = null;
    saveStoredSession(null);
  }

  return { token, email, isAuthenticated, login, logout };
});