/** A restaurant as the admin list shows it. Missing or malformed fields are read as empty. */
export interface AdminRestaurant {
  readonly id: string;
  readonly ownerUid: string;
  readonly name: string;
  readonly address: string;
  readonly parkingInfo: string;
  readonly offerText: string;
  readonly offerActive: boolean;
  readonly validated: boolean;
  /** Null while the server timestamp of a new restaurant is not known yet. */
  readonly createdAt: Date | null;
}

/** The `name` and `email` of a restaurant owner's `users/{uid}` profile. */
export interface Owner {
  readonly name: string;
  readonly email: string;
}

/**
 * Every restaurant, on each change. `fromCache` is true when the list could not be
 * confirmed by the server, for example offline.
 */
export type RestaurantsResult =
  | { readonly ok: true; readonly restaurants: readonly AdminRestaurant[]; readonly fromCache: boolean }
  | { readonly ok: false; readonly code: string };

/** `owner` is null when the profile does not exist. */
export type OwnerResult = { readonly ok: true; readonly owner: Owner | null } | { readonly ok: false; readonly code: string };

export type WriteResult = { readonly ok: true } | { readonly ok: false; readonly code: string };

/**
 * What the admin page reads and writes. Firestore in the app, a fake in the unit tests.
 * Expected failures are values with a Firestore error code, never exceptions.
 */
export interface AdminSource {
  /** Calls `listener` with every restaurant, then on every change. Returns the unsubscribe. */
  watchRestaurants(listener: (result: RestaurantsResult) => void): () => void;
  /** Reads the `users/{uid}` profile of a restaurant owner. */
  getOwner(uid: string): Promise<OwnerResult>;
  /** Writes only the `validated` field of `restaurants/{id}`. */
  setValidated(id: string, validated: boolean): Promise<WriteResult>;
}

export type RestaurantFilter = 'all' | 'pending' | 'validated';

/**
 * Pending restaurants first, then validated ones. Within each group, the oldest first,
 * so the restaurant waiting the longest is at the top. Unknown dates go last.
 */
export function sortRestaurants(restaurants: readonly AdminRestaurant[]): AdminRestaurant[] {
  return [...restaurants].sort((a, b) => {
    if (a.validated !== b.validated) return a.validated ? 1 : -1;
    const aTime = a.createdAt?.getTime() ?? Number.POSITIVE_INFINITY;
    const bTime = b.createdAt?.getTime() ?? Number.POSITIVE_INFINITY;
    if (aTime !== bTime) return aTime < bTime ? -1 : 1;
    return a.name.localeCompare(b.name, 'fr') || a.id.localeCompare(b.id);
  });
}

/** The restaurants that `filter` keeps. */
export function filterRestaurants(
  restaurants: readonly AdminRestaurant[],
  filter: RestaurantFilter,
): AdminRestaurant[] {
  switch (filter) {
    case 'all':
      return [...restaurants];
    case 'pending':
      return restaurants.filter((restaurant) => !restaurant.validated);
    case 'validated':
      return restaurants.filter((restaurant) => restaurant.validated);
  }
}
