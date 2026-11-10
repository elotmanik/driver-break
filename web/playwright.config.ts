import { defineConfig, devices } from '@playwright/test';

const port = 5173;

/**
 * Run with `npm run e2e`, which starts the Auth and Firestore emulators first.
 * The tests share the emulators, so they run one at a time.
 */
export default defineConfig({
  testDir: './e2e',
  // Only specs: e2e/support/*.test.ts are Vitest unit tests of the helpers.
  testMatch: '**/*.spec.ts',
  fullyParallel: false,
  workers: 1,
  forbidOnly: !!process.env.CI,
  retries: 0,
  reporter: process.env.CI ? [['list'], ['html', { open: 'never' }]] : 'list',
  use: {
    baseURL: `http://127.0.0.1:${port}`,
    trace: 'retain-on-failure',
  },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'] } }],
  webServer: {
    command: `npx vite --host 127.0.0.1 --port ${port} --strictPort`,
    url: `http://127.0.0.1:${port}`,
    // A server already on the port may not be in emulator mode, so never reuse one.
    reuseExistingServer: false,
    env: { VITE_USE_FIREBASE_EMULATOR: 'true' },
  },
});
