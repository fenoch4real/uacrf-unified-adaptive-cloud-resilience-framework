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
  '/evidence/quality',
  '/assess',
  '/control',
  '/control/approvals',
  '/recover',
  '/experiments',
  '/resources',
  '/knowledge',
  '/advisory',
  '/advisory/setup',
  '/assurance',
  '/compute',
  '/models',
  '/orchestration',
  '/setup',
  '/settings/connections',
  '/settings/webhooks',
  '/settings/access',
  '/settings/roles',
  '/settings/audit',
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

test('post-MVP UI enhancements expose webhooks, experiments, SSE toggle, and control export', async ({ page }) => {
  await page.goto('/control', { waitUntil: 'domcontentloaded' });
  await expect(page.locator('#sseToggleBtn')).toBeVisible();
  await expect(page.locator('a[href*="/control/export"]')).toBeVisible();

  await page.goto('/settings/webhooks', { waitUntil: 'domcontentloaded' });
  await expect(page.locator('form[action="/settings/webhooks"]')).toBeVisible();
  await expect(page.locator('form[action*="/settings/webhooks/dispatch"]')).toBeVisible();
  await expect(page.locator('#whName')).toBeVisible();
  await expect(page.locator('#whUrl')).toBeVisible();

  await page.goto('/experiments', { waitUntil: 'domcontentloaded' });
  await expect(page.locator('form[action*="/experiments"]')).toBeVisible();
  await expect(page.locator('#expName')).toBeVisible();
  await expect(page.locator('#expBlast')).toBeVisible();

  await page.goto('/settings/admin-suite', { waitUntil: 'domcontentloaded' });
  await expect(page.locator('#engAccount')).toBeVisible();
  await expect(page.locator('a[href*="/settings/admin-suite/erp-export"]')).toBeVisible();
  await expect(page.locator('a[href*="/settings/admin-suite/oscal-ssp"]')).toBeVisible();
});

test('environment switcher and /setup wizard isolate sandbox vs live production', async ({ page }) => {
  await page.goto('/setup', { waitUntil: 'domcontentloaded' });
  await expect(page.locator('#envSelect')).toBeVisible();
  await expect(page.locator('#newEnvName')).toBeVisible();
  await expect(page.locator('#newEnvClass')).toBeVisible();
  await expect(page.locator('#wizSector')).toBeVisible();
  await expect(page.locator('#wizJourneyName')).toBeVisible();

  await Promise.all([
    page.waitForURL(url => url.pathname === '/setup'),
    page.selectOption('#envSelect', { label: 'Production Boundary (LIVE)' })
  ]);
  await expect(page.locator('header.uacrf-topbar')).toContainText('LIVE PRODUCTION');

  await page.goto('/settings/connections', { waitUntil: 'domcontentloaded' });
  await expect(page.locator('form[action*="/settings/connections/sample-scenario"]')).toHaveCount(0);
  await expect(page.locator('form[action*="/settings/connections/flush-sandbox"]')).toHaveCount(0);

  await Promise.all([
    page.waitForURL(url => url.pathname === '/settings/connections'),
    page.selectOption('#envSelect', { label: 'Nonproduction Lab (SANDBOX)' })
  ]);
  await expect(page.locator('header.uacrf-topbar')).toContainText('Nonproduction Lab');
});
