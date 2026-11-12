import {
  collection,
  doc,
  getCountFromServer,
  onSnapshot,
  query,
  updateDoc,
  where,
  type DocumentData,
  type Firestore,
} from 'firebase/firestore';
import { Collections, RestaurantFields, VisitFields } from '../firestoreNames';
import { errorCode, UNKNOWN_ERROR_CODE } from '../core/errorCode';
import type { CountResult, MerchantRestaurant, MerchantSource, WriteResult } from './merchantSource';

/**
 * Offline, Firestore queues a write and its promise does not settle. Stop waiting
 * and report the server as unreachable, as the Android dashboard does. The queued
 * write can still reach the server later, and the restaurant listener then shows it.
 */
export const WRITE_TIMEOUT_MS = 15_000;
const TIMEOUT_CODE = 'deadline-exceeded';

/** `data` as a restaurant, or null when a field the dashboard shows is missing or of the wrong type. */
export function parseRestaurant(id: string, data: DocumentData): MerchantRestaurant | null {
  const name = data[RestaurantFields.NAME];
  const address = data[RestaurantFields.ADDRESS];
  const validated = data[RestaurantFields.VALIDATED];
  const offerActive = data[RestaurantFields.OFFER_ACTIVE];
  const offerText = data[RestaurantFields.OFFER_TEXT];
  if (
    typeof name !== 'string' ||
    typeof address !== 'string' ||
    typeof validated !== 'boolean' ||
    typeof offerActive !== 'boolean' ||
    typeof offerText !== 'string'
  ) {
    return null;
  }
  return { id, name, address, validated, offerActive, offerText };
}

async function timed<T>(work: Promise<T>, onTimeout: T): Promise<T> {
  let timer: ReturnType<typeof setTimeout> | undefined;
  const timeout = new Promise<T>((resolve) => {
    timer = setTimeout(() => resolve(onTimeout), WRITE_TIMEOUT_MS);
  });
  try {
    return await Promise.race([work, timeout]);
  } finally {
    clearTimeout(timer);
  }
}

/**
 * {@link MerchantSource} over Firestore. `getDb` is called on first use, so a missing
 * Firebase config shows as an error on the page instead of breaking the route.
 */
export function createFirestoreMerchantSource(getDb: () => Firestore): MerchantSource {
  const write = async (restaurantId: string, change: DocumentData): Promise<WriteResult> => {
    try {
      const update = updateDoc(doc(getDb(), Collections.RESTAURANTS, restaurantId), change).then(
        (): WriteResult => ({ ok: true }),
      );
      return await timed(update, { ok: false, code: TIMEOUT_CODE });
    } catch (error) {
      return { ok: false, code: errorCode(error) };
    }
  };

  return {
    watchRestaurants(ownerUid, listener) {
      try {
        // The rules let a merchant read only their own restaurants, so the query must say so.
        const restaurants = query(
          collection(getDb(), Collections.RESTAURANTS),
          where(RestaurantFields.OWNER_UID, '==', ownerUid),
        );
        return onSnapshot(
          restaurants,
          { includeMetadataChanges: true },
          (snapshot) => {
            if (snapshot.empty && snapshot.metadata.fromCache) {
              listener({ status: 'loading' });
              return;
            }
            const parsed = snapshot.docs.map((document) => parseRestaurant(document.id, document.data()));
            if (parsed.some((restaurant) => restaurant === null)) {
              listener({ status: 'error', code: UNKNOWN_ERROR_CODE });
              return;
            }
            const sorted = (parsed as MerchantRestaurant[]).sort((a, b) => a.name.localeCompare(b.name, 'fr'));
            listener({ status: 'ready', restaurants: sorted });
          },
          (error) => listener({ status: 'error', code: errorCode(error) }),
        );
      } catch (error) {
        listener({ status: 'error', code: errorCode(error) });
        return () => {};
      }
    },

    setOfferActive: (restaurantId, active) => write(restaurantId, { [RestaurantFields.OFFER_ACTIVE]: active }),

    setOfferText: (restaurantId, offerText) => write(restaurantId, { [RestaurantFields.OFFER_TEXT]: offerText }),

    async countVisits(restaurantId): Promise<CountResult> {
      try {
        const visits = query(
          collection(getDb(), Collections.VISITS),
          where(VisitFields.RESTAURANT_ID, '==', restaurantId),
        );
        const snapshot = await getCountFromServer(visits);
        return { ok: true, count: snapshot.data().count };
      } catch (error) {
        return { ok: false, code: errorCode(error) };
      }
    },
  };
}
