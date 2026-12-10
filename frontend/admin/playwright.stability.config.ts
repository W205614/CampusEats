import { defineConfig } from '@playwright/test';
import base from './playwright.config';

export default defineConfig({
  ...base,
  testDir: './acceptance',
  outputDir: '../../.local/stability-closeout/payment-browser-results',
  reporter: [
    ['list'],
    ['html', { outputFolder: '../../.local/stability-closeout/payment-browser-report', open: 'never' }],
  ],
  use: { ...base.use, timezoneId: 'UTC' },
});
