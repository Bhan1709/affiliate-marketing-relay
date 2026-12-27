import {
  createRouter,
  createWebHistory,
  type RouteRecordRaw,
  type Router,
  type RouterHistory
} from 'vue-router';
import { useAuthStore } from '../stores/auth';
import ConversionDetailView from '../views/ConversionDetailView.vue';
import ConversionsView from '../views/ConversionsView.vue';
import DashboardView from '../views/DashboardView.vue';
import EventTypesView from '../views/EventTypesView.vue';
import LinksView from '../views/LinksView.vue';
import LiveView from '../views/LiveView.vue';
import LoginView from '../views/LoginView.vue';
import SetupView from '../views/SetupView.vue';
import SimulatorView from '../views/SimulatorView.vue';

export const routes: RouteRecordRaw[] = [
  { path: '/', redirect: '/dashboard' },
  { path: '/login', name: 'login', component: LoginView, meta: { title: 'Sign in' } },
  {
    path: '/dashboard',
    name: 'dashboard',
    component: DashboardView,
    meta: { requiresAuth: true, title: 'Dashboard' }
  },
  {
    path: '/conversions',
    name: 'conversions',
    component: ConversionsView,
    meta: { requiresAuth: true, title: 'Conversions' }
  },
  {
    path: '/conversions/:id(\\d+)',
    name: 'conversion-detail',
    component: ConversionDetailView,
    meta: { requiresAuth: true, title: 'Conversion' }
  },
  { path: '/live', name: 'live', component: LiveView, meta: { requiresAuth: true, title: 'Live inspector' } },
  { path: '/links', name: 'links', component: LinksView, meta: { requiresAuth: true, title: 'Tracking links' } },
  {
    path: '/event-types',
    name: 'event-types',
    component: EventTypesView,
    meta: { requiresAuth: true, title: 'Event types' }
  },
  {
    path: '/simulator',
    name: 'simulator',
    component: SimulatorView,
    meta: { requiresAuth: true, title: 'Attribution simulator' }
  },
  { path: '/setup', name: 'setup', component: SetupView, meta: { requiresAuth: true, title: 'Setup' } },
  { path: '/:pathMatch(.*)*', redirect: '/dashboard' }
];

/** Accepts only same-origin paths that are safe to navigate to after login. */
export function safeRedirect(value: unknown): string | null {
  if (typeof value !== 'string') return null;
  if (!value.startsWith('/') || value.startsWith('//') || value.includes('\\')) return null;
  if (value === '/login' || value.startsWith('/login?') || value.startsWith('/login#')) return null;
  return value;
}

export function installAuthGuard(router: Router): void {
  router.beforeEach((to) => {
    const auth = useAuthStore();

    if (to.meta.requiresAuth && !auth.isAuthenticated) {
      return { name: 'login', query: { redirect: to.fullPath } };
    }

    if (to.name === 'login' && auth.isAuthenticated) {
      return safeRedirect(to.query.redirect) ?? { name: 'dashboard' };
    }

    return true;
  });

  router.afterEach((to) => {
    if (typeof document === 'undefined') return;
    const title = typeof to.meta.title === 'string' ? to.meta.title : null;
    document.title = title ? `${title} · Relay Console` : 'Relay Console';
  });
}

export function createAppRouter(history: RouterHistory = createWebHistory()): Router {
  const router = createRouter({ history, routes });
  installAuthGuard(router);
  return router;
}
