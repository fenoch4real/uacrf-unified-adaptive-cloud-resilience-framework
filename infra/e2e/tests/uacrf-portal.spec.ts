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

  await expect(page.locator('#streamPolicyForm')).toBeVisible();
  await expect(page.locator('#createConnectionForm')).toBeVisible();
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
  await expect(page.locator('#webhookSubscribeForm')).toBeVisible();
  await expect(page.locator('#whChannel')).toBeVisible();
  await expect(page.locator('#whName')).toBeVisible();
  await expect(page.locator('#whUrl')).toBeVisible();

  await page.goto('/agents', { waitUntil: 'domcontentloaded' });
  await expect(page.locator('#agentRuntimePrincipalInput')).toBeVisible();

  await page.goto('/evidence', { waitUntil: 'domcontentloaded' });
  await expect(page.locator('#wormObjectKeyInput')).toBeVisible();

  await page.goto('/control/approvals', { waitUntil: 'domcontentloaded' });
  await expect(page.locator('#bgJustifInput')).toBeVisible();

  await page.goto('/experiments', { waitUntil: 'domcontentloaded' });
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

  await page.selectOption('#envSelect', { label: 'Production Boundary (LIVE)' });
  await expect(page.locator('header.uacrf-topbar')).toContainText('LIVE PRODUCTION');
  await expect(page.locator('button:has-text("Purge Sandbox")')).toHaveCount(0);

  await page.goto('/settings/connections', { waitUntil: 'domcontentloaded' });
  await expect(page.locator('button:has-text("Load SAMPLE_LOCAL Scenario")')).toHaveCount(0);
  await expect(page.locator('button:has-text("Purge Sandbox")')).toHaveCount(0);
  await expect(page.locator('button:has-text("Reset Sandbox Data")')).toHaveCount(0);

  await page.selectOption('#envSelect', { label: 'Nonproduction Lab (SANDBOX)' });
  await expect(page.locator('header.uacrf-topbar')).toContainText('SANDBOX');
});

test('self-serve billing workflow supports plan change, metered invoice generation, sandbox checkout settlement, and ERP sync', async ({ page }) => {
  test.skip(!LIVE_STACK, 'Requires live EDGE01 backend stack (set UACRF_LIVE_STACK=true)');
  const pageErrors: string[] = [];
  page.on('pageerror', err => pageErrors.push(err.message));

  await page.goto('/settings/billing', { waitUntil: 'domcontentloaded' });
  await expect(page.locator('#billSku')).toBeVisible();
  await expect(page.locator('#billEdition')).toBeVisible();
  await expect(page.locator('#billEmail')).toBeVisible();

  await page.selectOption('#billSku', 'SKU-EVIDENCE');
  await page.selectOption('#billEdition', 'ED-CUST-CLOUD');
  await page.fill('#billEmail', 'finance-e2e@uacrf.example');
  await page.click('button:has-text("Save Plan & Entitlement")');
  await expect(page.locator('[role="status"]')).toContainText('SKU-EVIDENCE');

  await page.click('button:has-text("Generate New Usage Invoice")');
  await expect(page.locator('[role="status"]')).toContainText('Generated invoice');

  const createCheckoutBtn = page.locator('button:has-text("Create Stripe Checkout")').first();
  if (await createCheckoutBtn.isVisible()) {
    await createCheckoutBtn.click();
    await expect(page.locator('[role="status"]')).toContainText('Checkout session created');
  }

  const markPaidBtn = page.locator('button:has-text("Mark Paid (Sandbox)")').first();
  if (await markPaidBtn.isVisible()) {
    await markPaidBtn.click();
    await expect(page.locator('[role="status"]')).toContainText('Invoice marked PAID.');
  }

  await page.click('button:has-text("Push Unsynced Invoices to ERP Webhook")');
  await expect(page.locator('[role="status"]')).toContainText('ERP sync');

  await expect(page.locator('#stripeMode')).toBeVisible();
  await page.selectOption('#stripeMode', 'STRIPE_TEST');
  await page.fill('#testApiKey', 'sk_test_51E2eMockSecretKey9999');
  await page.fill('#testWebhookSecret', 'whsec_e2e_test_1234');
  await page.fill('#liveApiKey', 'sk_live_51E2eMockLiveKey8888');
  await page.fill('#liveWebhookSecret', 'whsec_e2e_live_5678');
  await page.click('button:has-text("Save Stripe Gateway Keys")');
  await expect(page.locator('[role="status"]')).toContainText('Stripe gateway configuration saved');
  await expect(page.locator('text=Saved: sk_test_')).toBeVisible();
  await expect(page.locator('text=Saved: sk_live_')).toBeVisible();
  const pageHtml = await page.content();
  expect(pageHtml).not.toContain('sk_test_51E2eMockSecretKey9999');
  expect(pageHtml).not.toContain('sk_live_51E2eMockLiveKey8888');

  await page.selectOption('#stripeMode', 'SANDBOX_SIMULATION');
  await page.check('#clearTestSecrets');
  await page.check('#clearLiveSecrets');
  await page.click('button:has-text("Save Stripe Gateway Keys")');
  await expect(page.locator('#stripeMode')).toHaveValue('SANDBOX_SIMULATION');

  await page.selectOption('#billSku', 'SKU-CONTROL');
  await page.fill('#billEmail', 'finance@company.com');
  await page.click('button:has-text("Save Plan & Entitlement")');
  expect(pageErrors).toEqual([]);
});

test('empty environments (/control, /assess, /dependencies) do not leak synthetic Checkout Service data', async ({ page }) => {
  test.skip(!LIVE_STACK, 'Requires live EDGE01 backend stack (set UACRF_LIVE_STACK=true)');
  await page.goto('/control', { waitUntil: 'domcontentloaded' });
  await page.selectOption('#envSelect', { label: 'Production Boundary (LIVE)' });
  await expect(page.locator('header.uacrf-topbar')).toContainText('LIVE PRODUCTION');
  await expect(page.locator('h1')).not.toContainText('Checkout service');
  await expect(page.getByText('UNKNOWN · NOT EVALUATED', { exact: true })).toBeVisible();
  await expect(page.getByText('No Control Evaluation in This Environment Yet').first()).toBeVisible();
  await expect(page.locator('text=81.6%')).toHaveCount(0);

  await page.goto('/assess', { waitUntil: 'domcontentloaded' });
  await expect(page.locator('main')).not.toContainText('Place Order');

  await page.goto('/dependencies', { waitUntil: 'domcontentloaded' });
  await expect(page.locator('header.uacrf-topbar')).toContainText('LIVE PRODUCTION');

  await page.selectOption('#envSelect', { label: 'Nonproduction Lab (SANDBOX)' });
});

test('commercial product enhancements (IaC packs, fleet matrix, invites, ChatOps & CI gate) render cleanly', async ({ page }) => {
  await page.goto('/control', { waitUntil: 'domcontentloaded' });
  await expect(page.locator('text=Multi-Service Fleet & Journey Portfolio Heatmap')).toBeVisible();

  await page.goto('/settings/connections', { waitUntil: 'domcontentloaded' });
  await expect(page.locator('text=1-Click Read-Only Cloud Onboarding IaC Pack')).toBeVisible();
  await expect(page.locator('#packProviderSelect')).toBeVisible();
  await expect(page.locator('#iacSnippetBox')).toBeVisible();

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

test('customer journey steps, capabilities, impact review, rollup & RACI engagement lifecycle work end-to-end', async ({ page }) => {
  test.skip(!LIVE_STACK, 'Requires live EDGE01 backend stack (set UACRF_LIVE_STACK=true)');
  const pageErrors: string[] = [];
  page.on('pageerror', err => pageErrors.push(err.message));

  await page.goto('/setup', { waitUntil: 'domcontentloaded' });
  const sb = `JourneyE2E ${Date.now()}`;
  await page.fill('#newEnvName', sb);
  await page.selectOption('#newEnvClass', 'DEV');
  await page.click('button:has-text("Create & Switch Workspace")');
  await expect(page.locator('[role="status"]')).toContainText(sb);

  // Step 3 creates service + journey and auto-links capability + initial step (also assert placeholder hints instead of prefilled defaults)
  await expect(page.locator('#wizSvcName')).toHaveValue('');
  await expect(page.locator('#wizJourneyName')).toHaveValue('');
  await page.fill('#wizSvcName', 'payments-gateway');
  await page.fill('#wizJourneyName', 'Instant Settlement');
  await page.click('button:has-text("Register Baseline Service & Journey")');
  await expect(page.locator('[role="status"]')).toContainText('Registered service');

  // Inspect JourneyDetailPage: add a second step + author Impact Profile + submit
  await page.goto('/journeys', { waitUntil: 'domcontentloaded' });
  await expect(page.locator('text=Instant Settlement')).toBeVisible();
  await page.click('a:has-text("Instant Settlement")');
  await expect(page.locator('#jrnStepName')).toBeVisible();
  await page.fill('#jrnStepName', 'Settle Clearing Batch');
  await page.fill('#jrnStepCond', 'HTTP 200 & Ledger Commit < 800ms');
  await page.click('button:has-text("Add Step")');
  await expect(page.locator('[role="status"]')).toContainText('Added step');

  await page.fill('#impUnavailableInput', 'Revenue transaction halt and regulatory exposure');
  await page.fill('#impPopulationInput', 'All active retail / commercial customers');
  await page.fill('#impToleranceInput', '250000');
  await page.fill('input[aria-label="Impact Rationale"]', 'Owner-assessed revenue & SLA impact baseline');
  await page.click('button:has-text("Save Impact Profile Draft")');
  await expect(page.locator('[role="status"]')).toContainText('Impact Profile draft');
  await page.click('button:has-text("Submit for Two-Person Review")');
  await expect(page.locator('[role="status"]')).toContainText('submitted for independent two-person review');

  // Check ControlPage Customer Journey Business Exposure Rollup + AssessPage journey selector
  await page.goto('/control', { waitUntil: 'domcontentloaded' });
  await expect(page.locator('text=Customer Journey Business Exposure Rollup')).toBeVisible();
  await expect(page.locator('text=250000 USD_PER_HOUR')).toBeVisible();

  await page.goto('/assess', { waitUntil: 'domcontentloaded' });
  await expect(page.locator('#assessJourneySelect')).toBeVisible();

  // Save full Commercial Engagement + 6-Role RACI & advance stage on AdminSuitePage
  await page.goto('/settings/admin-suite', { waitUntil: 'domcontentloaded' });
  await page.fill('#engAccount', 'Northbridge Clearing Corp');
  await page.fill('#engSegment', 'Financial Services · EU DORA');
  await page.fill('#engJourney', 'Instant Settlement');
  await page.fill('#engBuyer', 'Claire Vance (VP Resilience)');
  await page.fill('#engChampion', 'Marcus Silva (Principal SRE)');
  await page.fill('#engProblem', 'Eliminate multi-cloud shared SPOFs and automate DORA audit proof');
  await page.fill('#engArr', '95000');
  await page.fill('#raciApproval', 'S10 Two-Person Approver');
  await page.fill('#raciDependency', 'S02/S06 Graph Steward');
  await page.fill('#raciAccess', 'S01 Security Admin');
  await page.fill('#raciEvidence', 'S04 WORM Evidence Lead');
  await page.fill('#raciValidation', 'S07 Independent Reviewer');
  await page.click('button:has-text("Save Engagement & 6-Role RACI")');
  await expect(page.locator('[role="status"]')).toContainText('Saved commercial engagement & 6-role RACI');
  await page.click('button:has-text("Advance → Onboarding")');
  await expect(page.locator('[role="status"]')).toContainText('Engagement advanced to ONBOARDING');

  expect(pageErrors).toEqual([]);
});

test('recovery HITL confirm-manual, advisory coordinated run, invite, freeze, experiments & /guide mobile work cleanly', async ({ page, browser }) => {
  test.skip(!LIVE_STACK, 'Requires live EDGE01 backend stack (set UACRF_LIVE_STACK=true)');
  test.setTimeout(60_000);
  const pageErrors: string[] = [];
  const server500s: string[] = [];
  page.on('pageerror', err => pageErrors.push(err.message));
  page.on('response', res => {
    if (res.status() >= 500) server500s.push(`${res.status()} ${res.url()}`);
  });

  // 1. Agents: register AI agent & bind to a Customer Journey
  await page.goto('/setup', { waitUntil: 'domcontentloaded' });
  const envLabel = `ReviewE2E ${Date.now()}`;
  await page.fill('#newEnvName', envLabel);
  await page.selectOption('#newEnvClass', 'DEV');
  await page.click('button:has-text("Create & Switch Workspace")');
  await expect(page.locator('[role="status"]')).toContainText(envLabel);
  await page.fill('#wizSvcName', 'payments-gateway');
  await page.fill('#wizJourneyName', 'Instant Settlement');
  await page.click('button:has-text("Register Baseline Service & Journey")');
  await expect(page.locator('[role="status"]')).toContainText('Registered service');

  await page.goto('/agents', { waitUntil: 'domcontentloaded' });
  await page.fill('#agentNameInput', 'fraud-triage-agent');
  await page.click('button:has-text("Register AI Workload")');
  await expect(page.locator('[role="status"]')).toContainText('Registered AI workload');
  await expect(page.locator('button:has-text("Bind")')).toBeVisible();
  await page.click('button:has-text("Bind")');
  await expect(page.locator('[role="status"]')).toContainText('Linked AI agent');

  // 2. Control -> Breach evaluation -> Mint JWS Auth -> Recover Dispatch & HITL confirm-manual
  await page.goto('/control', { waitUntil: 'domcontentloaded' });
  await expect(page.locator('#evalService')).not.toHaveValue('');
  await page.fill('#sliValue', '92.0');
  await page.fill('#telemetryAge', '20');
  await page.click('button:has-text("Evaluate Control State")');
  await expect(page.locator('[role="status"]')).toContainText('Evaluated');
  if (await page.locator('button:has-text("Mint JWS Auth")').count() > 0) {
    // Switch actor if needed for two-person rule, or mint directly in SANDBOX if preauthorized
    await page.click('button:has-text("Mint JWS Auth")');
  }

  await page.goto('/recover', { waitUntil: 'domcontentloaded' });
  if (await page.locator('button:has-text("Dispatch Durable Recovery Workflow")').count() > 0) {
    await page.click('button:has-text("Dispatch Durable Recovery Workflow")');
    await expect(page.locator('[role="status"]')).toContainText('Triggered S11 recovery workflow');
    await expect(page.locator('button:has-text("Confirm & Verify Against S05 Health")')).toBeVisible();
    await page.click('button:has-text("Confirm & Verify Against S05 Health")');
    await expect(page.locator('[role="status"]')).toContainText('CONFIRMED_VERIFIED');
  }
  await page.click('button:has-text("Engage Global Kill Switch")');
  await page.click('[role="dialog"] button:has-text("Engage Kill Switch")');
  await expect(page.locator('[role="status"]')).toContainText('GLOBAL KILL SWITCH ENGAGED');
  await page.click('button:has-text("Clear Kill Switch")');
  await page.click('[role="dialog"] button:has-text("Clear Kill Switch")');
  await expect(page.locator('[role="status"]')).toContainText('Kill switch cleared');

  // 3. Advisory P7 coordinated run, Models toggle, Experiments, Access invite, Webhooks Freeze
  await page.goto('/advisory', { waitUntil: 'networkidle' });
  const enableAdvBtn = page.locator('button:has-text("Enable AI Advisory")');
  if (await enableAdvBtn.isVisible()) {
    await enableAdvBtn.click();
    await expect(page.locator('[role="status"]')).toContainText('AI Advisory enabled');
  } else {
    await expect(page.locator('button:has-text("Disable AI Advisory")')).toBeVisible();
  }
  await page.fill('#advContextRef', 'urn:uacrf:service:payments-gateway');
  await page.fill('#advPromptGoal', 'Validate failover independence across payment KMS keys');
  await page.click('button:has-text("Generate Grounded Hypotheses")');
  await expect(page.locator('[role="status"]')).toContainText('Coordinated P7 advisory run completed');

  await page.goto('/models', { waitUntil: 'domcontentloaded' });
  await page.click('button:has-text("Tenant Training:")');
  await expect(page.locator('[role="status"]')).toContainText('ML training policy updated');

  await page.goto('/experiments', { waitUntil: 'domcontentloaded' });
  await page.fill('#expName', 'Multi-AZ DB Connection Pool Exhaustion Drill');
  await page.fill('#expTargetSvc', 'urn:uacrf:service:payments-gateway');
  await page.click('button:has-text("Record Chaos Experiment")');
  await expect(page.locator('[role="status"]')).toContainText('Chaos experiment');

  await page.goto('/settings/access', { waitUntil: 'domcontentloaded' });
  await page.fill('#inviteNameInput', 'External CPA Reviewer');
  await page.fill('#inviteEmailInput', 'cpa@audit.example');
  await page.click('button:has-text("Send Scoped Invitation")');
  await expect(page.locator('[role="status"]')).toContainText('Invitation issued');

  await page.goto('/settings/webhooks', { waitUntil: 'domcontentloaded' });
  await page.click('button:has-text("Engage Freeze")');
  await expect(page.locator('[role="status"]')).toContainText('change freeze');
  await page.fill('#whName', 'SRE Slack Alerts');
  await page.selectOption('#whChannel', 'SLACK_BLOCKS');
  await page.fill('#whUrl', 'https://hooks.slack.com/services/T000/B000/E2ETEST');
  await page.click('button:has-text("Subscribe Webhook")');
  await expect(page.locator('[role="status"]')).toContainText('Subscribed SLACK_BLOCKS webhook');
  await page.click('button:has-text("Test")');
  await expect(page.locator('[role="status"]')).toContainText('webhook');

  // Verify Break-Glass step-up MFA gate + resolution on /control/approvals
  await page.goto('/control/approvals', { waitUntil: 'domcontentloaded' });
  await page.fill('#bgJustifInput', 'Emergency gateway bypass test');
  await page.click('button:has-text("Issue Break-Glass JWS")');
  await expect(page.locator('[role="status"]')).toContainText('MFA');
  await page.check('#bgMfaChk');
  await page.click('button:has-text("Issue Break-Glass JWS")');
  await expect(page.locator('[role="status"]')).toContainText('Break-glass JWS issued');

  // Verify SLO Objective Import Conflict preview & resolution on /control
  await page.goto('/control', { waitUntil: 'domcontentloaded' });
  await page.fill('#impSliInput', 'checkout_availability_pct');
  await page.fill('#impLocalInput', '99.95');
  await page.fill('#impIncomingInput', '99.50');
  await page.click('button:has-text("Preview SLO Import Conflict")');
  await expect(page.locator('[role="status"]')).toContainText('Objective import previewed');
  await page.locator('button:has-text("Keep Stricter")').first().click();
  await expect(page.locator('[role="status"]')).toContainText('Resolved objective conflict');

  // Verify Evidence WORM Blob Verifier on /evidence
  await page.goto('/evidence', { waitUntil: 'domcontentloaded' });
  await page.fill('#wormObjectKeyInput', 'worm://11111111-1111-4111-8111-111111111111/evidence/e2e-check.json');
  await page.click('button:has-text("Verify WORM Blob")');
  await expect(page.locator('pre').first()).toContainText('worm://');

  // 4. Verify Website /guide mobile (390px) has zero horizontal overflow when reachable
  const websiteBase = process.env.UACRF_WEBSITE_URL || 'http://127.0.0.1:3000';
  let websiteUp = false;
  try {
    const r = await fetch(`${websiteBase}/guide`, { signal: AbortSignal.timeout(2500) });
    websiteUp = r.ok;
  } catch {
    // Website server not started alongside standalone control-plane E2E
  }
  if (websiteUp) {
    const mobileCtx = await browser.newContext({ viewport: { width: 390, height: 844 } });
    const mPage = await mobileCtx.newPage();
    await mPage.goto(`${websiteBase}/guide`, { waitUntil: 'domcontentloaded' });
    await mPage.waitForTimeout(400);
    const guideOverflow = await mPage.evaluate(() => document.documentElement.scrollWidth > window.innerWidth + 4);
    expect(guideOverflow).toBeFalsy();
    await mobileCtx.close();
  }

  expect(server500s).toEqual([]);
  expect(pageErrors).toEqual([]);
});
