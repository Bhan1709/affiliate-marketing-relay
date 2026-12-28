import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { defineConfig } from '@playwright/test';

/**
 * Browser end-to-end tests for the whole Relay stack.
 *
 * Three processes must be up before any test runs, and Playwright starts
 * them for us (in this order, waiting for each URL to answer):
 *
 *   1. backend   — Spring Boot on :8080, via scripts/backend.mjs so the same
 *                  command works on Windows (mvnw.cmd) and Linux (./mvnw).
 *   2. console   — the Vue dev server on :5173, whose /api proxy reaches :8080.
 *   3. demo shop — the plain Node shop on :4173 that the tag is installed on.
 *
 * MySQL is not managed here: locally the relay-mysql container from
 * infra/docker-compose.yaml is expected to be running; in CI the workflow
 * starts a MySQL service container with the same credentials.
 */
const BACKEND_HEALTH = 'http://localhost:8080/actuator/health';
const CONSOLE_URL = 'http://localhost:5173';
const SHOP_URL = 'http://localhost:4173';

const configDir = path.dirname(fileURLToPath(import.meta.url));
const repoRoot = path.join(configDir, '..');

export default defineConfig({
  testDir: './tests',
  // One worker, serial: both journeys write to the same demo program and the
  // efficacy report reads today's clicks, so parallel runs would blur totals.
  fullyParallel: false,
  workers: 1,
  timeout: 90_000,
  expect: { timeout: 15_000 },
  forbidOnly: !!process.env.CI,
  retries: process.env.CI ? 1 : 0,
  reporter: [['list'], ['html', { open: 'never' }]],
  use: {
    baseURL: CONSOLE_URL,
    trace: 'retain-on-failure',
    actionTimeout: 10_000,
    navigationTimeout: 20_000
  },
  webServer: [
    {
      name: 'backend',
      command: 'node scripts/backend.mjs',
      url: BACKEND_HEALTH,
      cwd: configDir,
      reuseExistingServer: !process.env.CI,
      timeout: 300_000,
      stdout: 'pipe'
    },
    {
      name: 'console',
      command: 'npm run dev',
      url: CONSOLE_URL,
      cwd: path.join(repoRoot, 'console'),
      reuseExistingServer: !process.env.CI,
      timeout: 120_000
    },
    {
      name: 'demo shop',
      command: 'node server.mjs',
      url: SHOP_URL,
      cwd: path.join(repoRoot, 'demo-store'),
      reuseExistingServer: !process.env.CI,
      timeout: 30_000
    }
  ]
});
