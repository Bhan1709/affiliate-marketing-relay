import { beforeEach, describe, expect, it } from 'vitest';
import { flushPromises, mount } from '@vue/test-utils';
import { createPinia, setActivePinia } from 'pinia';
import { createMemoryHistory } from 'vue-router';
import { createAppRouter } from '../router';
import { SESSION_STORAGE_KEY, useAuthStore } from '../stores/auth';
import LoginView from './LoginView.vue';

beforeEach(() => {
  localStorage.clear();
  setActivePinia(createPinia());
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

describe('LoginView', () => {
  it('shows the dev mock notice in test/dev mode', async () => {
    const { wrapper } = await mountLogin();

    expect(wrapper.find('[role="note"]').text()).toContain('login is mocked');
  });

  it('signs in and navigates to the page requested before login', async () => {
    const { wrapper, router } = await mountLogin('/login?redirect=%2Fdashboard%3Fwelcome%3D1');

    await wrapper.find('#email').setValue('operator@acme.test');
    await wrapper.find('#password').setValue('correct-horse');
    await wrapper.find('form').trigger('submit');
    await flushPromises();

    expect(useAuthStore().isAuthenticated).toBe(true);
    expect(router.currentRoute.value.fullPath).toBe('/dashboard?welcome=1');
    expect(localStorage.getItem(SESSION_STORAGE_KEY)).toContain('operator@acme.test');
    wrapper.unmount();
  });

  it('shows an error and stays on login when the credentials are rejected', async () => {
    const { wrapper, router } = await mountLogin();

    await wrapper.find('#email').setValue('operator@acme.test');
    await wrapper.find('#password').setValue('short');
    await wrapper.find('form').trigger('submit');
    await flushPromises();

    expect(wrapper.find('[role="alert"]').text()).toContain('at least 8 characters');
    expect(wrapper.find('button[type="submit"]').attributes('disabled')).toBeUndefined();
    expect(router.currentRoute.value.name).toBe('login');
    expect(useAuthStore().isAuthenticated).toBe(false);
    wrapper.unmount();
  });
});