import { FieldValue, getFirestore } from 'firebase-admin/firestore';
import { HttpsError, onCall } from 'firebase-functions/v2/https';
import { requireRole } from './caller';
import { callableOptions } from './options';
import { Collections, RestaurantFields, UserFields, UserRoles, VisitFields } from './firestoreNames';
import { QR_TOKEN_PATTERN } from './qrToken';

interface ScanRequest {
  qrToken?: unknown;
  restaurantId?: unknown;
}

/**
 * Verifies a driver's QR token scanned by a merchant and records the visit.
 * This is the only way visits are created.
 *
 * The caller must be a merchant who owns the restaurant, and the restaurant
 * must be validated. An unknown or regenerated token is rejected.
 */
export const scanDriverQr = onCall(callableOptions, async (request) => {
  const merchantUid = await requireRole(request, UserRoles.MERCHANT);

  const { qrToken, restaurantId } = (request.data ?? {}) as ScanRequest;
  if (typeof qrToken !== 'string' || !QR_TOKEN_PATTERN.test(qrToken)) {
    throw new HttpsError('invalid-argument', 'This QR code is not a Driver Break code.');
  }
  if (typeof restaurantId !== 'string' || restaurantId.length === 0) {
    throw new HttpsError('invalid-argument', 'Missing restaurant.');
  }

  const db = getFirestore();
  const restaurant = await db.collection(Collections.RESTAURANTS).doc(restaurantId).get();
  if (!restaurant.exists || restaurant.get(RestaurantFields.OWNER_UID) !== merchantUid) {
    throw new HttpsError('permission-denied', 'This restaurant is not yours.');
  }
  if (restaurant.get(RestaurantFields.VALIDATED) !== true) {
    throw new HttpsError('failed-precondition', 'This restaurant is not validated yet.');
  }

  const drivers = await db
    .collection(Collections.USERS)
    .where(UserFields.QR_TOKEN, '==', qrToken)
    .limit(2)
    .get();
  const driver = drivers.size === 1 ? drivers.docs[0] : undefined;
  if (!driver || driver.get(UserFields.ROLE) !== UserRoles.DRIVER) {
    throw new HttpsError('not-found', 'Unknown or expired QR code.');
  }

  const visitRef = db.collection(Collections.VISITS).doc();
  await visitRef.set({
    [VisitFields.ID]: visitRef.id,
    [VisitFields.DRIVER_UID]: driver.id,
    [VisitFields.RESTAURANT_ID]: restaurantId,
    [VisitFields.SCANNED_AT]: FieldValue.serverTimestamp(),
    [VisitFields.SCANNED_BY_UID]: merchantUid,
  });
  return { visitId: visitRef.id };
});
