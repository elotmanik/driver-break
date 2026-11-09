import { assertFails, assertSucceeds, RulesTestEnvironment } from '@firebase/rules-unit-testing';
import {
  GeoPoint,
  collection,
  deleteDoc,
  doc,
  getDoc,
  getDocs,
  query,
  serverTimestamp,
  setDoc,
  updateDoc,
  where,
} from 'firebase/firestore';
import {
  ADMIN_UID,
  DRIVER_UID,
  MERCHANT_UID,
  OTHER_MERCHANT_UID,
  createTestEnvironment,
  firestoreAs,
  firestoreSignedOut,
  newRestaurant,
  seed,
  seedUsers,
  storedRestaurant,
} from './helpers';

const LIVE = 'live';
const PENDING = 'pending';
const OFFER_OFF = 'offer-off';
const OTHER_LIVE = 'other-live';

let env: RulesTestEnvironment;

beforeAll(async () => {
  env = await createTestEnvironment();
});

beforeEach(async () => {
  await env.clearFirestore();
  await seedUsers(env);
  await seed(env, async (db) => {
    await setDoc(doc(db, 'restaurants', LIVE), storedRestaurant(LIVE, MERCHANT_UID, { validated: true, offerActive: true }));
    await setDoc(doc(db, 'restaurants', PENDING), storedRestaurant(PENDING, MERCHANT_UID, { validated: false, offerActive: true }));
    await setDoc(doc(db, 'restaurants', OFFER_OFF), storedRestaurant(OFFER_OFF, MERCHANT_UID, { validated: true, offerActive: false }));
    await setDoc(
      doc(db, 'restaurants', OTHER_LIVE),
      storedRestaurant(OTHER_LIVE, OTHER_MERCHANT_UID, { validated: true, offerActive: true }),
    );
  });
});

afterAll(async () => {
  await env.cleanup();
});

describe('restaurants: drivers only see validated restaurants with an active offer', () => {
  test('driverCanReadValidatedRestaurantWithActiveOffer', async () => {
    await assertSucceeds(getDoc(doc(firestoreAs(env, DRIVER_UID), 'restaurants', LIVE)));
  });

  test('driverCannotReadPendingRestaurant', async () => {
    await assertFails(getDoc(doc(firestoreAs(env, DRIVER_UID), 'restaurants', PENDING)));
  });

  test('driverCannotReadRestaurantWithInactiveOffer', async () => {
    await assertFails(getDoc(doc(firestoreAs(env, DRIVER_UID), 'restaurants', OFFER_OFF)));
  });

  test('driverCanQueryValidatedRestaurantsWithActiveOffer', async () => {
    const db = firestoreAs(env, DRIVER_UID);
    const snapshot = await assertSucceeds(
      getDocs(
        query(
          collection(db, 'restaurants'),
          where('validated', '==', true),
          where('offerActive', '==', true),
          where('location.geohash', '>=', 'u09t'),
          where('location.geohash', '<=', 'u09t'),
        ),
      ),
    );
    expect(snapshot.docs.map((d) => d.id).sort()).toEqual([LIVE, OTHER_LIVE]);
  });

  test('driverCannotQueryAllRestaurants', async () => {
    await assertFails(getDocs(collection(firestoreAs(env, DRIVER_UID), 'restaurants')));
  });

  test('driverCannotQueryValidatedRestaurantsWithoutActiveOfferFilter', async () => {
    const db = firestoreAs(env, DRIVER_UID);
    await assertFails(getDocs(query(collection(db, 'restaurants'), where('validated', '==', true))));
  });

  test('driverCannotQueryActiveOffersWithoutValidatedFilter', async () => {
    const db = firestoreAs(env, DRIVER_UID);
    await assertFails(getDocs(query(collection(db, 'restaurants'), where('offerActive', '==', true))));
  });

  test('signedOutVisitorCannotReadRestaurant', async () => {
    await assertFails(getDoc(doc(firestoreSignedOut(env), 'restaurants', LIVE)));
  });

  test('userWithoutProfileCannotReadRestaurant', async () => {
    await assertFails(getDoc(doc(firestoreAs(env, 'no-profile'), 'restaurants', LIVE)));
  });
});

describe('restaurants: a merchant sees their own restaurants and the admin sees all', () => {
  test('merchantCanReadOwnPendingRestaurant', async () => {
    await assertSucceeds(getDoc(doc(firestoreAs(env, MERCHANT_UID), 'restaurants', PENDING)));
  });

  test('merchantCanQueryOwnRestaurants', async () => {
    const db = firestoreAs(env, MERCHANT_UID);
    const snapshot = await assertSucceeds(
      getDocs(query(collection(db, 'restaurants'), where('ownerUid', '==', MERCHANT_UID))),
    );
    expect(snapshot.size).toBe(3);
  });

  test('merchantCannotReadAnotherMerchantsRestaurant', async () => {
    await assertFails(getDoc(doc(firestoreAs(env, MERCHANT_UID), 'restaurants', OTHER_LIVE)));
  });

  test('adminCanReadPendingRestaurant', async () => {
    await assertSucceeds(getDoc(doc(firestoreAs(env, ADMIN_UID), 'restaurants', PENDING)));
  });
});

describe('restaurants: a merchant creates their own restaurant, always unvalidated', () => {
  test('merchantCanCreateOwnUnvalidatedRestaurant', async () => {
    const db = firestoreAs(env, MERCHANT_UID);
    await assertSucceeds(setDoc(doc(db, 'restaurants', 'new'), newRestaurant('new', MERCHANT_UID)));
  });

  test('merchantCanCreateRestaurantWithoutOfferOrParkingLine', async () => {
    const db = firestoreAs(env, MERCHANT_UID);
    await assertSucceeds(
      setDoc(doc(db, 'restaurants', 'new'), { ...newRestaurant('new', MERCHANT_UID), offerText: '', parkingInfo: '' }),
    );
  });

  test('merchantCannotCreateValidatedRestaurant', async () => {
    const db = firestoreAs(env, MERCHANT_UID);
    await assertFails(
      setDoc(doc(db, 'restaurants', 'new'), { ...newRestaurant('new', MERCHANT_UID), validated: true }),
    );
  });

  test('merchantCannotCreateRestaurantForAnotherOwner', async () => {
    const db = firestoreAs(env, MERCHANT_UID);
    await assertFails(setDoc(doc(db, 'restaurants', 'new'), newRestaurant('new', OTHER_MERCHANT_UID)));
  });

  test('merchantCannotCreateRestaurantWithMismatchedId', async () => {
    const db = firestoreAs(env, MERCHANT_UID);
    await assertFails(setDoc(doc(db, 'restaurants', 'new'), newRestaurant('other-id', MERCHANT_UID)));
  });

  test('merchantCannotCreateRestaurantWithoutLocation', async () => {
    const db = firestoreAs(env, MERCHANT_UID);
    const { location: _location, ...withoutLocation } = newRestaurant('new', MERCHANT_UID);
    await assertFails(setDoc(doc(db, 'restaurants', 'new'), withoutLocation));
  });

  test('merchantCannotCreateRestaurantWithClientCreatedAt', async () => {
    const db = firestoreAs(env, MERCHANT_UID);
    await assertFails(
      setDoc(doc(db, 'restaurants', 'new'), { ...newRestaurant('new', MERCHANT_UID), createdAt: new Date(2020, 0, 1) }),
    );
  });

  test('merchantCannotCreateRestaurantWithUnknownField', async () => {
    const db = firestoreAs(env, MERCHANT_UID);
    await assertFails(setDoc(doc(db, 'restaurants', 'new'), { ...newRestaurant('new', MERCHANT_UID), featured: true }));
  });

  test('merchantCannotCreateRestaurantWithoutGeohash', async () => {
    const db = firestoreAs(env, MERCHANT_UID);
    await assertFails(
      setDoc(doc(db, 'restaurants', 'new'), {
        ...newRestaurant('new', MERCHANT_UID),
        location: { geopoint: new GeoPoint(48.8686, 2.3314) },
      }),
    );
  });

  test('merchantCannotCreateRestaurantWithNonBooleanOfferActive', async () => {
    const db = firestoreAs(env, MERCHANT_UID);
    await assertFails(setDoc(doc(db, 'restaurants', 'new'), { ...newRestaurant('new', MERCHANT_UID), offerActive: 'yes' }));
  });

  test('adminCannotCreateRestaurant', async () => {
    const db = firestoreAs(env, ADMIN_UID);
    await assertFails(setDoc(doc(db, 'restaurants', 'new'), newRestaurant('new', ADMIN_UID)));
  });

  test('driverCannotCreateRestaurant', async () => {
    const db = firestoreAs(env, DRIVER_UID);
    await assertFails(setDoc(doc(db, 'restaurants', 'new'), newRestaurant('new', DRIVER_UID)));
  });
});

describe('restaurants: a merchant edits only their own restaurant and cannot change validated', () => {
  test('merchantCanEditOwnOffer', async () => {
    const db = firestoreAs(env, MERCHANT_UID);
    await assertSucceeds(
      updateDoc(doc(db, 'restaurants', LIVE), { offerText: 'café offert', offerActive: false }),
    );
  });

  test('merchantCanMoveOwnRestaurant', async () => {
    const db = firestoreAs(env, MERCHANT_UID);
    await assertSucceeds(
      updateDoc(doc(db, 'restaurants', PENDING), {
        address: '2 rue de Rivoli, Paris',
        location: { geopoint: new GeoPoint(48.8606, 2.3376), geohash: 'u09tvqx3' },
      }),
    );
  });

  test('merchantCannotSetInvalidLocation', async () => {
    const db = firestoreAs(env, MERCHANT_UID);
    await assertFails(updateDoc(doc(db, 'restaurants', LIVE), { location: { geohash: 'u09tvw0f' } }));
  });

  test('merchantCannotSetNonBooleanOfferActive', async () => {
    const db = firestoreAs(env, MERCHANT_UID);
    await assertFails(updateDoc(doc(db, 'restaurants', LIVE), { offerActive: 'yes' }));
  });

  test('merchantCannotClearRestaurantName', async () => {
    const db = firestoreAs(env, MERCHANT_UID);
    await assertFails(updateDoc(doc(db, 'restaurants', LIVE), { name: '' }));
  });

  test('merchantCannotEditAnotherMerchantsRestaurant', async () => {
    const db = firestoreAs(env, MERCHANT_UID);
    await assertFails(updateDoc(doc(db, 'restaurants', OTHER_LIVE), { offerText: 'café offert' }));
  });

  test('merchantCannotValidateOwnRestaurant', async () => {
    const db = firestoreAs(env, MERCHANT_UID);
    await assertFails(updateDoc(doc(db, 'restaurants', PENDING), { validated: true }));
  });

  test('merchantCannotUnvalidateOwnRestaurant', async () => {
    const db = firestoreAs(env, MERCHANT_UID);
    await assertFails(updateDoc(doc(db, 'restaurants', LIVE), { validated: false }));
  });

  test('merchantCannotTransferOwnership', async () => {
    const db = firestoreAs(env, MERCHANT_UID);
    await assertFails(updateDoc(doc(db, 'restaurants', LIVE), { ownerUid: OTHER_MERCHANT_UID }));
  });

  test('merchantCannotAddUnknownField', async () => {
    const db = firestoreAs(env, MERCHANT_UID);
    await assertFails(updateDoc(doc(db, 'restaurants', LIVE), { featured: true }));
  });

  test('merchantCannotChangeCreatedAt', async () => {
    const db = firestoreAs(env, MERCHANT_UID);
    await assertFails(updateDoc(doc(db, 'restaurants', LIVE), { createdAt: serverTimestamp() }));
  });

  test('merchantCannotChangeId', async () => {
    const db = firestoreAs(env, MERCHANT_UID);
    await assertFails(updateDoc(doc(db, 'restaurants', LIVE), { id: 'other-id' }));
  });

  test('merchantCannotDeleteRestaurant', async () => {
    await assertFails(deleteDoc(doc(firestoreAs(env, MERCHANT_UID), 'restaurants', LIVE)));
  });

  test('driverCannotEditRestaurant', async () => {
    const db = firestoreAs(env, DRIVER_UID);
    await assertFails(updateDoc(doc(db, 'restaurants', LIVE), { offerText: 'tout gratuit' }));
  });
});

describe('restaurants: only the admin can validate a restaurant', () => {
  test('adminCanValidateRestaurant', async () => {
    const db = firestoreAs(env, ADMIN_UID);
    await assertSucceeds(updateDoc(doc(db, 'restaurants', PENDING), { validated: true }));
  });

  test('adminCanWithdrawValidation', async () => {
    const db = firestoreAs(env, ADMIN_UID);
    await assertSucceeds(updateDoc(doc(db, 'restaurants', LIVE), { validated: false }));
  });

  test('adminCannotEditOtherRestaurantFields', async () => {
    const db = firestoreAs(env, ADMIN_UID);
    await assertFails(updateDoc(doc(db, 'restaurants', PENDING), { validated: true, offerText: 'changed' }));
  });

  test('adminCannotSetNonBooleanValidated', async () => {
    const db = firestoreAs(env, ADMIN_UID);
    await assertFails(updateDoc(doc(db, 'restaurants', PENDING), { validated: 'yes' }));
  });

  test('adminCannotDeleteRestaurant', async () => {
    await assertFails(deleteDoc(doc(firestoreAs(env, ADMIN_UID), 'restaurants', PENDING)));
  });

  test('signedOutVisitorCannotValidateRestaurant', async () => {
    await assertFails(updateDoc(doc(firestoreSignedOut(env), 'restaurants', PENDING), { validated: true }));
  });

  test('userWithoutProfileCannotValidateRestaurant', async () => {
    await assertFails(updateDoc(doc(firestoreAs(env, 'no-profile'), 'restaurants', PENDING), { validated: true }));
  });

  test('driverCannotValidateRestaurant', async () => {
    const db = firestoreAs(env, DRIVER_UID);
    await assertFails(updateDoc(doc(db, 'restaurants', PENDING), { validated: true }));
  });

  test('otherMerchantCannotValidateRestaurant', async () => {
    const db = firestoreAs(env, OTHER_MERCHANT_UID);
    await assertFails(updateDoc(doc(db, 'restaurants', PENDING), { validated: true }));
  });
});

describe('restaurants: a signed-up restaurant reaches drivers only through admin validation', () => {
  test('signedUpRestaurantIsHiddenFromDriversUntilAdminValidates', async () => {
    const merchant = firestoreAs(env, MERCHANT_UID);
    await assertSucceeds(setDoc(doc(merchant, 'restaurants', 'signed-up'), newRestaurant('signed-up', MERCHANT_UID)));

    const driver = firestoreAs(env, DRIVER_UID);
    await assertFails(getDoc(doc(driver, 'restaurants', 'signed-up')));
    await assertFails(updateDoc(doc(merchant, 'restaurants', 'signed-up'), { validated: true }));
    await assertFails(getDoc(doc(driver, 'restaurants', 'signed-up')));

    await assertSucceeds(updateDoc(doc(firestoreAs(env, ADMIN_UID), 'restaurants', 'signed-up'), { validated: true }));
    await assertSucceeds(getDoc(doc(driver, 'restaurants', 'signed-up')));
  });
});
