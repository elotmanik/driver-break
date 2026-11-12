import type { Locator, Page } from '@playwright/test';
import { expect, test } from './support/fixtures';
import { signIn } from './support/auth';
import { adminDb } from './support/emulators';
import { seedRestaurant, seedUser } from './support/seed';
import { Collections, RestaurantFields } from '../src/firestoreNames';

const restaurantDoc = (id: string) => adminDb().collection(Collections.RESTAURANTS).doc(id);

async function restaurantData(id: string) {
  const snapshot = await restaurantDoc(id).get();
  expect(snapshot.exists, `restaurants/${id} exists`).toBe(true);
  return snapshot.data() ?? {};
}

const rows = (page: Page) => page.getByRole('article');
const row = (page: Page, name: string) => page.getByRole('article', { name });
const filter = (page: Page, name: RegExp) => page.getByRole('group', { name: 'Afficher' }).getByRole('button', { name });

/** The restaurant names in the order the page shows them. */
const rowNames = (page: Page) => rows(page).getByRole('heading', { level: 3 });

async function confirmAction(card: Locator, action: 'Valider' | 'Retirer la validation') {
  await card.getByRole('button', { name: action, exact: true }).click();
  await card.getByRole('button', { name: 'Confirmer' }).click();
}

/** An admin, two merchants with their restaurants, and a restaurant whose owner has no profile. */
async function seedRestaurants() {
  const admin = await seedUser('admin', { name: 'Admin' });
  const marie = await seedUser('merchant', { name: 'Marie Martin' });
  const paul = await seedUser('merchant', { name: 'Paul Durand' });
  // Seeded one after the other, so createdAt grows in this order. The validated one is
  // the oldest, so it is only shown last because it is validated.
  const validatedId = await seedRestaurant({
    ownerUid: paul.uid,
    name: 'Le Validé',
    address: '5 avenue Foch, 75116 Paris',
    parkingInfo: 'parking privé',
    offerText: 'Dessert offert',
    validated: true,
  });
  const pendingId = await seedRestaurant({
    ownerUid: marie.uid,
    name: 'Chez Marie',
    address: '12 rue des Lilas, 75011 Paris',
    parkingInfo: 'places devant le restaurant',
    offerText: 'Café offert',
    offerActive: false,
  });
  const orphanId = await seedRestaurant({ ownerUid: 'uid-without-profile', name: 'Sans Profil' });
  return { admin, marie, paul, validatedId, pendingId, orphanId };
}

test('the admin sees every restaurant, pending ones first, with its owner', async ({ page }) => {
  const { admin, marie, paul } = await seedRestaurants();

  await signIn(page, admin);

  await expect(page).toHaveURL('/admin');
  await expect(rowNames(page)).toHaveText(['Chez Marie', 'Sans Profil', 'Le Validé']);
  await expect(filter(page, /^Tous/)).toHaveText('Tous (3)');
  await expect(filter(page, /^En attente/)).toHaveText('En attente (2)');
  await expect(filter(page, /^Validés/)).toHaveText('Validés (1)');

  const pending = row(page, 'Chez Marie');
  await expect(pending).toContainText('En attente');
  await expect(pending).toContainText('12 rue des Lilas, 75011 Paris');
  await expect(pending).toContainText('places devant le restaurant');
  await expect(pending).toContainText('Café offert');
  await expect(pending).toContainText("État de l'offreDésactivée");
  await expect(pending).toContainText(marie.email);
  await expect(pending).toContainText('Marie Martin');
  await expect(pending.getByRole('button', { name: 'Valider', exact: true })).toBeVisible();

  const validated = row(page, 'Le Validé');
  await expect(validated).toContainText('Paul Durand');
  await expect(validated).toContainText(paul.email);
  await expect(validated.getByRole('button', { name: 'Retirer la validation' })).toBeVisible();

  await expect(row(page, 'Sans Profil')).toContainText('Propriétaire inconnu');

  await filter(page, /^Validés/).click();
  await expect(rowNames(page)).toHaveText(['Le Validé']);
  await filter(page, /^En attente/).click();
  await expect(rowNames(page)).toHaveText(['Chez Marie', 'Sans Profil']);
});

test('"Valider" sets only validated to true and moves the row to "Validés"', async ({ page }) => {
  const { admin, pendingId } = await seedRestaurants();
  const before = await restaurantData(pendingId);
  await signIn(page, admin);
  const card = row(page, 'Chez Marie');

  await card.getByRole('button', { name: 'Valider', exact: true }).click();
  await expect(card).toContainText('Valider « Chez Marie » ?');
  await card.getByRole('button', { name: 'Annuler' }).click();
  expect((await restaurantData(pendingId))[RestaurantFields.VALIDATED]).toBe(false);

  await confirmAction(card, 'Valider');

  await expect(card.getByRole('button', { name: 'Retirer la validation' })).toBeVisible();
  await expect(card).toContainText('Validé');
  await expect(rowNames(page)).toHaveText(['Sans Profil', 'Le Validé', 'Chez Marie']);
  await filter(page, /^Validés/).click();
  await expect(rowNames(page)).toHaveText(['Le Validé', 'Chez Marie']);
  await filter(page, /^En attente/).click();
  await expect(rowNames(page)).toHaveText(['Sans Profil']);

  expect(await restaurantData(pendingId)).toEqual({ ...before, [RestaurantFields.VALIDATED]: true });
});

test('"Retirer la validation" sets only validated back to false', async ({ page }) => {
  const { admin, validatedId } = await seedRestaurants();
  const before = await restaurantData(validatedId);
  await signIn(page, admin);
  const card = row(page, 'Le Validé');

  await confirmAction(card, 'Retirer la validation');

  await expect(card.getByRole('button', { name: 'Valider', exact: true })).toBeVisible();
  await expect(rowNames(page)).toHaveText(['Le Validé', 'Chez Marie', 'Sans Profil']);
  await filter(page, /^Validés/).click();
  await expect(page.getByText("Aucun restaurant n'est validé pour le moment.")).toBeVisible();

  expect(await restaurantData(validatedId)).toEqual({ ...before, [RestaurantFields.VALIDATED]: false });
});

test('the list updates live when a restaurant changes in Firestore', async ({ page }) => {
  const { admin, marie, pendingId } = await seedRestaurants();
  await signIn(page, admin);
  await expect(rowNames(page)).toHaveText(['Chez Marie', 'Sans Profil', 'Le Validé']);

  await restaurantDoc(pendingId).update({ [RestaurantFields.VALIDATED]: true });
  await seedRestaurant({ ownerUid: marie.uid, name: 'Nouveau Restaurant' });

  await expect(rowNames(page)).toHaveText(['Sans Profil', 'Nouveau Restaurant', 'Le Validé', 'Chez Marie']);
  await expect(row(page, 'Nouveau Restaurant')).toContainText('Marie Martin');
});

for (const role of ['merchant', 'driver'] as const) {
  test(`a ${role} opening /admin never sees the restaurant list`, async ({ page }) => {
    await seedRestaurants();
    const user = await seedUser(role);
    const homes = { merchant: '/merchant', driver: '/' };

    await signIn(page, user);
    await expect(page).toHaveURL(homes[role]);
    await page.goto('/admin');

    await expect(page).toHaveURL(homes[role]);
    await expect(page.getByRole('heading', { name: 'Restaurants' })).toHaveCount(0);
    await expect(rows(page)).toHaveCount(0);
    await expect(page.getByText('Chez Marie')).toHaveCount(0);
  });
}
