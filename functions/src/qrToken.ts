import { randomBytes } from 'crypto';
import { getFirestore } from 'firebase-admin/firestore';
import { onCall } from 'firebase-functions/v2/https';
import { requireRole } from './caller';
import { callableOptions } from './options';
import { Collections, UserFields, UserRoles } from './firestoreNames';

/** 32 random bytes, so 256 bits of entropy. */
const QR_TOKEN_BYTES = 32;

/** Base64url without padding: 43 characters for 32 bytes. */
export const QR_TOKEN_PATTERN = /^[A-Za-z0-9_-]{43}$/;

/** A new random token from a cryptographically secure source. Never the uid or email. */
export function newQrToken(): string {
  return randomBytes(QR_TOKEN_BYTES).toString('base64url');
}

/**
 * Gives the calling driver a new QR token and returns it. Used for the first
 * token and to regenerate a leaked one: the previous token stops working.
 */
export const issueQrToken = onCall(callableOptions, async (request) => {
  const uid = await requireRole(request, UserRoles.DRIVER);
  const qrToken = newQrToken();
  await getFirestore().collection(Collections.USERS).doc(uid).update({ [UserFields.QR_TOKEN]: qrToken });
  return { qrToken };
});
