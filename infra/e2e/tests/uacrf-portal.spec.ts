import { test, expect } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';

const PORTAL_ROUTES = [
  '/',
  '/journeys',
  '/services',
  '/agents',
  '/dependencies',
  '/ai-dependencies',
  '/evidence',
  '/assess',
  '/control',
  '/recover',
  '/resources',
  '/knowledge',
  '/advisory',
  '/assurance',
  '/compute',
  '/models',
  '/orchestration',
  '/settings/connections',
  '/settings/access',
  '/settings/admin-suite'
];

for (const route of PORTAL_ROUTES) {
  test(`route ${route} renders cleanly with WCAG 2.2 AA landmarks`, async ({ page }) => {
    const pageErrors: string[] = [];
    page.on('pageerror', err => pageErrors.push(err.message));

    const response = await page.goto(route, { waitUntil: 'domcontentloaded' });
    expect(response?.status()).toBe(200);
    expect(pageErrors).toEqual([]);

    await expect(page.locator('a.uacrf-skip-link')).toHaveAttribute('href', '#main-content');
    await expect(page.locator('#main-content')).toBeVisible();
    await expect(page.locator('aside.uacrf-sidebar')).toBeVisible();

    const axeResults = await new AxeBuilder({ page })
      .withTags(['wcag2a', 'wcag2aa', 'wcag21aa', 'wcag22aa'])
      .analyze();

    const seriousOrCritical = axeResults.violations.filter(
      v => v.impact === 'critical' || v.impact === 'serious'
    );
    expect(seriousOrCritical, `WCAG serious/critical violations on ${route}`).toEqual([]);
  });
}

test('connections page exposes continuous stream toggle and multi-account/multi-region form', async ({ page }) => {
  const response = await page.goto('/settings/connections', { waitUntil: 'domcontentloaded' });
  expect(response?.status()).toBe(200);

  await expect(page.locator('form[action*="/settings/connections/stream-policy"]').first()).toBeVisible();
  await expect(page.locator('form[action*="/settings/connections/create"]')).toBeVisible();
  await expect(page.locator('#connAccount')).toBeVisible();
  await expect(page.locator('#connRegions')).toBeVisible();
  await expect(page.locator('#connRole')).toBeVisible();
  await expect(page.locator('#pollRegion')).toBeVisible();
  await expect(page.locator('#pollAccount')).toBeVisible();
});
