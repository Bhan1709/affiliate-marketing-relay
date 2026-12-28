import { expect, test } from '@playwright/test';
import {
  CLICK_ID_PATTERN,
  awaitConversionStatus,
  factRow,
  loginAsAdmin,
  openConversionDetail,
  identifyVisitor,
  uniqueVisitorId
} from './helpers';

test.describe.serial('full attribution journey', () => {
  test('admin creates a link, a shopper buys, and the refund reverses the commission', async ({
    page,
    context
  }) => {
    await identifyVisitor(context, uniqueVisitorId('journey'));

    // The console page doubles as the operator's screen; the shop gets its own.
    const shop = await context.newPage();

    // 1. An admin signs in and creates a tracking link for the demo shop.
    await loginAsAdmin(page);
    await page.getByRole('link', { name: 'Links' }).click();
    await expect(page.getByRole('heading', { name: 'New tracking link' })).toBeVisible();
    await page.getByLabel('Partner').selectOption({ label: 'Hiking Blog (active)' });
    await page.getByLabel('Event type').selectOption({ label: 'Online Sale' });
    await page.getByLabel('Destination URL').fill('http://localhost:4173/jackets/alpine');
    await page.getByLabel('Campaign (optional)').fill('e2e-journey');
    await page.getByLabel('Priority (ties go to the higher number)').fill('42');
    await page.getByRole('button', { name: 'Create link' }).click();

    const createdCard = page.locator('section[aria-label="New tracking link"]');
    await expect(createdCard).toBeVisible();
    const trackingUrl = (await createdCard.locator('code.copy-value').first().textContent())?.trim() ?? '';
    expect(trackingUrl).toMatch(/^http:\/\/localhost:8080\/c\//);

    // 2. A shopper opens the link: Relay redirects to the shop with a signed
    //    click ID, and the tag stores it once analytics consent is given.
    await shop.goto(trackingUrl);
    await expect(shop).toHaveURL(/localhost:4173\/jackets\/alpine\?relaycid=/);
    await shop.locator('#accept-analytics').click();
    await expect(shop.locator('#consent')).toBeHidden();
    await expect(shop.locator('#click-id')).toHaveText(CLICK_ID_PATTERN);

    // 3. The shopper buys the jacket; the tag reports the sale with sendBeacon.
    await shop.getByRole('button', { name: 'Add to cart' }).click();
    await shop.getByRole('button', { name: 'Proceed to checkout' }).click();
    await shop.getByRole('button', { name: 'Place order' }).click();
    const orderRef = (await shop.locator('#order-id').textContent())?.trim() ?? '';
    expect(orderRef).toMatch(/^ORD-/);
    await expect(shop.locator('#replay-status')).toContainText('202 Accepted');

    // 4. The console shows the sale attributed, with the full reasoning.
    await awaitConversionStatus(page, orderRef, 'Attributed');
    await openConversionDetail(page, orderRef);
    await expect(page.locator('h1 .badge')).toHaveText('Attributed');
    await expect(factRow(page, 'Source').locator('dd')).toHaveText('Shop tag');
    await expect(factRow(page, 'Click ID on the report').locator('dd code')).toHaveText(CLICK_ID_PATTERN);

    const whyPanel = page.locator('.why-panel');
    await expect(whyPanel.getByRole('heading', { name: 'Why this partner won' })).toBeVisible();
    await expect(whyPanel).toContainText('Last click');
    await expect(whyPanel).toContainText('30 days');
    await expect(whyPanel.locator('.why-winner')).toContainText('Partner #1');

    const attributionCard = page
      .locator('section.card')
      .filter({ has: page.locator('p.eyebrow', { hasText: 'Attribution' }) })
      .first();
    await expect(attributionCard).toContainText('Hiking Blog');
    // $180.00 sale x 8% = $14.40 commission.
    await expect(attributionCard).toContainText('$14.40');

    // 5. The shop refunds the order; the ledger gains an opposite row.
    await shop.getByRole('button', { name: 'Refund this order' }).click();
    await expect(shop.locator('#refund-status')).toContainText('Refund sent');

    await awaitConversionStatus(page, orderRef, 'Reversed');
    await openConversionDetail(page, orderRef);
    await expect(page.locator('h1 .badge')).toHaveText('Reversed');

    const ledgerCard = page
      .locator('section.card')
      .filter({ has: page.locator('p.eyebrow', { hasText: 'Action ledger' }) })
      .first();
    await expect(ledgerCard.getByText('CREDIT', { exact: true })).toBeVisible();
    await expect(ledgerCard.getByText('REVERSAL', { exact: true })).toBeVisible();
  });
});
