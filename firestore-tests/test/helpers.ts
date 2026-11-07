import { readFileSync } from 'fs';
import { resolve } from 'path';
import {
  initializeTestEnvironment,
  RulesTestContext,
  RulesTestEnvironment,
} from '@firebase/rules-unit-testing';
import { Firestore, GeoPoint, serverTimestamp, setDoc, doc, Timestamp } from 'firebase/firestore';

export const PROJECT_ID = 'demo-driver-break';

export const DRIVER_UID = 'driver-1';
export const OTHER_DRIVER_UID = 'driver-2';
export const MERCHANT_UID = 'merchant-1';
export const OTHER_MERCHANT_UID = 'merchant-2';
export const ADMIN_UID = 'admin-1';

export async function createTestEnvironment(): Promise<RulesTestEnvironment> {
  return initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules: readFileSync(resolve(__dirname, '../../firestore.rules'), 'utf8'),
    },
  });
}

/** Firestore for a signed-in user. */
export function firestoreAs(env: RulesTestEnvironment, uid: string): Firestore {
  return env.authenticatedContext(uid).firestore() as unknown as Firestore;
}

/** Firestore for a signed-out visitor. */
export function firestoreSignedOut(env: RulesTestEnvironment): Firestore {
  return env.unauthenticatedContext().firestore() as unknown as Firestore;
}

/** Writes data bypassing the rules, as the Admin SDK in Cloud Functions does. */
export async function seed(
  env: RulesTestEnvironment,
  write: (db: Firestore) => Promise<void>,
): Promise<void> {
  await env.withSecurityRulesDisabled(async (context: RulesTestContext) => {
    await write(context.firestore() as unknown as Firestore);
  });
}

export function storedUser(uid: string, role: string): Record<string, unknown> {
  return {
    uid,
    role,
    name: `Name ${uid}`,
    email: `${uid}@example.com`,
    createdAt: Timestamp.now(),
  };
}

/** Seeds one profile for each test user. */
export async function seedUsers(env: RulesTestEnvironment): Promise<void> {
  await seed(env, async (db) => {
    await setDoc(doc(db, 'users', DRIVER_UID), { ...storedUser(DRIVER_UID, 'driver'), qrToken: 'token-1' });
    await setDoc(doc(db, 'users', OTHER_DRIVER_UID), { ...storedUser(OTHER_DRIVER_UID, 'driver'), qrToken: 'token-2' });
    await setDoc(doc(db, 'users', MERCHANT_UID), storedUser(MERCHANT_UID, 'merchant'));
    await setDoc(doc(db, 'users', OTHER_MERCHANT_UID), storedUser(OTHER_MERCHANT_UID, 'merchant'));
    await setDoc(doc(db, 'users', ADMIN_UID), storedUser(ADMIN_UID, 'admin'));
  });
}

/** A new user profile as the app writes it on role selection. */
export function newUserProfile(uid: string, role: string): Record<string, unknown> {
  return {
    uid,
    role,
    name: `Name ${uid}`,
    email: `${uid}@example.com`,
    createdAt: serverTimestamp(),
  };
}

/** A new restaurant as the app writes it on merchant sign-up. */
export function newRestaurant(id: string, ownerUid: string): Record<string, unknown> {
  return {
    id,
    ownerUid,
    name: 'Chez Marco',
    address: '1 rue de la Paix, Paris',
    location: { geopoint: new GeoPoint(48.8686, 2.3314), geohash: 'u09tvw0f' },
    parkingInfo: 'stationnement souvent disponible',
    offerText: 'sandwich et boisson à 7 euros',
    offerActive: true,
    validated: false,
    createdAt: serverTimestamp(),
  };
}

/** A stored restaurant, with the given validation and offer state. */
export function storedRestaurant(
  id: string,
  ownerUid: string,
  state: { validated: boolean; offerActive: boolean },
): Record<string, unknown> {
  return {
    ...newRestaurant(id, ownerUid),
    validated: state.validated,
    offerActive: state.offerActive,
    createdAt: Timestamp.now(),
  };
}
