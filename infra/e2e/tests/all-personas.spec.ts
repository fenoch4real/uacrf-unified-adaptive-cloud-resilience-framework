import { expect, test } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';

const LIVE_STACK = process.env.UACRF_LIVE_STACK === 'true';

test.describe('All-Persona End-to-End & WCAG 2.2 AA Audit', () => {
  test('Persona 1 (Executive Buyer): uacrf-website :3000 flows cleanly without hardcoded PINs or Axe defects', async ({ page }) => {
    const websiteBase = process.env.UACRF_WEBSITE_URL || 'http://localhost:3000';
    let websiteUp = false;
    if (LIVE_STACK) {
      try {
        const res = await fetch(`${websiteBase}/`, { signal: AbortSignal.timeout(2000) });
        websiteUp = res.ok;
      } catch {
        websiteUp = false;
      }
    }
    test.skip(!websiteUp, `Requires running uacrf-website at ${websiteBase}`);
    const pageErrors: string[] = [];
    page.on('pageerror', err => pageErrors.push(err.message));

    for (const path of ['/', '/platform', '/trust', '/guide', '/request', '/track']) {
      await page.goto(`${websiteBase}${path}`, { waitUntil: 'domcontentloaded' });
      const h1 = page.locator('h1').first();
      await expect(h1).toBeVisible();

      const axe = await new AxeBuilder({ page })
        .withTags(['wcag2a', 'wcag2aa', 'wcag22aa'])
        .analyze();
      const severe = axe.violations.filter(v => v.impact === 'critical' || v.impact === 'serious');
      expect(severe, `Axe WCAG violations on ${path}: ${JSON.stringify(severe)}`).toEqual([]);
    }

    // Security check: /track must never pre-populate hardcoded PIN in input field by default
    await page.goto('http://localhost:3000/track', { waitUntil: 'domcontentloaded' });
    const pinInput = page.locator('input[type="password"]');
    await expect(pinInput).toHaveValue('');
    expect(pageErrors).toEqual([]);
  });

  test('Persona 2 (Platform Admin): Setup Wizard, Prometheus/PagerDuty/Traversal ingest, IaC Pack & CI SPOF Gate', async ({ page }) => {
    test.skip(!LIVE_STACK, 'Requires live UACRF stack at http://localhost:8080');
    const pageErrors: string[] = [];
    page.on('pageerror', err => pageErrors.push(err.message));

    await page.goto('/settings/connections', { waitUntil: 'domcontentloaded' });
    await expect(page.locator('#packProviderSelect')).toBeVisible();
    await page.selectOption('#packProviderSelect', 'GCP');
    await expect(page.locator('#iacSnippetBox')).toContainText('google_service_account');

    // Day-1 Prometheus SLI import via CSRF-hardened React BFF
    await page.fill('#promServiceInput', 'urn:uacrf:svc:checkout');
    await page.fill('#promAvailInput', '99.2');
    await page.fill('#promErrInput', '2.1');
    await page.fill('#promAgeInput', '25');
    await page.click('button:has-text("Ingest Prometheus SLI Batch")');
    await expect(page.locator('[role="status"]')).toContainText('Prometheus SLI imported');

    // Day-1 PagerDuty & Traversal AI-SRE webhook simulations
    await page.fill('#pdTitleInput', 'Elevated 502s across us-east-1 payment gateway');
    await page.click('button:has-text("Test PagerDuty Webhook")');
    await expect(page.locator('[role="status"]')).toContainText('PAGERDUTY');

    await page.click('button:has-text("Test Traversal AI-SRE Triage")');
    await expect(page.locator('[role="status"]')).toContainText('TRAVERSAL');

    // Verify Shift-Left CI Gate evaluates shared KMS trap in /settings/webhooks
    await page.goto('/settings/webhooks', { waitUntil: 'domcontentloaded' });
    await expect(page.locator('h2:has-text("Shift-Left CI/CD & GitOps SPOF Gate")')).toBeVisible();
    await page.fill('#ciServiceInput', 'urn:uacrf:svc:checkout');
    await page.click('button:has-text("Evaluate PR / Terraform Release Gate")');
    await expect(page.locator('pre')).toContainText('decision');

    // Verify React Flow dependency topology renders
    await page.goto('/dependencies', { waitUntil: 'domcontentloaded' });
    await expect(page.locator('.react-flow')).toBeVisible();
    expect(pageErrors).toEqual([]);
  });

  test('Persona 3 & 4 (SRE Operator & Security Approver): Control SLI evaluation, Two-Person Rule & Production Isolation', async ({ page }) => {
    test.skip(!LIVE_STACK, 'Requires live UACRF stack at http://localhost:8080');
    const pageErrors: string[] = [];
    page.on('pageerror', err => pageErrors.push(err.message));

    // Confirm Nonproduction Sandbox vs Live Production isolation
    await page.goto('/control', { waitUntil: 'domcontentloaded' });
    await expect(page.locator('#envSelect option', { hasText: 'Nonproduction Lab (SANDBOX)' })).toHaveCount(1);
    await page.selectOption('#envSelect', { label: 'Nonproduction Lab (SANDBOX)' });
    await expect(page.locator('header.uacrf-topbar')).toContainText('SANDBOX');

    // Evaluate degraded SLI sample in sandbox
    await page.fill('#evalService', 'urn:uacrf:service:payments-gateway');
    await page.fill('#sliValue', '92.0');
    await page.fill('#telemetryAge', '20');
    await page.click('button:has-text("Evaluate Control State")');
    await expect(page.locator('[role="status"]')).toContainText('Evaluated');

    // Switch to Production Boundary (LIVE) -> verify clean UNKNOWN state (Zero-Assumption)
    await page.selectOption('#envSelect', { label: 'Production Boundary (LIVE)' });
    await expect(page.locator('header.uacrf-topbar')).toContainText('LIVE PRODUCTION');
    await expect(page.locator('text=No Control Evaluation in This Environment Yet')).toBeVisible();

    // Switch back to Nonproduction Lab cleanly
    await page.selectOption('#envSelect', { label: 'Nonproduction Lab (SANDBOX)' });
    await expect(page.locator('header.uacrf-topbar')).toContainText('SANDBOX');

    // Check Two-Person Rule in Approvals & Recovery Kill Switch
    await page.goto('/control/approvals', { waitUntil: 'domcontentloaded' });
    await expect(page.locator('h1')).toContainText('Two-Person Approval Inbox');
    await expect(page.locator('aside.uacrf-sidebar nav a[aria-current="page"]')).toHaveCount(1);
    await expect(page.locator('aside.uacrf-sidebar nav a[aria-current="page"]')).toContainText('Approval Inbox');

    // Verify Essential (11) tab remains clickable even when viewing an AI / Testing / Audit route
    await page.goto('/agents', { waitUntil: 'domcontentloaded' });
    await expect(page.locator('aside.uacrf-sidebar nav a')).toHaveCount(22);
    await page.getByRole('button', { name: 'Essential (11)' }).click();
    await expect(page.locator('aside.uacrf-sidebar nav a')).toHaveCount(11);
    await page.getByRole('button', { name: 'All Tools (22)' }).click();
    await expect(page.locator('aside.uacrf-sidebar nav a')).toHaveCount(22);

    await page.goto('/recover', { waitUntil: 'domcontentloaded' });
    await expect(page.locator('button:has-text("DRY_RUN_SIMULATED")')).toBeVisible();
    await expect(page.locator('button:has-text("Engage Global Kill Switch")')).toBeVisible();
    expect(pageErrors).toEqual([]);
  });

  test('Persona 5 (External Auditor): Assessments, Evidence WORM, Assurance Room & OSCAL/ERP Exports', async ({ page, request }) => {
    test.skip(!LIVE_STACK, 'Requires live UACRF stack at http://localhost:8080');

    await page.goto('/assurance', { waitUntil: 'domcontentloaded' });
    await page.fill('#assureOrgInput', 'Q4 External DORA Audit Firm');
    await page.fill('#assureEmailInput', 'auditor@external-firm.example');
    await page.click('button:has-text("Provision Assurance Room")');
    await expect(page.locator('[role="status"]')).toContainText('Assurance room');

    // Verify Auditor downloadable exports
    const erpRes = await request.get('/settings/admin-suite/erp-export');
    expect(erpRes.status()).toBe(200);
    expect(await erpRes.text()).toContain('account_name');

    const oscalRes = await request.get('/settings/admin-suite/oscal-ssp');
    expect(oscalRes.status()).toBe(200);
    const oscalJson = await oscalRes.json();
    expect(JSON.stringify(oscalJson)).toContain('1.1.2');
  });

  test('Persona 6 (Sandbox Samples, Purge & Clean Live Cloud Flow): Multi-sample switching, workspace purge, and streamlined menu', async ({ page }) => {
    test.skip(!LIVE_STACK, 'Requires live UACRF stack at http://localhost:8080');
    test.setTimeout(60_000);
    const pageErrors: string[] = [];
    page.on('pageerror', err => pageErrors.push(err.message));

    await page.goto('/setup', { waitUntil: 'domcontentloaded' });
    const navCount = await page.locator('aside.uacrf-sidebar nav a').count();
    expect(navCount).toBeLessThanOrEqual(21);

    // UACRF Setup must stay clean: zero sample selectors or inline Terraform test controls
    await expect(page.locator('#sampleAppSelect')).toHaveCount(0);
    await expect(page.locator('#applyCustomTopoBtn')).toHaveCount(0);
    await expect(page.locator('a:has-text("Open Chaos Sandbox (:8490)")')).toBeVisible();

    // UACRF Experiments must stay clean: no inline fault tuner, only external Chaos Sandbox link in non-prod
    await page.goto('/experiments', { waitUntil: 'domcontentloaded' });
    await expect(page.locator('button:has-text("Inject DB Degradation")')).toHaveCount(0);
    await expect(page.locator('a:has-text("Open Chaos Sandbox (:8490)")')).toBeVisible();

    // Create an isolated Sandbox workspace via Step 1 so parallel workers on Nonproduction Lab are never disrupted
    await page.goto('/setup', { waitUntil: 'domcontentloaded' });
    const sbName = `Sample Sandbox ${Date.now()}`;
    await page.fill('#newEnvName', sbName);
    await page.selectOption('#newEnvClass', 'DEV');
    await page.click('button:has-text("Create & Switch Workspace")');
    await expect(page.locator('[role="status"]')).toContainText(sbName);
    await expect(page.locator('header.uacrf-topbar')).toContainText('SANDBOX');

    // Read the external Chaos Sandbox link bound to this isolated Sandbox workspace
    const chaosHref = await page.locator('a:has-text("Open Chaos Sandbox (:8490)")').getAttribute('href');
    expect(chaosHref).toBeTruthy();
    expect(chaosHref).toContain('8490');
    expect(chaosHref).toContain('mode=live');

    // Open Chaos Sandbox (:8490) and load Full 4-Cloud Terraform Complex Lab -> pushes directly to UACRF
    await page.goto(chaosHref!, { waitUntil: 'domcontentloaded' });
    await expect(page.locator('#tfGrid')).toBeVisible();
    await expect(page.locator('#applyCustomTopoBtn')).toBeVisible();
    await page.locator('[data-profile="tf-lab-all"]').click();
    await expect(page.locator('#provisionBanner')).toContainText('Terraform 4-Cloud Complex Lab', { timeout: 25_000 });
    await expect(page.locator('#provisionBanner')).toContainText('19 graph nodes', { timeout: 25_000 });

    // Confirm Dependency Graph in UACRF fits all 19 nodes cleanly within the canvas without clipping
    await page.goto('/dependencies', { waitUntil: 'networkidle' });
    await expect(page.locator('.react-flow__node')).toHaveCount(19, { timeout: 15_000 });
    await page.waitForTimeout(350);
    const graphBox = await page.locator('.react-flow').boundingBox();
    const nodeBoxes = await page.locator('.react-flow__node').evaluateAll((els) =>
      els.map((el) => {
        const r = el.getBoundingClientRect();
        return { top: r.top, bottom: r.bottom, left: r.left, right: r.right };
      }),
    );
    expect(graphBox).not.toBeNull();
    for (const nb of nodeBoxes) {
      expect(nb.top).toBeGreaterThanOrEqual((graphBox?.y ?? 0) - 4);
      expect(nb.bottom).toBeLessThanOrEqual((graphBox?.y ?? 0) + (graphBox?.height ?? 0) + 4);
      expect(nb.left).toBeGreaterThanOrEqual((graphBox?.x ?? 0) - 4);
      expect(nb.right).toBeLessThanOrEqual((graphBox?.x ?? 0) + (graphBox?.width ?? 0) + 4);
    }

    // Customize Terraform & SPOF settings in Chaos Sandbox (:8490) -> verify P5 & Control effects in UACRF
    await page.goto(chaosHref!, { waitUntil: 'domcontentloaded' });
    await expect(page.locator('#applyCustomTopoBtn')).toBeVisible();
    await page.click('#applyCustomTopoBtn');
    await expect(page.locator('#provisionBanner')).toContainText('NOT_INDEPENDENT', { timeout: 25_000 });
    await page.uncheck('#cfgSharedKms');
    await page.uncheck('#cfgSharedIdp');
    await page.uncheck('#cfgSharedDns');
    await page.fill('#cfgInitialSli', '84.0');
    await page.click('#applyCustomTopoBtn');
    await expect(page.locator('#provisionBanner')).toContainText(/INDEPENDENT|CERTIFIED/, { timeout: 25_000 });
    await expect(page.locator('#provisionBanner')).toContainText(/Control=(CRITICAL|ELEVATED)/, { timeout: 25_000 });

    await page.goto('/control', { waitUntil: 'domcontentloaded' });
    await expect(page.getByRole('button', { name: /CRITICAL|ELEVATED/i }).first()).toBeVisible({ timeout: 15_000 });
    await page.goto('/assess', { waitUntil: 'domcontentloaded' });
    await expect(page.getByText(/^Certified$/i).first()).toBeVisible({ timeout: 15_000 });

    // Purge Sandbox cleanly wipes services, journeys, and graph edges
    await page.goto('/setup', { waitUntil: 'domcontentloaded' });
    await page.click('button:has-text("Purge Sandbox")');
    await page.locator('[role="dialog"] button:has-text("Purge Sandbox")').click();
    await expect(page.locator('[role="status"]')).toContainText('Workspace purged for fresh setup');

    // Create isolated Live Cloud workspace via Step 1 and verify Steps 2-4 succeed hitch-free with sandbox links hidden
    const liveName = `Live Cloud ${Date.now()}`;
    await page.fill('#newEnvName', liveName);
    await page.selectOption('#newEnvClass', 'PRODUCTION');
    await page.click('button:has-text("Create & Switch Workspace")');
    await expect(page.locator('header.uacrf-topbar')).toContainText('LIVE PRODUCTION');
    await expect(page.locator('#sampleAppSelect')).toHaveCount(0);
    await expect(page.locator('a:has-text("Open Chaos Sandbox (:8490)")')).toHaveCount(0);
    await expect(page.locator('button:has-text("Purge Sandbox")')).toHaveCount(0);

    await page.fill('#wizConnName', 'AWS Prod Read-Only');
    await page.fill('#wizExtAcct', '123456789012');
    await page.click('button:has-text("Connect Read-Only Feed")');
    await expect(page.locator('[role="status"]')).toContainText('Connected AWS read-only source');

    await page.fill('#wizSvcName', 'payments-gateway');
    await page.fill('#wizJourneyName', 'Instant Settlement');
    await page.click('button:has-text("Register Baseline Service & Journey")');
    await expect(page.locator('[role="status"]')).toContainText('Registered service');

    await page.fill('#wizAssessScenario', 'us-east-1 Control-Plane Loss');
    await page.click('button:has-text("Execute Signed P1 Assessment")');
    await expect(page.locator('[role="status"]')).toContainText('9-domain failover path proof');
    expect(pageErrors).toEqual([]);
  });
});
