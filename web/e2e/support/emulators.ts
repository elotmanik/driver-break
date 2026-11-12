import { deleteApp, getApps, initializeApp, type App } from 'firebase-admin/app';
import { getAuth } from 'firebase-admin/auth';
import { getFirestore } from 'firebase-admin/firestore';

/** The only project the E2E tests use. A `demo-` project never reaches a real backend. */
export const PROJECT_ID = 'demo-driver-break';

// `firebase emulators:exec` sets these. The defaults match firebase.json, and make
// sure the Admin SDK never falls back to a real project.
process.env.FIREBASE_AUTH_EMULATOR_HOST ??= '127.0.0.1:9099';
process.env.FIRESTORE_EMULATOR_HOST ??= '127.0.0.1:8080';
// Seeding needs no Google credentials, so skip the slow probe for a cloud metadata server.
process.env.METADATA_SERVER_DETECTION ??= 'none';

export const AUTH_EMULATOR_HOST = process.env.FIREBASE_AUTH_EMULATOR_HOST;
export const FIRESTORE_EMULATOR_HOST = process.env.FIRESTORE_EMULATOR_HOST;

const APP_NAME = 'e2e-seed';

/** Admin SDK app for seeding. It bypasses the security rules. */
export function adminApp(): App {
  return getApps().find((app) => app.name === APP_NAME) ?? initializeApp({ projectId: PROJECT_ID }, APP_NAME);
}

export const adminAuth = () => getAuth(adminApp());
export const adminDb = () => getFirestore(adminApp());

async function deleteOrThrow(url: string): Promise<void> {
  const response = await fetch(url, { method: 'DELETE' });
  if (!response.ok) {
    throw new Error(`Clearing the emulator failed: DELETE ${url} returned ${response.status}`);
  }
}

/** Deletes every Auth account and Firestore document, with the emulator REST API. */
export async function clearEmulators(): Promise<void> {
  await Promise.all([
    deleteOrThrow(`http://${AUTH_EMULATOR_HOST}/emulator/v1/projects/${PROJECT_ID}/accounts`),
    deleteOrThrow(
      `http://${FIRESTORE_EMULATOR_HOST}/emulator/v1/projects/${PROJECT_ID}/databases/(default)/documents`,
    ),
  ]);
}

/** Releases the Admin SDK's connections so the worker can exit. */
export async function closeAdminApp(): Promise<void> {
  await Promise.all(getApps().filter((app) => app.name === APP_NAME).map((app) => deleteApp(app)));
}
