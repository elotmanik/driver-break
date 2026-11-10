import { expect, test } from './support/fixtures';
import { seedRestaurant, seedUser } from './support/seed';

test('the home page loads against the emulators', async ({ page }) => {
  const merchant = await seedUser('merchant');
  await seedRestaurant({ ownerUid: merchant.uid, validated: true });

  await page.goto('/');

  await expect(page).toHaveTitle('Driver Break dashboard');
  await expect(page.getByRole('heading', { level: 1, name: 'Driver Break dashboard' })).toBeVisible();
});
