import { GeoPoint, Timestamp } from 'firebase-admin/firestore';
import { issueQrToken, newQrToken, QR_TOKEN_MIN_INTERVAL_MILLIS } from '../src/qrToken';
import { scanDriverQr } from '../src/scan';
import { call, expectHttpsError } from './callable';
import { clearFirestore, db } from './setup';

const DRIVER_UID = 'driver-1';
const MERCHANT_UID = 'merchant-1';
const OTHER_MERCHANT_UID = 'merchant-2';
const RESTAURANT_ID = 'chez-marco';
const PENDING_RESTAURANT_ID = 'pending';

async function seedUser(uid: string, role: string): Promise<void> {
  await db.collection('users').doc(uid).set({
    uid,
    role,
    name: `Name ${uid}`,
    email: `${uid}@example.com`,
    createdAt: Timestamp.now(),
  });
}

async function seedRestaurant(id: string, ownerUid: string, validated: boolean): Promise<void> {
  await db.collection('restaurants').doc(id).set({
    id,
    ownerUid,
    name: 'Chez Marco',
    address: '1 rue de la Paix, Paris',
    location: { geopoint: new GeoPoint(48.8686, 2.3314), geohash: 'u09tvw0f' },
    parkingInfo: 'stationnement souvent disponible',
    offerText: 'café offert',
    offerActive: true,
    validated,
    createdAt: Timestamp.now(),
  });
}

async function driverToken(): Promise<string> {
  return (await call<{ qrToken: string }>(issueQrToken, DRIVER_UID)).qrToken;
}

async function visitCount(): Promise<number> {
  return (await db.collection('visits').count().get()).data().count;
}

beforeEach(async () => {
  await clearFirestore();
  await seedUser(DRIVER_UID, 'driver');
  await seedUser(MERCHANT_UID, 'merchant');
  await seedUser(OTHER_MERCHANT_UID, 'merchant');
  await seedRestaurant(RESTAURANT_ID, MERCHANT_UID, true);
  await seedRestaurant(PENDING_RESTAURANT_ID, MERCHANT_UID, false);
});

describe('scanDriverQr', () => {
  test('merchantScanCreatesVisit', async () => {
    const qrToken = await driverToken();

    const { visitId } = await call<{ visitId: string }>(scanDriverQr, MERCHANT_UID, {
      qrToken,
      restaurantId: RESTAURANT_ID,
    });

    const visit = (await db.collection('visits').doc(visitId).get()).data();
    expect(visit).toMatchObject({
      id: visitId,
      driverUid: DRIVER_UID,
      restaurantId: RESTAURANT_ID,
      scannedByUid: MERCHANT_UID,
    });
    expect(visit?.scannedAt).toBeInstanceOf(Timestamp);
    expect(Object.keys(visit ?? {}).sort()).toEqual(
      ['driverUid', 'id', 'restaurantId', 'scannedAt', 'scannedByUid'],
    );
  });

  test('eachScanCreatesNewVisit', async () => {
    const qrToken = await driverToken();
    await call(scanDriverQr, MERCHANT_UID, { qrToken, restaurantId: RESTAURANT_ID });
    await call(scanDriverQr, MERCHANT_UID, { qrToken, restaurantId: RESTAURANT_ID });

    expect(await visitCount()).toBe(2);
  });

  test('unknownTokenIsRejected', async () => {
    await expectHttpsError(
      call(scanDriverQr, MERCHANT_UID, { qrToken: newQrToken(), restaurantId: RESTAURANT_ID }),
      'not-found',
    );
    expect(await visitCount()).toBe(0);
  });

  test('regeneratedTokenIsRejected', async () => {
    const oldToken = await driverToken();
    // Past the minimum interval between two tokens, so the regeneration is accepted.
    await db.collection('users').doc(DRIVER_UID).update({
      qrTokenIssuedAt: Timestamp.fromMillis(Date.now() - QR_TOKEN_MIN_INTERVAL_MILLIS - 1_000),
    });
    await driverToken();

    await expectHttpsError(
      call(scanDriverQr, MERCHANT_UID, { qrToken: oldToken, restaurantId: RESTAURANT_ID }),
      'not-found',
    );
    expect(await visitCount()).toBe(0);
  });

  test('malformedTokenIsRejected', async () => {
    await expectHttpsError(
      call(scanDriverQr, MERCHANT_UID, { qrToken: DRIVER_UID, restaurantId: RESTAURANT_ID }),
      'invalid-argument',
    );
  });

  test('missingRestaurantIsRejected', async () => {
    const qrToken = await driverToken();
    await expectHttpsError(call(scanDriverQr, MERCHANT_UID, { qrToken }), 'invalid-argument');
  });

  test('merchantCannotScanForAnotherMerchantsRestaurant', async () => {
    const qrToken = await driverToken();
    await expectHttpsError(
      call(scanDriverQr, OTHER_MERCHANT_UID, { qrToken, restaurantId: RESTAURANT_ID }),
      'permission-denied',
    );
    expect(await visitCount()).toBe(0);
  });

  test('merchantCannotScanForUnknownRestaurant', async () => {
    const qrToken = await driverToken();
    await expectHttpsError(
      call(scanDriverQr, MERCHANT_UID, { qrToken, restaurantId: 'unknown' }),
      'permission-denied',
    );
  });

  test('merchantCannotScanForUnvalidatedRestaurant', async () => {
    const qrToken = await driverToken();
    await expectHttpsError(
      call(scanDriverQr, MERCHANT_UID, { qrToken, restaurantId: PENDING_RESTAURANT_ID }),
      'failed-precondition',
    );
    expect(await visitCount()).toBe(0);
  });

  test('driverCannotScan', async () => {
    const qrToken = await driverToken();
    await expectHttpsError(
      call(scanDriverQr, DRIVER_UID, { qrToken, restaurantId: RESTAURANT_ID }),
      'permission-denied',
    );
  });

  test('adminCannotScan', async () => {
    await seedUser('admin-1', 'admin');
    const qrToken = await driverToken();

    await expectHttpsError(
      call(scanDriverQr, 'admin-1', { qrToken, restaurantId: RESTAURANT_ID }),
      'permission-denied',
    );
    expect(await visitCount()).toBe(0);
  });

  test('nonStringRestaurantIdIsRejected', async () => {
    const qrToken = await driverToken();

    await expectHttpsError(
      call(scanDriverQr, MERCHANT_UID, { qrToken, restaurantId: 42 }),
      'invalid-argument',
    );
    expect(await visitCount()).toBe(0);
  });

  test('tokenHeldByNonDriverIsRejected', async () => {
    // Only Cloud Functions write qrToken, but a merchant document must never
    // be accepted as a driver even if one held a token.
    const qrToken = newQrToken();
    await db.collection('users').doc(OTHER_MERCHANT_UID).update({ qrToken });

    await expectHttpsError(
      call(scanDriverQr, MERCHANT_UID, { qrToken, restaurantId: RESTAURANT_ID }),
      'not-found',
    );
    expect(await visitCount()).toBe(0);
  });

  test('tokenSharedByTwoDriversIsRejected', async () => {
    const qrToken = newQrToken();
    await seedUser('driver-2', 'driver');
    await db.collection('users').doc(DRIVER_UID).update({ qrToken });
    await db.collection('users').doc('driver-2').update({ qrToken });

    await expectHttpsError(
      call(scanDriverQr, MERCHANT_UID, { qrToken, restaurantId: RESTAURANT_ID }),
      'not-found',
    );
    expect(await visitCount()).toBe(0);
  });

  test('signedOutCallerCannotScan', async () => {
    const qrToken = await driverToken();
    await expectHttpsError(
      call(scanDriverQr, undefined, { qrToken, restaurantId: RESTAURANT_ID }),
      'unauthenticated',
    );
  });
});
