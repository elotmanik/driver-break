/**
 * Cloud Functions entry point.
 *
 * Functions use the Admin SDK, which bypasses the security rules, so each
 * function verifies the caller's identity and role itself (see SECURITY.md).
 * The driver QR token functions and the scan function that creates visits
 * are added in #3 and #11.
 */
import { initializeApp } from 'firebase-admin/app';
import { setGlobalOptions } from 'firebase-functions/v2';

initializeApp();

setGlobalOptions({ region: 'europe-west1', maxInstances: 10 });
