import { getApps } from 'firebase/app';
import {
  collection,
  doc,
  getDoc,
  onSnapshot,
  runTransaction,
  Timestamp,
  type DocumentData,
  type Firestore,
} from 'firebase/firestore';
import { errorCode } from '../core/errorCode';
import { getFirebase } from '../firebase';
import { Collections, RestaurantFields, UserFields } from '../firestoreNames';
import type { AdminRestaurant, AdminSource, Owner } from './adminSource';

/** Firestore code for a restaurant deleted before the admin's write reached it. */
const NOT_FOUND = 'not-found';

const text = (value: unknown): string => (typeof value === 'string' ? value : '');

/** Reads a restaurant document, with empty values for missing or malformed fields. */
export function parseRestaurant(id: string, data: DocumentData): AdminRestaurant {
  const createdAt = data[RestaurantFields.CREATED_AT];
  return {
    id,
    ownerUid: text(data[RestaurantFields.OWNER_UID]),
    name: text(data[RestaurantFields.NAME]),
    address: text(data[RestaurantFields.ADDRESS]),
    parkingInfo: text(data[RestaurantFields.PARKING_INFO]),
    offerText: text(data[RestaurantFields.OFFER_TEXT]),
    offerActive: data[RestaurantFields.OFFER_ACTIVE] === true,
    validated: data[RestaurantFields.VALIDATED] === true,
    createdAt: createdAt instanceof Timestamp ? createdAt.toDate() : null,
  };
}

/** Reads the owner fields of a `users/{uid}` profile. */
export function parseOwner(data: DocumentData): Owner {
  return { name: text(data[UserFields.NAME]), email: text(data[UserFields.EMAIL]) };
}

/**
 * {@link AdminSource} over Firestore. `getDb` is called on each read or write, and returns
 * null while Firebase is not started: the list then never arrives and nothing is written.
 */
export function createFirestoreAdminSource(getDb: () => Firestore | null): AdminSource {
  const requireDb = (): Firestore => {
    const db = getDb();
    if (!db) throw new Error('Firebase is not started');
    return db;
  };

  return {
    watchRestaurants(listener) {
      const db = getDb();
      if (!db) return () => undefined;
      try {
        return onSnapshot(
          collection(db, Collections.RESTAURANTS),
          // Metadata changes too, so the page learns when the list goes offline or back online.
          { includeMetadataChanges: true },
          (snapshot) =>
            listener({
              ok: true,
              restaurants: snapshot.docs.map((document) => parseRestaurant(document.id, document.data())),
              fromCache: snapshot.metadata.fromCache,
            }),
          (error) => listener({ ok: false, code: errorCode(error) }),
        );
      } catch (error) {
        listener({ ok: false, code: errorCode(error) });
        return () => undefined;
      }
    },

    async getOwner(uid) {
      try {
        const snapshot = await getDoc(doc(requireDb(), Collections.USERS, uid));
        return { ok: true, owner: snapshot.exists() ? parseOwner(snapshot.data()) : null };
      } catch (error) {
        return { ok: false, code: errorCode(error) };
      }
    },

    async setValidated(id, validated) {
      try {
        // A transaction needs the server, so offline it fails instead of waiting
        // silently in the write queue. It also never recreates a deleted restaurant.
        const db = requireDb();
        const ref = doc(db, Collections.RESTAURANTS, id);
        await runTransaction(db, async (transaction) => {
          const snapshot = await transaction.get(ref);
          if (!snapshot.exists()) throw Object.assign(new Error('Restaurant not found'), { code: NOT_FOUND });
          transaction.update(ref, { [RestaurantFields.VALIDATED]: validated });
        });
        return { ok: true };
      } catch (error) {
        return { ok: false, code: errorCode(error) };
      }
    },
  };
}

/**
 * The source the admin pages use in the app. main.tsx starts Firebase before the first
 * render, so in the app it is always started. Only unit tests that render the routes
 * without main.tsx see it unstarted, and they then never reach a backend.
 */
export const firestoreAdminSource = createFirestoreAdminSource(() =>
  getApps().length > 0 ? getFirebase().db : null,
);
