import { assertFails, assertSucceeds, RulesTestEnvironment } from '@firebase/rules-unit-testing';
import {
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
  OTHER_DRIVER_UID,
  OTHER_MERCHANT_UID,
  createTestEnvironment,
  firestoreAs,
  firestoreSignedOut,
  newUserProfile,
  seed,
  seedUsers,
  storedRestaurant,
} from './helpers';

const NEW_UID = 'new-user';
const RESTAURANT_ID = 'restaurant-1';

let env: RulesTestEnvironment;

beforeAll(async () => {
  env = await createTestEnvironment();
});

beforeEach(async () => {
  await env.clearFirestore();
  await seedUsers(env);
});

afterAll(async () => {
  await env.cleanup();
});

describe('users: a user can only read their own profile', () => {
  test('userCanReadOwnProfile', async () => {
    await assertSucceeds(getDoc(doc(firestoreAs(env, DRIVER_UID), 'users', DRIVER_UID)));
  });

  test('userCannotReadAnotherProfile', async () => {
    await assertFails(getDoc(doc(firestoreAs(env, DRIVER_UID), 'users', OTHER_DRIVER_UID)));
  });

  test('merchantCannotReadDriverProfile', async () => {
    await assertFails(getDoc(doc(firestoreAs(env, MERCHANT_UID), 'users', DRIVER_UID)));
  });

  test('merchantCannotReadAnotherMerchantProfile', async () => {
    await assertFails(getDoc(doc(firestoreAs(env, MERCHANT_UID), 'users', OTHER_MERCHANT_UID)));
  });

  test('driverCanSeeRestaurantButCannotReadItsOwnerProfile', async () => {
    await seed(env, async (db) => {
      await setDoc(
        doc(db, 'restaurants', RESTAURANT_ID),
        storedRestaurant(RESTAURANT_ID, MERCHANT_UID, { validated: true, offerActive: true }),
      );
    });
    const db = firestoreAs(env, DRIVER_UID);
    await assertSucceeds(getDoc(doc(db, 'restaurants', RESTAURANT_ID)));
    await assertFails(getDoc(doc(db, 'users', MERCHANT_UID)));
  });

  test('driverCannotListProfiles', async () => {
    await assertFails(getDocs(collection(firestoreAs(env, DRIVER_UID), 'users')));
  });

  test('merchantCannotListProfiles', async () => {
    await assertFails(getDocs(collection(firestoreAs(env, MERCHANT_UID), 'users')));
  });

  test('signedOutVisitorCannotReadProfile', async () => {
    await assertFails(getDoc(doc(firestoreSignedOut(env), 'users', DRIVER_UID)));
  });

  test('signedOutVisitorCannotListProfiles', async () => {
    await assertFails(getDocs(collection(firestoreSignedOut(env), 'users')));
  });

  test('userWithoutProfileCanReadOwnMissingProfile', async () => {
    await assertSucceeds(getDoc(doc(firestoreAs(env, NEW_UID), 'users', NEW_UID)));
  });

  test('userWithoutProfileCannotReadAnotherProfile', async () => {
    await assertFails(getDoc(doc(firestoreAs(env, NEW_UID), 'users', ADMIN_UID)));
  });

  test('userWithoutProfileCannotListProfiles', async () => {
    await assertFails(getDocs(collection(firestoreAs(env, NEW_UID), 'users')));
  });
});

describe('users: the admin can read every profile, to validate restaurants', () => {
  test('adminCanReadAnotherProfile', async () => {
    const snapshot = await assertSucceeds(getDoc(doc(firestoreAs(env, ADMIN_UID), 'users', MERCHANT_UID)));
    expect(snapshot.get('name')).toBe(`Name ${MERCHANT_UID}`);
    expect(snapshot.get('email')).toBe(`${MERCHANT_UID}@example.com`);
  });

  test('adminCanListProfiles', async () => {
    const snapshot = await assertSucceeds(getDocs(collection(firestoreAs(env, ADMIN_UID), 'users')));
    expect(snapshot.size).toBe(5);
  });

  test('adminCanQueryProfilesByRole', async () => {
    const db = firestoreAs(env, ADMIN_UID);
    const snapshot = await assertSucceeds(getDocs(query(collection(db, 'users'), where('role', '==', 'merchant'))));
    expect(snapshot.size).toBe(2);
  });

  test('adminCanEditOwnName', async () => {
    await assertSucceeds(updateDoc(doc(firestoreAs(env, ADMIN_UID), 'users', ADMIN_UID), { name: 'Admin' }));
  });

  test('adminCannotCreateAnotherProfile', async () => {
    const db = firestoreAs(env, ADMIN_UID);
    await assertFails(setDoc(doc(db, 'users', NEW_UID), newUserProfile(NEW_UID, 'driver')));
  });

  test('adminCannotEditAnotherProfile', async () => {
    const db = firestoreAs(env, ADMIN_UID);
    await assertFails(updateDoc(doc(db, 'users', DRIVER_UID), { name: 'Karim' }));
  });

  test('adminCannotChangeAnotherRole', async () => {
    const db = firestoreAs(env, ADMIN_UID);
    await assertFails(updateDoc(doc(db, 'users', MERCHANT_UID), { role: 'driver' }));
  });

  test('adminCannotDeleteAnotherProfile', async () => {
    await assertFails(deleteDoc(doc(firestoreAs(env, ADMIN_UID), 'users', DRIVER_UID)));
  });
});

describe('users: a user creates their own profile as driver or merchant', () => {
  test('userCanCreateOwnDriverProfile', async () => {
    const db = firestoreAs(env, NEW_UID);
    await assertSucceeds(setDoc(doc(db, 'users', NEW_UID), newUserProfile(NEW_UID, 'driver')));
  });

  test('userCanCreateOwnMerchantProfile', async () => {
    const db = firestoreAs(env, NEW_UID);
    await assertSucceeds(setDoc(doc(db, 'users', NEW_UID), newUserProfile(NEW_UID, 'merchant')));
  });

  test('userCannotCreateAdminProfile', async () => {
    const db = firestoreAs(env, NEW_UID);
    await assertFails(setDoc(doc(db, 'users', NEW_UID), newUserProfile(NEW_UID, 'admin')));
  });

  test('userCannotCreateProfileWithUnknownRole', async () => {
    const db = firestoreAs(env, NEW_UID);
    await assertFails(setDoc(doc(db, 'users', NEW_UID), newUserProfile(NEW_UID, 'superuser')));
  });

  test('userCannotCreateAnotherUsersProfile', async () => {
    const db = firestoreAs(env, NEW_UID);
    await assertFails(setDoc(doc(db, 'users', 'someone-else'), newUserProfile('someone-else', 'driver')));
  });

  test('userCannotCreateProfileWithMismatchedUid', async () => {
    const db = firestoreAs(env, NEW_UID);
    await assertFails(setDoc(doc(db, 'users', NEW_UID), newUserProfile('someone-else', 'driver')));
  });

  test('userCannotCreateProfileWithQrToken', async () => {
    const db = firestoreAs(env, NEW_UID);
    await assertFails(
      setDoc(doc(db, 'users', NEW_UID), { ...newUserProfile(NEW_UID, 'driver'), qrToken: 'chosen-token' }),
    );
  });

  test('userCannotCreateProfileWithQrTokenIssuedAt', async () => {
    const db = firestoreAs(env, NEW_UID);
    await assertFails(
      setDoc(doc(db, 'users', NEW_UID), { ...newUserProfile(NEW_UID, 'driver'), qrTokenIssuedAt: new Date(2020, 0, 1) }),
    );
  });

  test('userCannotCreateProfileWithClientCreatedAt', async () => {
    const db = firestoreAs(env, NEW_UID);
    await assertFails(
      setDoc(doc(db, 'users', NEW_UID), { ...newUserProfile(NEW_UID, 'driver'), createdAt: new Date(2020, 0, 1) }),
    );
  });

  test('userCannotCreateProfileWithoutEmail', async () => {
    const db = firestoreAs(env, NEW_UID);
    const { email: _email, ...withoutEmail } = newUserProfile(NEW_UID, 'driver');
    await assertFails(setDoc(doc(db, 'users', NEW_UID), withoutEmail));
  });

  test('userCannotCreateProfileWithEmptyName', async () => {
    const db = firestoreAs(env, NEW_UID);
    await assertFails(setDoc(doc(db, 'users', NEW_UID), { ...newUserProfile(NEW_UID, 'driver'), name: '' }));
  });

  test('userCannotCreateProfileWithTooLongName', async () => {
    const db = firestoreAs(env, NEW_UID);
    await assertFails(
      setDoc(doc(db, 'users', NEW_UID), { ...newUserProfile(NEW_UID, 'driver'), name: 'a'.repeat(101) }),
    );
  });

  test('userCannotCreateProfileWithUnknownField', async () => {
    const db = firestoreAs(env, NEW_UID);
    await assertFails(setDoc(doc(db, 'users', NEW_UID), { ...newUserProfile(NEW_UID, 'driver'), phone: '0600000000' }));
  });

  test('signedOutVisitorCannotCreateProfile', async () => {
    await assertFails(setDoc(doc(firestoreSignedOut(env), 'users', NEW_UID), newUserProfile(NEW_UID, 'driver')));
  });
});

describe('users: a user can only edit their own name and email', () => {
  test('userCanEditOwnName', async () => {
    const db = firestoreAs(env, DRIVER_UID);
    await assertSucceeds(updateDoc(doc(db, 'users', DRIVER_UID), { name: 'Karim' }));
  });

  test('userCanEditOwnEmail', async () => {
    const db = firestoreAs(env, DRIVER_UID);
    await assertSucceeds(updateDoc(doc(db, 'users', DRIVER_UID), { email: 'karim@example.com' }));
  });

  test('userCannotClearOwnName', async () => {
    const db = firestoreAs(env, DRIVER_UID);
    await assertFails(updateDoc(doc(db, 'users', DRIVER_UID), { name: '' }));
  });

  test('userCannotAddUnknownField', async () => {
    const db = firestoreAs(env, DRIVER_UID);
    await assertFails(updateDoc(doc(db, 'users', DRIVER_UID), { phone: '0600000000' }));
  });

  test('userCannotChangeOwnUid', async () => {
    const db = firestoreAs(env, DRIVER_UID);
    await assertFails(updateDoc(doc(db, 'users', DRIVER_UID), { uid: OTHER_DRIVER_UID }));
  });

  test('userCannotEditAnotherProfile', async () => {
    const db = firestoreAs(env, DRIVER_UID);
    await assertFails(updateDoc(doc(db, 'users', OTHER_DRIVER_UID), { name: 'Karim' }));
  });

  test('userCannotChangeOwnRole', async () => {
    const db = firestoreAs(env, DRIVER_UID);
    await assertFails(updateDoc(doc(db, 'users', DRIVER_UID), { role: 'merchant' }));
  });

  test('userCannotPromoteThemselvesToAdmin', async () => {
    const db = firestoreAs(env, MERCHANT_UID);
    await assertFails(updateDoc(doc(db, 'users', MERCHANT_UID), { role: 'admin' }));
  });

  test('userCannotWriteQrToken', async () => {
    const db = firestoreAs(env, DRIVER_UID);
    await assertFails(updateDoc(doc(db, 'users', DRIVER_UID), { qrToken: 'chosen-token' }));
  });

  test('userCannotWriteQrTokenIssuedAt', async () => {
    const db = firestoreAs(env, DRIVER_UID);
    await assertFails(updateDoc(doc(db, 'users', DRIVER_UID), { qrTokenIssuedAt: new Date(2020, 0, 1) }));
  });

  test('userCannotChangeCreatedAt', async () => {
    const db = firestoreAs(env, DRIVER_UID);
    await assertFails(updateDoc(doc(db, 'users', DRIVER_UID), { createdAt: serverTimestamp() }));
  });

  test('userCannotDeleteOwnProfile', async () => {
    await assertFails(deleteDoc(doc(firestoreAs(env, DRIVER_UID), 'users', DRIVER_UID)));
  });
});
