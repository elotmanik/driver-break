import { randomBytes } from 'crypto';
import { getFirestore, Timestamp } from 'firebase-admin/firestore';
import { HttpsError, onCall } from 'firebase-functions/v2/https';
import { requireRole } from './caller';
import { callableOptions } from './options';
import { Collections, UserFields, UserRoles } from './firestoreNames';

/** 32 random bytes, so 256 bits of entropy. */
const QR_TOKEN_BYTES = 32;

/** Base64url without padding: 43 characters for 32 bytes. */
export const QR_TOKEN_PATTERN = /^[A-Za-z0-9_-]{43}$/;

/** Minimum time between two tokens for the same driver (see SECURITY.md). */
export const QR_TOKEN_MIN_INTERVAL_MILLIS = 60_000;

/** A new random token from a cryptographically secure source. Never the uid or email. */
export function newQrToken(): string {
  return randomBytes(QR_TOKEN_BYTES).toString('base64url');
}

/**
 * Gives the calling driver a new QR token and returns it. Used for the first
 * token and to regenerate a leaked one: the previous token stops working.
 * Rejects a call within QR_TOKEN_MIN_INTERVAL_MILLIS of the last token with
 * `resource-exhausted`, so a stolen session or a looping client cannot keep
 * invalidating the driver's code.
 */
export const issueQrToken = onCall(callableOptions, async (request) => {
  const uid = await requireRole(request, UserRoles.DRIVER);
  const db = getFirestore();
  const profileRef = db.collection(Collections.USERS).doc(uid);
  const qrToken = newQrToken();
  await db.runTransaction(async (transaction) => {
    const profile = await transaction.get(profileRef);
    const now = Timestamp.now();
    const issuedAt = profile.get(UserFields.QR_TOKEN_ISSUED_AT);
    if (issuedAt instanceof Timestamp && now.toMillis() - issuedAt.toMillis() < QR_TOKEN_MIN_INTERVAL_MILLIS) {
      throw new HttpsError('resource-exhausted', 'A new QR code was issued less than a minute ago. Try again later.');
    }
    transaction.update(profileRef, {
      [UserFields.QR_TOKEN]: qrToken,
      [UserFields.QR_TOKEN_ISSUED_AT]: now,
    });
  });
  return { qrToken };
});
