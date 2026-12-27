import { createApp } from 'vue';
import { createPinia } from 'pinia';
import App from './App.vue';
import { setUnauthorizedHandler } from './api/http';
import { createAppRouter } from './router';
import { useAuthStore } from './stores/auth';
import './assets/main.css';

const app = createApp(App);
const pinia = createPinia();
app.use(pinia);

const auth = useAuthStore(pinia);
const router = createAppRouter();

// A 401 on an authenticated call means the token expired or was revoked. Drop
// the session and send the operator back to login, remembering where they were.
setUnauthorizedHandler(() => {
  if (!auth.isAuthenticated) return;
  auth.expire();
  const current = router.currentRoute.value;
  if (current.name !== 'login') {
    void router.replace({ name: 'login', query: { redirect: current.fullPath } });
  }
});

app.use(router);
app.mount('#app');
