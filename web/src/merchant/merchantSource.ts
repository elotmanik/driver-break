/** A restaurant as the merchant dashboard shows it. Location and parking stay in the Android app. */
export interface MerchantRestaurant {
  readonly id: string;
  readonly name: string;
  readonly address: string;
  readonly validated: boolean;
  readonly offerActive: boolean;
  readonly offerText: string;
}

/**
 * The merchant's restaurants. `loading` until the server has answered: an empty
 * cache is never taken for "no restaurant".
 */
export type RestaurantsUpdate =
  | { readonly status: 'loading' }
  | { readonly status: 'ready'; readonly restaurants: readonly MerchantRestaurant[] }
  | { readonly status: 'error'; readonly code: string };

/** An expected failure is a value, never an exception. `code` is a Firebase error code. */
export type WriteResult = { readonly ok: true } | { readonly ok: false; readonly code: string };

export type CountResult = { readonly ok: true; readonly count: number } | { readonly ok: false; readonly code: string };

/** Where the merchant dashboard reads and writes. Firestore in the app, a fake in the unit tests. */
export interface MerchantSource {
  /** Calls `listener` with the restaurants of `ownerUid`, then on every change. Returns the unsubscribe. */
  watchRestaurants(ownerUid: string, listener: (update: RestaurantsUpdate) => void): () => void;
  /** Changes only `offerActive`. */
  setOfferActive(restaurantId: string, active: boolean): Promise<WriteResult>;
  /** Changes only `offerText`. The caller validates the line first, with `validateOfferText`. */
  setOfferText(restaurantId: string, offerText: string): Promise<WriteResult>;
  /** The number of visits of the restaurant, from an aggregate count. No visit document is read. */
  countVisits(restaurantId: string): Promise<CountResult>;
}
