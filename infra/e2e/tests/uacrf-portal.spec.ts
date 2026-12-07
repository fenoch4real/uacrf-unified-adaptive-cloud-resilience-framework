import { test, expect } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';

const LIVE_STACK = process.env.UACRF_LIVE_STACK === 'true';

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
  '/settings/billing',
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
  test.skip(!LIVE_STACK, 'Requires live EDGE01/S01 backend stack (set UACRF_LIVE_STACK=true)');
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

test('self-serve billing workflow supports plan change, metered invoice generation, sandbox checkout settlement, and ERP sync', async ({ page }) => {
  test.skip(!LIVE_STACK, 'Requires live EDGE01/S14 backend stack (set UACRF_LIVE_STACK=true)');
  const pageErrors: string[] = [];
  page.on('pageerror', err => pageErrors.push(err.message));

  await page.goto('/settings/billing', { waitUntil: 'domcontentloaded' });
  await expect(page.locator('#billSku')).toBeVisible();
  await expect(page.locator('#billEdition')).toBeVisible();
  await expect(page.locator('#billEmail')).toBeVisible();

  await page.selectOption('#billSku', 'SKU-EVIDENCE');
  await page.selectOption('#billEdition', 'ED-CUST-CLOUD');
  await page.fill('#billEmail', 'finance-e2e@uacrf.example');
  await Promise.all([
    page.waitForURL(url => url.pathname === '/settings/billing'),
    page.click('button:has-text("Save Plan & Entitlement")')
  ]);
  await expect(page.locator('h2:has-text("SKU-EVIDENCE")')).toBeVisible();

  await Promise.all([
    page.waitForURL(url => url.pathname === '/settings/billing'),
    page.click('button:has-text("Generate metered invoice")')
  ]);

  const payButton = page.locator('button:has-text("Pay / Checkout")').first();
  await expect(payButton).toBeVisible();
  await Promise.all([
    page.waitForURL(url => url.pathname === '/settings/billing' && url.searchParams.has('checkoutSession')),
    payButton.click()
  ]);

  await expect(page.locator('text=Sandbox Checkout Session Ready')).toBeVisible();
  await Promise.all([
    page.waitForURL(url => url.pathname === '/settings/billing'),
    page.click('button:has-text("Complete Sandbox Payment")')
  ]);
  await expect(page.locator('text=PAID').first()).toBeVisible();

  await Promise.all([
    page.waitForURL(url => url.pathname === '/settings/billing'),
    page.click('button:has-text("Push Unsynced Invoices to ERP Webhook")')
  ]);

  // Test saving both Test and Live Stripe credentials via Settings UI (masked hints only, never raw echoes)
  await expect(page.locator('#stripeMode')).toBeVisible();
  await expect(page.locator('#testApiKey')).toBeVisible();
  await expect(page.locator('#liveApiKey')).toBeVisible();
  await page.selectOption('#stripeMode', 'STRIPE_TEST');
  await page.fill('#testApiKey', 'sk_test_51E2eMockSecretKey9999');
  await page.fill('#testWebhookSecret', 'whsec_e2e_test_1234');
  await page.fill('#liveApiKey', 'sk_live_51E2eMockLiveKey8888');
  await page.fill('#liveWebhookSecret', 'whsec_e2e_live_5678');
  await Promise.all([
    page.waitForURL(url => url.pathname === '/settings/billing'),
    page.click('button:has-text("Save Stripe Gateway Keys")')
  ]);
  await expect(page.locator('text=Saved: sk_test_')).toBeVisible();
  await expect(page.locator('text=Saved: sk_live_')).toBeVisible();
  const pageHtml = await page.content();
  expect(pageHtml).not.toContain('sk_test_51E2eMockSecretKey9999');
  expect(pageHtml).not.toContain('sk_live_51E2eMockLiveKey8888');

  // Clear temporary test/live credentials and restore SANDBOX_SIMULATION for clean demo state
  await page.selectOption('#stripeMode', 'SANDBOX_SIMULATION');
  await page.check('#clearTestSecrets');
  await page.check('#clearLiveSecrets');
  await Promise.all([
    page.waitForURL(url => url.pathname === '/settings/billing'),
    page.click('button:has-text("Save Stripe Gateway Keys")')
  ]);
  await expect(page.locator('#stripeMode')).toHaveValue('SANDBOX_SIMULATION');

  // Restore baseline SKU-CONTROL entitlement for clean demo state
  await page.selectOption('#billSku', 'SKU-CONTROL');
  await page.fill('#billEmail', 'finance@company.com');
  await Promise.all([
    page.waitForURL(url => url.pathname === '/settings/billing'),
    page.click('button:has-text("Save Plan & Entitlement")')
  ]);
  expect(pageErrors).toEqual([]);
});

test('empty environments (/control, /assess, /dependencies) do not leak synthetic Checkout Service data', async ({ page }) => {
  test.skip(!LIVE_STACK, 'Requires live EDGE01/S01-S07 backend stack (set UACRF_LIVE_STACK=true)');
  await page.goto('/control', { waitUntil: 'domcontentloaded' });
  await Promise.all([
    page.waitForURL(url => url.pathname === '/control'),
    page.selectOption('#envSelect', { label: 'Production Boundary (LIVE)' })
  ]);
  await expect(page.locator('header.uacrf-topbar')).toContainText('LIVE PRODUCTION');
  await expect(page.locator('h1')).not.toContainText('Checkout service');
  await expect(page.locator('text=UNKNOWN · NOT EVALUATED')).toBeVisible();
  await expect(page.locator('text=No Control Evaluation in This Environment Yet')).toBeVisible();
  await expect(page.locator('text=81.6%')).toHaveCount(0);

  await page.goto('/assess', { waitUntil: 'domcontentloaded' });
  await expect(page.locator('main')).not.toContainText('Place Order');

  await page.goto('/dependencies', { waitUntil: 'domcontentloaded' });
  await expect(page.locator('main .uacrf-pill')).toContainText('LIVE PRODUCTION');

  await Promise.all([
    page.waitForURL(url => url.pathname === '/dependencies'),
    page.selectOption('#envSelect', { label: 'Nonproduction Lab (SANDBOX)' })
  ]);
});

test('commercial product enhancements (IaC packs, fleet matrix, invites, ChatOps & CI gate) render cleanly', async ({ page }) => {
  await page.goto('/control', { waitUntil: 'domcontentloaded' });
  if (LIVE_STACK) {
    await expect(page.locator('text=Multi-Service Fleet & Journey Portfolio Heatmap')).toBeVisible();
  } else {
    await expect(page.locator('h1')).toContainText('Control');
  }

  await page.goto('/settings/connections', { waitUntil: 'domcontentloaded' });
  if (LIVE_STACK) {
    await expect(page.locator('text=1-Click Read-Only Cloud Onboarding IaC Pack')).toBeVisible();
    await expect(page.locator('#packProviderSelect')).toBeVisible();
    await expect(page.locator('#iacSnippetBox')).toBeVisible();
  } else {
    await expect(page.locator('h1')).toContainText('Connection health');
  }

  await page.goto('/settings/access', { waitUntil: 'domcontentloaded' });
  await expect(page.locator('text=Invite teammate or external auditor')).toBeVisible();

  await page.goto('/settings/webhooks', { waitUntil: 'domcontentloaded' });
  await expect(page.locator('#whChannel')).toBeVisible();
  await expect(page.locator('#freezeProvider')).toBeVisible();
  await expect(page.locator('text=Shift-Left CI/CD & GitOps SPOF Gate')).toBeVisible();

  await page.goto('/services', { waitUntil: 'domcontentloaded' });
  await expect(page.locator('#promotion-inbox')).toBeVisible();
  await expect(page.locator('text=Discovered in Cloud — Promotion Inbox')).toBeVisible();
});
