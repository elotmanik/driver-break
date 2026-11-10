import { test as base, expect } from '@playwright/test';
import { clearEmulators, closeAdminApp } from './emulators';

/**
 * Playwright `test` for every E2E spec: each test starts with empty Auth and
 * Firestore emulators, and fails on an uncaught error in the page.
 */
export const test = base.extend<{ cleanEmulators: void; pageErrors: Error[] }, { adminCleanup: void }>({
  cleanEmulators: [
    async ({}, use) => {
      await clearEmulators();
      await use();
    },
    { auto: true },
  ],
  pageErrors: [
    async ({ page }, use) => {
      const errors: Error[] = [];
      page.on('pageerror', (error) => errors.push(error));
      await use(errors);
      expect(errors, 'uncaught errors in the page').toEqual([]);
    },
    { auto: true },
  ],
  adminCleanup: [
    async ({}, use) => {
      await use();
      await closeAdminApp();
    },
    { auto: true, scope: 'worker' },
  ],
});

export { expect };
