import { expect, test } from '@playwright/test';
import {
  DEMO_TRACKING_URL,
  PROGRAM_SLUG,
  apiLogin,
  awaitConversionStatus,
  efficacyTotals,
  factRow,
  loginAsAdmin,
  openConversionDetail,
  identifyVisitor,
  uniqueVisitorId
} from './helpers';

test.describe.serial('tag blocked', () => {
  test('a lost tag rejects the sale and shows up as tracking loss', async ({
    page,
    context,
    request
  }) => {
    await identifyVisitor(context, uniqueVisitorId('blocked'));

    // Baseline: today's click totals before this journey starts.
    const token = await apiLogin(request);
    const before = await efficacyTotals(request, token);

    // The shop's tag.js never loads in this browser — the failure mode the
    // efficacy report exists to catch.
    await context.route('**/tag.js', (route) => route.abort());

    // The click still happens: Relay redirects and records an initiated click.
    await page.goto(DEMO_TRACKING_URL);
    await expect(page).toHaveURL(/localhost:4173\/jackets\/alpine\?relaycid=/);

    // But the tag is gone, so no click ID can ever be displayed or stored.
    await page.locator('#accept-analytics').click();
    await expect(page.locator('#consent')).toBeHidden();
    await expect(page.locator('#click-id')).toHaveText('waiting for tag…');

    // The shop's server reports the sale without a click ID.
    await page.getByRole('button', { name: 'Add to cart' }).click();
    await page.getByRole('button', { name: 'Proceed to checkout' }).click();
    await page.getByRole('button', { name: 'Place order' }).click();
    const orderRef = (await page.locator('#order-id').textContent())?.trim() ?? '';
    expect(orderRef).toMatch(/^ORD-/);
    await expect(page.locator('#replay-status')).toContainText('reported this sale from its own server');

    // The click count went up by one, the attributable count did not move:
    // that is exactly one unit of tracking loss.
    await expect
      .poll(async () => {
        const totals = await efficacyTotals(request, token);
        return { initiated: totals.initiated, attributable: totals.attributable };
      }, { timeout: 20_000 })
      .toEqual({ initiated: before.initiated + 1, attributable: before.attributable });

    // The console shows the sale rejected because no click could be credited.
    await loginAsAdmin(page);
    await awaitConversionStatus(page, orderRef, 'Rejected');
    await openConversionDetail(page, orderRef);
    await expect(page.locator('h1 .badge')).toHaveText('Rejected');
    await expect(factRow(page, 'Source').locator('dd')).toHaveText('Server report');
    await expect(factRow(page, 'Click ID on the report').locator('dd')).toHaveText('None');
    await expect(page.locator('.rejection-lead')).toHaveText(
      'No eligible click was found for this sale.'
    );

    // And the dashboard totals now show clicks that never reached the tag.
    await page.getByRole('link', { name: 'Dashboard' }).click();
    const efficacyStat = page
      .locator('.stat-grid .stat')
      .filter({ hasText: 'Tracking efficacy' });
    await expect(efficacyStat).toBeVisible();
    const totalsHint = (await efficacyStat.locator('p.hint').textContent()) ?? '';
    const match = /([\d,]+) of ([\d,]+) clicks/.exec(totalsHint);
    expect(match, totalsHint).toBeTruthy();
    const attributable = Number(match![1].replace(/,/g, ''));
    const initiated = Number(match![2].replace(/,/g, ''));
    expect(attributable, totalsHint).toBeLessThan(initiated);
  });
});
