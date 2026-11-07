/**
 * Cloud Functions entry point.
 *
 * Functions use the Admin SDK, which bypasses the security rules, so each
 * function verifies the caller's identity and role itself (see SECURITY.md).
 */
import { initializeApp } from 'firebase-admin/app';

initializeApp();

export { issueQrToken } from './qrToken';
export { scanDriverQr } from './scan';
