import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import type { AdminRestaurant, AdminSource, OwnerResult } from './adminSource';

export type RestaurantsState =
  | { readonly status: 'loading' }
  | { readonly status: 'ready'; readonly restaurants: readonly AdminRestaurant[]; readonly fromCache: boolean }
  | { readonly status: 'error'; readonly code: string; retry(): void };

interface Received {
  readonly attempt: number;
  readonly state: RestaurantsState;
}

/** Every restaurant, kept up to date by the source's listener. A retry listens again. */
export function useRestaurants(source: AdminSource): RestaurantsState {
  const [attempt, setAttempt] = useState(0);
  const [received, setReceived] = useState<Received | null>(null);
  const retry = useCallback(() => setAttempt((value) => value + 1), []);

  useEffect(
    () =>
      source.watchRestaurants((result) =>
        setReceived({
          attempt,
          state: result.ok
            ? { status: 'ready', restaurants: result.restaurants, fromCache: result.fromCache }
            : { status: 'error', code: result.code, retry },
        }),
      ),
    [source, attempt, retry],
  );

  // A retry shows loading again until its own listener answers.
  return !received || received.attempt !== attempt ? { status: 'loading' } : received.state;
}

/** An owner not read yet is missing from the map. */
export type Owners = ReadonlyMap<string, OwnerResult>;

/** Reads the profile of each owner once, however many restaurants they have. */
export function useOwners(source: AdminSource, uids: readonly string[]): Owners {
  const [owners, setOwners] = useState<Owners>(new Map());
  const requested = useRef(new Set<string>());
  // A stable key, so a new array with the same owners does not read them again.
  const key = useMemo(() => [...new Set(uids)].sort().join('\n'), [uids]);

  useEffect(() => {
    for (const uid of key ? key.split('\n') : []) {
      if (requested.current.has(uid)) continue;
      requested.current.add(uid);
      // No cancel on cleanup: each owner is read only once, so its answer is always kept.
      void source.getOwner(uid).then((result) => {
        // A failed read is tried again the next time the owners in the list change.
        if (!result.ok) requested.current.delete(uid);
        setOwners((previous) => new Map(previous).set(uid, result));
      });
    }
  }, [source, key]);

  return owners;
}
