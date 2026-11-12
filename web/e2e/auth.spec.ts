import type { Page } from '@playwright/test';
import { expect, test } from './support/fixtures';
import { seedAccountWithoutProfile, signIn, submitSignIn } from './support/auth';
import { seedUser } from './support/seed';

const NO_WEB_ACCESS =
  "Ce tableau de bord est réservé aux restaurateurs et à l'administrateur. Utilisez l'application Android.";

const signInHeading = (page: Page) =>
  page.getByRole('heading', { level: 1, name: 'Connexion' });

test('a signed-out visitor to any route lands on /sign-in', async ({ page }) => {
  for (const path of ['/', '/admin', '/admin/restaurants', '/merchant', '/merchant/visits', '/unknown']) {
    await page.goto(path);

    await expect(page, `from ${path}`).toHaveURL('/sign-in');
    await expect(signInHeading(page)).toBeVisible();
  }
});

test('a wrong password shows a French error message and stays on /sign-in', async ({ page }) => {
  const merchant = await seedUser('merchant');

  await signIn(page, { email: merchant.email, password: 'wrong-password' });

  await expect(page.getByRole('alert')).toHaveText('E-mail ou mot de passe incorrect. Vérifiez-les et réessayez.');
  await expect(page).toHaveURL('/sign-in');
  await expect(signInHeading(page)).toBeVisible();
});

test('an admin lands on /admin and cannot open /merchant', async ({ page }) => {
  const admin = await seedUser('admin');

  await signIn(page, admin);

  await expect(page).toHaveURL('/admin');
  await expect(page.getByRole('heading', { level: 1, name: 'Administration' })).toBeVisible();

  await page.goto('/merchant');

  await expect(page).toHaveURL('/admin');
  await expect(page.getByRole('heading', { level: 1, name: 'Administration' })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Espace restaurateur' })).toHaveCount(0);
});

test('a merchant lands on /merchant and cannot open /admin', async ({ page }) => {
  const merchant = await seedUser('merchant');

  await signIn(page, merchant);

  await expect(page).toHaveURL('/merchant');
  await expect(page.getByRole('heading', { level: 1, name: 'Espace restaurateur' })).toBeVisible();

  await page.goto('/admin');

  await expect(page).toHaveURL('/merchant');
  await expect(page.getByRole('heading', { level: 1, name: 'Espace restaurateur' })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Administration' })).toHaveCount(0);
});

test('a driver sees the Android app message and can sign out', async ({ page }) => {
  const driver = await seedUser('driver');

  await signIn(page, driver);

  await expect(page.getByText(NO_WEB_ACCESS)).toBeVisible();
  await expect(page).toHaveURL('/');
  await page.goto('/merchant');
  await expect(page.getByText(NO_WEB_ACCESS)).toBeVisible();

  await page.getByRole('button', { name: 'Se déconnecter' }).click();

  await expect(page).toHaveURL('/sign-in');
  await expect(signInHeading(page)).toBeVisible();
});

test('a signed-in user without a profile sees the Android app message and can sign out', async ({ page }) => {
  const account = await seedAccountWithoutProfile();

  await signIn(page, account);

  await expect(page.getByText(NO_WEB_ACCESS)).toBeVisible();
  await expect(page.getByText(account.email)).toBeVisible();
  await page.goto('/admin');
  await expect(page.getByText(NO_WEB_ACCESS)).toBeVisible();

  await page.getByRole('button', { name: 'Se déconnecter' }).click();

  await expect(page).toHaveURL('/sign-in');
  await expect(signInHeading(page)).toBeVisible();
});

test('sign-out returns to /sign-in and the next user does not see the previous one', async ({ page }) => {
  const admin = await seedUser('admin');
  const merchant = await seedUser('merchant');

  await signIn(page, admin);
  await expect(page.getByRole('heading', { level: 1, name: 'Administration' })).toBeVisible();
  await expect(page.getByText(admin.email)).toBeVisible();

  await page.getByRole('button', { name: 'Se déconnecter' }).click();

  await expect(page).toHaveURL('/sign-in');
  await expect(page.getByText(admin.email)).toHaveCount(0);
  await expect(page.getByLabel('Adresse e-mail')).toHaveValue('');
  await expect(page.getByLabel('Mot de passe')).toHaveValue('');
  // Still signed out after a reload: the session is gone, not only the page.
  await page.reload();
  await expect(signInHeading(page)).toBeVisible();
  await page.goto('/admin');
  await expect(page).toHaveURL('/sign-in');

  await submitSignIn(page, merchant.email, merchant.password);

  await expect(page).toHaveURL('/merchant');
  await expect(page.getByRole('heading', { level: 1, name: 'Espace restaurateur' })).toBeVisible();
  await expect(page.getByText(merchant.email)).toBeVisible();
  await expect(page.getByText(admin.email)).toHaveCount(0);
  await page.goto('/admin');
  await expect(page).toHaveURL('/merchant');
});
