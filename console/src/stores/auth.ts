import { computed, ref } from 'vue';
import { defineStore } from 'pinia';
import { loginRequest, logoutRequest } from '../api/auth';
import type { Role, User } from '../api/types';

export const SESSION_STORAGE_KEY = 'relay_console_session';

interface StoredSession {
  token: string;
  expiresAt: string | null;
  user: User;
}

function readStoredSession(): StoredSession | null {
  try {
    const raw = localStorage.getItem(SESSION_STORAGE_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as Partial<StoredSession>;
    if (typeof parsed.token !== 'string' || !parsed.token) return null;
    const user = parsed.user;
    if (!user || typeof user.email !== 'string' || !user.email) return null;
    const role: Role = user.role === 'admin' ? 'admin' : 'viewer';
    const expiresAt = typeof parsed.expiresAt === 'string' ? parsed.expiresAt : null;
    if (expiresAt && Date.parse(expiresAt) <= Date.now()) {
      localStorage.removeItem(SESSION_STORAGE_KEY);
      return null;
    }
    return {
      token: parsed.token,
      expiresAt,
      user: {
        id: typeof user.id === 'number' ? user.id : 0,
        email: user.email,
        displayName: typeof user.displayName === 'string' && user.displayName
          ? user.displayName
          : user.email,
        role
      }
    };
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
  const expiresAt = ref<string | null>(saved?.expiresAt ?? null);
  const user = ref<User | null>(saved?.user ?? null);

  const isAuthenticated = computed(() => Boolean(token.value && user.value));
  const email = computed(() => user.value?.email ?? null);
  const displayName = computed(() => user.value?.displayName ?? null);
  const role = computed<Role>(() => user.value?.role ?? 'viewer');
  const isAdmin = computed(() => role.value === 'admin');

  async function login(operatorEmail: string, password: string): Promise<void> {
    const response = await loginRequest(operatorEmail.trim(), password);
    token.value = response.token;
    expiresAt.value = response.expiresAt ?? null;
    user.value = response.user;
    saveStoredSession({ token: token.value, expiresAt: expiresAt.value, user: user.value });
  }

  /** Clears the local session because the server no longer accepts the token. */
  function expire(): void {
    token.value = null;
    expiresAt.value = null;
    user.value = null;
    saveStoredSession(null);
  }

  /** Clears local state immediately, then tells the server (best effort). */
  async function logout(): Promise<void> {
    const previous = token.value;
    expire();
    if (!previous) return;
    try {
      await logoutRequest(previous);
    } catch {
      // The token is already gone from this browser; a failed revoke must not trap the user.
    }
  }

  return {
    token,
    expiresAt,
    user,
    isAuthenticated,
    email,
    displayName,
    role,
    isAdmin,
    login,
    logout,
    expire
  };
});
