import { assertFails, assertSucceeds, RulesTestEnvironment } from '@firebase/rules-unit-testing';
import {
  Timestamp,
  collection,
  deleteDoc,
  doc,
  getCountFromServer,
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
  seed,
  seedUsers,
  storedRestaurant,
} from './helpers';

const RESTAURANT_ID = 'chez-marco';
const VISIT_ID = 'visit-1';

function visit(id: string): Record<string, unknown> {
  return {
    id,
    driverUid: DRIVER_UID,
    restaurantId: RESTAURANT_ID,
    scannedAt: Timestamp.now(),
    scannedByUid: MERCHANT_UID,
  };
}

let env: RulesTestEnvironment;

beforeAll(async () => {
  env = await createTestEnvironment();
});

beforeEach(async () => {
  await env.clearFirestore();
  await seedUsers(env);
  await seed(env, async (db) => {
    await setDoc(
      doc(db, 'restaurants', RESTAURANT_ID),
      storedRestaurant(RESTAURANT_ID, MERCHANT_UID, { validated: true, offerActive: true }),
    );
    await setDoc(doc(db, 'visits', VISIT_ID), visit(VISIT_ID));
  });
});

afterAll(async () => {
  await env.cleanup();
});

describe('visits: created only by the scan Cloud Function', () => {
  test('serverCanCreateVisitBypassingRules', async () => {
    // The scan Cloud Function uses the Admin SDK, which bypasses the rules.
    await seed(env, async (db) => {
      await setDoc(doc(db, 'visits', 'visit-2'), { ...visit('visit-2'), scannedAt: serverTimestamp() });
    });
    await assertSucceeds(getDoc(doc(firestoreAs(env, ADMIN_UID), 'visits', 'visit-2')));
  });

  test('merchantCannotCreateVisit', async () => {
    const db = firestoreAs(env, MERCHANT_UID);
    await assertFails(setDoc(doc(db, 'visits', 'visit-2'), visit('visit-2')));
  });

  test('driverCannotCreateVisit', async () => {
    const db = firestoreAs(env, DRIVER_UID);
    await assertFails(setDoc(doc(db, 'visits', 'visit-2'), visit('visit-2')));
  });

  test('adminCannotCreateVisitFromClient', async () => {
    const db = firestoreAs(env, ADMIN_UID);
    await assertFails(setDoc(doc(db, 'visits', 'visit-2'), visit('visit-2')));
  });

  test('signedOutVisitorCannotCreateVisit', async () => {
    await assertFails(setDoc(doc(firestoreSignedOut(env), 'visits', 'visit-2'), visit('visit-2')));
  });

  test('merchantCannotEditVisit', async () => {
    const db = firestoreAs(env, MERCHANT_UID);
    await assertFails(updateDoc(doc(db, 'visits', VISIT_ID), { scannedAt: serverTimestamp() }));
  });

  test('adminCannotEditVisit', async () => {
    const db = firestoreAs(env, ADMIN_UID);
    await assertFails(updateDoc(doc(db, 'visits', VISIT_ID), { driverUid: OTHER_DRIVER_UID }));
  });

  test('adminCannotDeleteVisit', async () => {
    await assertFails(deleteDoc(doc(firestoreAs(env, ADMIN_UID), 'visits', VISIT_ID)));
  });

  test('merchantCannotDeleteVisit', async () => {
    await assertFails(deleteDoc(doc(firestoreAs(env, MERCHANT_UID), 'visits', VISIT_ID)));
  });
});

describe('visits: read by the driver, the restaurant owner and the admin', () => {
  test('driverCanReadOwnVisit', async () => {
    await assertSucceeds(getDoc(doc(firestoreAs(env, DRIVER_UID), 'visits', VISIT_ID)));
  });

  test('driverCannotReadAnotherDriversVisit', async () => {
    await assertFails(getDoc(doc(firestoreAs(env, OTHER_DRIVER_UID), 'visits', VISIT_ID)));
  });

  test('merchantCanReadVisitToOwnRestaurant', async () => {
    await assertSucceeds(getDoc(doc(firestoreAs(env, MERCHANT_UID), 'visits', VISIT_ID)));
  });

  test('merchantCanCountVisitsToOwnRestaurant', async () => {
    const db = firestoreAs(env, MERCHANT_UID);
    const snapshot = await assertSucceeds(
      getCountFromServer(query(collection(db, 'visits'), where('restaurantId', '==', RESTAURANT_ID))),
    );
    expect(snapshot.data().count).toBe(1);
  });

  test('merchantCannotReadVisitToAnotherRestaurant', async () => {
    await assertFails(getDoc(doc(firestoreAs(env, OTHER_MERCHANT_UID), 'visits', VISIT_ID)));
  });

  test('merchantCannotQueryAllVisits', async () => {
    await assertFails(getDocs(collection(firestoreAs(env, MERCHANT_UID), 'visits')));
  });

  test('driverCanQueryOwnVisits', async () => {
    const db = firestoreAs(env, DRIVER_UID);
    const snapshot = await assertSucceeds(
      getDocs(query(collection(db, 'visits'), where('driverUid', '==', DRIVER_UID))),
    );
    expect(snapshot.size).toBe(1);
  });

  test('driverCannotQueryAllVisits', async () => {
    await assertFails(getDocs(collection(firestoreAs(env, DRIVER_UID), 'visits')));
  });

  test('merchantCannotCountVisitsToAnotherRestaurant', async () => {
    const db = firestoreAs(env, OTHER_MERCHANT_UID);
    await assertFails(
      getCountFromServer(query(collection(db, 'visits'), where('restaurantId', '==', RESTAURANT_ID))),
    );
  });

  test('adminCanReadVisit', async () => {
    await assertSucceeds(getDoc(doc(firestoreAs(env, ADMIN_UID), 'visits', VISIT_ID)));
  });

  test('signedOutVisitorCannotReadVisit', async () => {
    await assertFails(getDoc(doc(firestoreSignedOut(env), 'visits', VISIT_ID)));
  });
});
