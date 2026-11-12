import { expect, test } from './support/fixtures';
import { seedRestaurant, seedUser } from './support/seed';

test('the dashboard loads against the emulators', async ({ page }) => {
  const merchant = await seedUser('merchant');
  await seedRestaurant({ ownerUid: merchant.uid, validated: true });

  await page.goto('/');

  await expect(page).toHaveTitle('Driver Break dashboard');
  // Signed out, `/` leads to the sign-in page (see auth.spec.ts).
  await expect(page.getByRole('heading', { level: 1, name: 'Connexion' })).toBeVisible();
});
