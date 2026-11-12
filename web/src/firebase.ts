import { initializeApp, type FirebaseApp, type FirebaseOptions } from 'firebase/app';
import { connectAuthEmulator, getAuth, type Auth } from 'firebase/auth';
import { connectFirestoreEmulator, getFirestore, type Firestore } from 'firebase/firestore';

/** A `demo-` project only ever reaches the local emulators. */
export const EMULATOR_PROJECT_ID = 'demo-driver-break';

/** Hosts and ports from the `emulators` section of firebase.json. */
export const EMULATOR_HOST = '127.0.0.1';
export const AUTH_EMULATOR_PORT = 9099;
export const FIRESTORE_EMULATOR_PORT = 8080;

/** The Firebase variables this dashboard reads, documented in web/.env.example. */
export interface FirebaseEnv {
  readonly VITE_USE_FIREBASE_EMULATOR?: string;
  readonly VITE_FIREBASE_API_KEY?: string;
  readonly VITE_FIREBASE_AUTH_DOMAIN?: string;
  readonly VITE_FIREBASE_PROJECT_ID?: string;
  readonly VITE_FIREBASE_APP_ID?: string;
}

export interface FirebaseSettings {
  readonly options: FirebaseOptions;
  readonly useEmulator: boolean;
}

export interface FirebaseServices {
  readonly app: FirebaseApp;
  readonly auth: Auth;
  readonly db: Firestore;
}

/**
 * Builds the Firebase settings from the environment. In emulator mode the real
 * config is ignored. Outside it, every variable is required.
 */
export function readFirebaseSettings(env: FirebaseEnv): FirebaseSettings {
  if (env.VITE_USE_FIREBASE_EMULATOR === 'true') {
    return {
      useEmulator: true,
      // The Auth SDK requires an API key. The emulators accept any value.
      options: { apiKey: 'demo-api-key', projectId: EMULATOR_PROJECT_ID },
    };
  }

  const required = {
    VITE_FIREBASE_API_KEY: env.VITE_FIREBASE_API_KEY,
    VITE_FIREBASE_AUTH_DOMAIN: env.VITE_FIREBASE_AUTH_DOMAIN,
    VITE_FIREBASE_PROJECT_ID: env.VITE_FIREBASE_PROJECT_ID,
    VITE_FIREBASE_APP_ID: env.VITE_FIREBASE_APP_ID,
  };
  const missing = Object.entries(required)
    .filter(([, value]) => !value)
    .map(([name]) => name);
  if (missing.length > 0) {
    throw new Error(
      `Missing Firebase config: ${missing.join(', ')}. ` +
        'Set them in web/.env.local, or set VITE_USE_FIREBASE_EMULATOR=true to use the emulators.',
    );
  }

  return {
    useEmulator: false,
    options: {
      apiKey: required.VITE_FIREBASE_API_KEY,
      authDomain: required.VITE_FIREBASE_AUTH_DOMAIN,
      projectId: required.VITE_FIREBASE_PROJECT_ID,
      appId: required.VITE_FIREBASE_APP_ID,
    },
  };
}

let services: FirebaseServices | undefined;

/** Initializes Auth and Firestore once, connected to the emulators in emulator mode. */
export function getFirebase(): FirebaseServices {
  if (!services) {
    const settings = readFirebaseSettings(import.meta.env);
    const app = initializeApp(settings.options);
    const auth = getAuth(app);
    const db = getFirestore(app);
    if (settings.useEmulator) {
      connectAuthEmulator(auth, `http://${EMULATOR_HOST}:${AUTH_EMULATOR_PORT}`);
      connectFirestoreEmulator(db, EMULATOR_HOST, FIRESTORE_EMULATOR_PORT);
    }
    services = { app, auth, db };
  }
  return services;
}
