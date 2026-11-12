import type { Page } from '@playwright/test';
import { expect } from './fixtures';
import { adminAuth } from './emulators';

export interface Account {
  readonly uid: string;
  readonly email: string;
  readonly password: string;
}

let counter = 0;

/** Creates an Auth account with no `users` profile, as before the Android app's role step. */
export async function seedAccountWithoutProfile(password = 'password123'): Promise<Account> {
  const email = `no-profile-${Date.now()}-${++counter}@example.com`;
  const { uid } = await adminAuth().createUser({ email, password });
  return { uid, email, password };
}

/** Fills in and submits the sign-in form. The page must already be on /sign-in. */
export async function submitSignIn(page: Page, email: string, password: string): Promise<void> {
  await page.getByLabel('Adresse e-mail').fill(email);
  await page.getByLabel('Mot de passe').fill(password);
  await page.getByRole('button', { name: 'Se connecter' }).click();
}

/** Opens /sign-in and signs in as `account`. */
export async function signIn(page: Page, account: Pick<Account, 'email' | 'password'>): Promise<void> {
  await page.goto('/sign-in');
  await expect(page.getByRole('heading', { level: 1, name: 'Connexion' })).toBeVisible();
  await submitSignIn(page, account.email, account.password);
}
