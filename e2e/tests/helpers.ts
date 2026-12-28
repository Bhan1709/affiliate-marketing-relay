import { expect, type APIRequestContext, type BrowserContext, type Page } from '@playwright/test';

export const BACKEND_URL = 'http://localhost:8080';
export const ADMIN = { email: 'admin@relay.test', password: 'relay-demo-123' } as const;

/** The demo program seeded by backend/src/main/resources/db/dev. */
export const PROGRAM_SLUG = 'acme';
/** Seeded link: demoAcme0001 points at the demo shop's jacket page. */
export const DEMO_TRACKING_URL = `${BACKEND_URL}/c/demoAcme0001`;

/** Click IDs are minted as `<26-char ULID>.<6-char URL-safe HMAC>`. */
export const CLICK_ID_PATTERN = /^[0-9A-Z]{26}\.[A-Za-z0-9_-]{6}$/;

/**
 * Gives this browser context its own `relay_pid` identity before any page
 * loads. Without it, every local visitor looks identical to the backend
 * (same IP + user agent), and the 30-minute click dedupe window would
 * merge separate journeys into one click.
 */
export async function identifyVisitor(context: BrowserContext, visitorId: string): Promise<void> {
  await context.addCookies([
    { name: 'relay_pid', value: visitorId, url: 'http://localhost/' }
  ]);
}

export function uniqueVisitorId(label: string): string {
  return `e2e-${label}-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 8)}`;
}

/** Signs in through the real login form and waits for the dashboard. */
export async function loginAsAdmin(page: Page): Promise<void> {
  await page.goto('/login');
  await page.getByLabel('Email').fill(ADMIN.email);
  await page.getByLabel('Password').fill(ADMIN.password);
  await page.getByRole('button', { name: 'Sign in' }).click();
  await expect(page).toHaveURL(/\/dashboard$/);
  await expect(page.locator('.session-email')).toHaveText('Demo Admin');
  // Exactly one demo program exists; make sure it is the active one.
  await expect(page.locator('.program-switch select')).toHaveValue(PROGRAM_SLUG);
}

/**
 * Opens the conversions list filtered to one order and keeps reloading until
 * the background attribution worker has written the expected decision.
 */
export async function awaitConversionStatus(
  page: Page,
  orderRef: string,
  status: 'Pending' | 'Attributed' | 'Rejected' | 'Reversed'
): Promise<void> {
  await page.goto(`/conversions?q=${encodeURIComponent(orderRef)}`);
  const firstRowBadge = page.locator('table tbody tr').first().locator('.badge');
  await expect(async () => {
    await page.reload();
    await expect(firstRowBadge).toHaveText(status, { timeout: 2_000 });
  }).toPass({ timeout: 30_000 });
}

/** Opens the conversion detail page for an order and waits for it to render. */
export async function openConversionDetail(page: Page, orderRef: string): Promise<void> {
  await page.goto(`/conversions?q=${encodeURIComponent(orderRef)}`);
  await page.getByRole('link', { name: orderRef }).first().click();
  await expect(page.locator('h1')).toContainText(orderRef);
}

/** The attribution fact row inside the "Sale" card (source / click id / …). */
export function factRow(page: Page, label: string): ReturnType<Page['locator']> {
  return page.locator('.fact-grid > div').filter({ has: page.locator('dt', { hasText: label }) });
}

/** Logs in through the API and returns the bearer token. */
export async function apiLogin(request: APIRequestContext): Promise<string> {
  const response = await request.post(`${BACKEND_URL}/api/v1/auth/login`, {
    data: { email: ADMIN.email, password: ADMIN.password }
  });
  expect(response.ok()).toBeTruthy();
  const body = (await response.json()) as { token: string };
  return body.token;
}

/** Today's initiated/attributable click totals from the efficacy report. */
export async function efficacyTotals(
  request: APIRequestContext,
  token: string
): Promise<{ initiated: number; attributable: number }> {
  const response = await request.get(
    `${BACKEND_URL}/api/v1/reports/efficacy?program=${PROGRAM_SLUG}&days=1`,
    { headers: { Authorization: `Bearer ${token}` } }
  );
  expect(response.ok()).toBeTruthy();
  const body = (await response.json()) as {
    totals: { initiated: number; attributable: number };
  };
  return body.totals;
}
