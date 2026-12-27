import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { flushPromises, mount } from '@vue/test-utils';
import { createPinia, setActivePinia } from 'pinia';
import { createMemoryHistory } from 'vue-router';
import { createAppRouter } from '../router';
import { SESSION_STORAGE_KEY, useAuthStore } from '../stores/auth';
import { adminUser, jsonResponse, loginPayload, stubFetch } from '../test/helpers';
import LoginView from './LoginView.vue';

beforeEach(() => {
  localStorage.clear();
  setActivePinia(createPinia());
});

afterEach(() => {
  vi.unstubAllGlobals();
});

async function mountLogin(path = '/login') {
  const pinia = createPinia();
  setActivePinia(pinia);
  const router = createAppRouter(createMemoryHistory());
  await router.push(path);
  await router.isReady();
  const wrapper = mount(LoginView, {
    global: { plugins: [pinia, router] }
  });
  return { wrapper, router };
}

async function signIn(wrapper: Awaited<ReturnType<typeof mountLogin>>['wrapper'], email: string, password: string) {
  await wrapper.find('#email').setValue(email);
  await wrapper.find('#password').setValue(password);
  await wrapper.find('form').trigger('submit');
  await flushPromises();
}

describe('LoginView', () => {
  it('shows the demo accounts hint in dev mode', async () => {
    const { wrapper } = await mountLogin();

    const note = wrapper.find('[role="note"]').text();
    expect(note).toContain('admin@relay.test');
    expect(note).toContain('viewer@relay.test');
  });

  it('posts credentials to the backend and navigates to the requested page', async () => {
    const calls = stubFetch((call) => {
      expect(call.url).toBe('/api/v1/auth/login');
      expect(call.body).toEqual({ email: 'admin@relay.test', password: 'relay-demo-123' });
      return jsonResponse(loginPayload(adminUser));
    });
    const { wrapper, router } = await mountLogin('/login?redirect=%2Fdashboard%3Fwelcome%3D1');

    await signIn(wrapper, 'admin@relay.test', 'relay-demo-123');

    expect(calls).toHaveLength(1);
    expect(useAuthStore().isAuthenticated).toBe(true);
    expect(useAuthStore().role).toBe('admin');
    expect(router.currentRoute.value.fullPath).toBe('/dashboard?welcome=1');
    expect(localStorage.getItem(SESSION_STORAGE_KEY)).toContain('admin@relay.test');
    wrapper.unmount();
  });

  it('shows the server message and stays on login when the password is wrong', async () => {
    stubFetch((call) => {
      if (call.url === '/api/v1/auth/login') {
        return jsonResponse({ title: 'Unauthorized', detail: 'Invalid email or password.' }, 401);
      }
      throw new Error(`Unexpected call ${call.url}`);
    });
    const { wrapper, router } = await mountLogin();

    await signIn(wrapper, 'admin@relay.test', 'wrong-password');

    expect(wrapper.find('[role="alert"]').text()).toBe('Invalid email or password.');
    expect(wrapper.find('button[type="submit"]').attributes('disabled')).toBeUndefined();
    expect(router.currentRoute.value.name).toBe('login');
    expect(useAuthStore().isAuthenticated).toBe(false);
    wrapper.unmount();
  });

  it('explains field errors from validation responses', async () => {
    stubFetch(() =>
      jsonResponse(
        {
          title: 'Invalid request',
          detail: 'One or more fields are invalid',
          errors: [{ field: 'password', message: 'must not be blank' }]
        },
        400
      )
    );
    const { wrapper } = await mountLogin();

    await signIn(wrapper, 'admin@relay.test', 'short');

    expect(wrapper.find('[role="alert"]').text()).toBe('One or more fields are invalid');
    wrapper.unmount();
  });

  it('reports an unreachable backend clearly', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => {
        throw new TypeError('Failed to fetch');
      })
    );
    const { wrapper, router } = await mountLogin();

    await signIn(wrapper, 'admin@relay.test', 'relay-demo-123');

    expect(wrapper.find('[role="alert"]').text()).toBe('Is the backend running on port 8080?');
    expect(router.currentRoute.value.name).toBe('login');
    wrapper.unmount();
  });
});
