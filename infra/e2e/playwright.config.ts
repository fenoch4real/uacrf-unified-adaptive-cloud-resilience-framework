import { defineConfig } from '@playwright/test';

export default defineConfig({
  testDir: './tests',
  timeout: 30_000,
  expect: { timeout: 10_000 },
  fullyParallel: process.env.UACRF_LIVE_STACK !== 'true',
  workers: process.env.UACRF_LIVE_STACK === 'true' ? 1 : undefined,
  reporter: [['list'], ['junit', { outputFile: 'test-results/playwright-junit.xml' }]],
  use: {
    baseURL: process.env.UACRF_UX_URL || 'http://localhost:8080',
    trace: 'on-first-retry'
  }
});
