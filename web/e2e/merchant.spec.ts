import type { Page } from '@playwright/test';
import { signIn } from './support/auth';
import { expect, test } from './support/fixtures';
import { readRestaurant, seedVisits } from './support/merchant/merchantSeed';
import { seedRestaurant, seedUser, type SeededUser } from './support/seed';

const PENDING = 'En attente de validation';

const card = (page: Page, name: string) => page.getByRole('article', { name });
const offerSwitch = (page: Page, name: string) =>
  card(page, name).getByRole('switch', { name: "Activer l'offre du jour" });
const offerField = (page: Page, name: string) => card(page, name).getByRole('textbox', { name: "Texte de l'offre" });
const saveButton = (page: Page, name: string) => card(page, name).getByRole('button', { name: "Enregistrer l'offre" });

async function openDashboard(page: Page, merchant: SeededUser): Promise<void> {
  await signIn(page, merchant);
  await expect(page).toHaveURL('/merchant');
  await expect(page.getByRole('heading', { level: 1, name: 'Espace restaurateur' })).toBeVisible();
}

test('a merchant sees only their own restaurants, and a pending one shows the waiting mark', async ({ page }) => {
  const merchant = await seedUser('merchant');
  const other = await seedUser('merchant');
  await seedRestaurant({ ownerUid: merchant.uid, name: 'Chez Marco', address: '3 rue Marco, Paris', validated: true });
  await seedRestaurant({ ownerUid: merchant.uid, name: 'Le Nouveau', address: '9 avenue Neuve, Lyon', validated: false });
  await seedRestaurant({ ownerUid: other.uid, name: 'Chez Autre', validated: true });

  await openDashboard(page, merchant);

  await expect(page.getByRole('article')).toHaveCount(2);
  await expect(card(page, 'Chez Marco').getByText('3 rue Marco, Paris')).toBeVisible();
  await expect(card(page, 'Chez Marco').getByText(PENDING)).toHaveCount(0);
  await expect(card(page, 'Le Nouveau').getByText('9 avenue Neuve, Lyon')).toBeVisible();
  await expect(card(page, 'Le Nouveau').getByText(PENDING)).toBeVisible();
  await expect(page.getByText('Chez Autre')).toHaveCount(0);
});

test('turning the switch updates offerActive in Firestore and stays after a reload', async ({ page }) => {
  const merchant = await seedUser('merchant');
  const id = await seedRestaurant({ ownerUid: merchant.uid, name: 'Chez Marco', validated: true, offerActive: true });

  await openDashboard(page, merchant);
  await expect(offerSwitch(page, 'Chez Marco')).toBeChecked();

  await offerSwitch(page, 'Chez Marco').click();

  await expect(card(page, 'Chez Marco').getByText('Offre du jour masquée')).toBeVisible();
  await expect(offerSwitch(page, 'Chez Marco')).toBeEnabled();
  await expect.poll(async () => (await readRestaurant(id)).offerActive).toBe(false);
  await page.reload();
  await expect(offerSwitch(page, 'Chez Marco')).not.toBeChecked();

  await offerSwitch(page, 'Chez Marco').click();

  await expect(card(page, 'Chez Marco').getByText('Offre du jour visible par les chauffeurs')).toBeVisible();
  await expect.poll(async () => (await readRestaurant(id)).offerActive).toBe(true);
  await page.reload();
  await expect(offerSwitch(page, 'Chez Marco')).toBeChecked();
  const stored = await readRestaurant(id);
  expect(stored.offerText).toBe('Café offert');
  expect(stored.validated).toBe(true);
});

test('editing the offer line saves offerText, and an empty line is allowed', async ({ page }) => {
  const merchant = await seedUser('merchant');
  const id = await seedRestaurant({ ownerUid: merchant.uid, name: 'Chez Marco', offerText: 'Café offert' });

  await openDashboard(page, merchant);
  await offerField(page, 'Chez Marco').fill('  Menu à 9 euros ');
  await saveButton(page, 'Chez Marco').click();

  await expect(card(page, 'Chez Marco').getByText('Offre enregistrée.')).toBeVisible();
  await expect.poll(async () => (await readRestaurant(id)).offerText).toBe('Menu à 9 euros');
  await page.reload();
  await expect(offerField(page, 'Chez Marco')).toHaveValue('Menu à 9 euros');

  await offerField(page, 'Chez Marco').fill('');
  await offerField(page, 'Chez Marco').press('Enter');

  await expect(card(page, 'Chez Marco').getByText('Offre enregistrée.')).toBeVisible();
  await expect.poll(async () => (await readRestaurant(id)).offerText).toBe('');
  await page.reload();
  await expect(offerField(page, 'Chez Marco')).toHaveValue('');
  expect((await readRestaurant(id)).offerActive).toBe(true);
});

test('an offer line over 200 characters or with a line break is refused before saving', async ({ page }) => {
  const merchant = await seedUser('merchant');
  const id = await seedRestaurant({ ownerUid: merchant.uid, name: 'Chez Marco', offerText: 'Café offert' });

  await openDashboard(page, merchant);

  await offerField(page, 'Chez Marco').fill('a'.repeat(201));
  await expect(card(page, 'Chez Marco').getByRole('alert')).toHaveText(
    "L'offre doit tenir en 200 caractères. Raccourcissez-la et réessayez.",
  );
  await expect(saveButton(page, 'Chez Marco')).toBeDisabled();
  await offerField(page, 'Chez Marco').press('Enter');

  await offerField(page, 'Chez Marco').fill('Café\noffert');
  await expect(card(page, 'Chez Marco').getByRole('alert')).toHaveText(
    "L'offre doit tenir sur une seule ligne. Retirez les retours à la ligne et réessayez.",
  );
  await expect(saveButton(page, 'Chez Marco')).toBeDisabled();
  await offerField(page, 'Chez Marco').press('Enter');

  await page.reload();
  await expect(offerField(page, 'Chez Marco')).toHaveValue('Café offert');
  expect((await readRestaurant(id)).offerText).toBe('Café offert');
});

test('the visit count matches the seeded visits of each restaurant only', async ({ page }) => {
  const merchant = await seedUser('merchant');
  const other = await seedUser('merchant');
  const marco = await seedRestaurant({ ownerUid: merchant.uid, name: 'Chez Marco', validated: true });
  const nouveau = await seedRestaurant({ ownerUid: merchant.uid, name: 'Le Nouveau', validated: false });
  await seedRestaurant({ ownerUid: merchant.uid, name: 'Sans Visite', validated: true });
  const autre = await seedRestaurant({ ownerUid: other.uid, name: 'Chez Autre', validated: true });
  await seedVisits(marco, 3);
  await seedVisits(nouveau, 1);
  await seedVisits(autre, 4);

  await openDashboard(page, merchant);

  await expect(card(page, 'Chez Marco').getByTestId('visit-count')).toHaveText('3 visites');
  await expect(card(page, 'Le Nouveau').getByTestId('visit-count')).toHaveText('1 visite');
  await expect(card(page, 'Sans Visite').getByTestId('visit-count')).toHaveText('0 visite');
});

test('a merchant with no restaurant sees the Android app message', async ({ page }) => {
  const merchant = await seedUser('merchant');
  const other = await seedUser('merchant');
  await seedRestaurant({ ownerUid: other.uid, name: 'Chez Autre' });

  await openDashboard(page, merchant);

  await expect(page.getByText("Inscrivez votre restaurant depuis l'application Android.")).toBeVisible();
  await expect(page.getByRole('article')).toHaveCount(0);
});
