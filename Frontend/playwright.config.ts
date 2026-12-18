import { defineConfig } from '@playwright/test';

const baseURL = process.env.QA_FRONTEND_URL || 'http://127.0.0.1:15173';
const port = new URL(baseURL).port;

export default defineConfig({
  testDir: './tests',
  timeout: 120_000,
  workers: 1,
  outputDir: process.env.QA_OUTPUT_DIR,
  use: { baseURL, channel: process.env.PLAYWRIGHT_CHANNEL || 'chromium' },
  webServer: {
    command: 'npm run dev -- --host 127.0.0.1 --port ' + port + ' --strictPort',
    url: baseURL,
  },
});
