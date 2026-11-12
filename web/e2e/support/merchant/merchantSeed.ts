import { FieldValue } from 'firebase-admin/firestore';
import { Collections, VisitFields } from '../../../src/firestoreNames';
import { adminDb } from '../emulators';

let counter = 0;

/**
 * Creates `count` visits of `restaurantId`, with the fields the scan Cloud Function
 * writes. Only the Admin SDK can: no client may write a visit.
 */
export async function seedVisits(restaurantId: string, count: number, driverUid = 'e2e-driver'): Promise<void> {
  const batch = adminDb().batch();
  for (let index = 0; index < count; index++) {
    const ref = adminDb().collection(Collections.VISITS).doc(`visit-${Date.now()}-${++counter}`);
    batch.set(ref, {
      [VisitFields.ID]: ref.id,
      [VisitFields.DRIVER_UID]: driverUid,
      [VisitFields.RESTAURANT_ID]: restaurantId,
      [VisitFields.SCANNED_AT]: FieldValue.serverTimestamp(),
      [VisitFields.SCANNED_BY_UID]: 'e2e-scanner',
    });
  }
  await batch.commit();
}

/** The restaurant document as stored, read with the Admin SDK. */
export async function readRestaurant(restaurantId: string): Promise<Record<string, unknown>> {
  const snapshot = await adminDb().collection(Collections.RESTAURANTS).doc(restaurantId).get();
  const data = snapshot.data();
  if (!data) throw new Error(`Restaurant ${restaurantId} does not exist`);
  return data;
}
