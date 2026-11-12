import type { CountResult, MerchantRestaurant, MerchantSource, RestaurantsUpdate, WriteResult } from './merchantSource';

interface Deferred<T> {
  readonly promise: Promise<T>;
  resolve(value: T): void;
}

function deferred<T>(): Deferred<T> {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>((answer) => {
    resolve = answer;
  });
  return { promise, resolve };
}

/**
 * A {@link MerchantSource} for the unit tests. The restaurants stay loading until
 * `emit` is called. A new listener gets the last update straight away. Writes and counts answer at once with the set result, or wait for
 * `resolveWrite` / `resolveCount` when `holdWrites` / `holdCounts` is set, like a slow server.
 */
export class FakeMerchantSource implements MerchantSource {
  private listeners = new Set<(update: RestaurantsUpdate) => void>();
  private current: RestaurantsUpdate | undefined;
  readonly watchCalls: string[] = [];
  readonly offerActiveCalls: Array<{ restaurantId: string; active: boolean }> = [];
  readonly offerTextCalls: Array<{ restaurantId: string; offerText: string }> = [];
  readonly countCalls: string[] = [];
  writeResult: WriteResult = { ok: true };
  holdWrites = false;
  holdCounts = false;
  readonly counts = new Map<string, CountResult>();
  private heldWrites: Array<Deferred<WriteResult>> = [];
  private heldCounts: Array<Deferred<CountResult>> = [];

  watchRestaurants(ownerUid: string, listener: (update: RestaurantsUpdate) => void): () => void {
    this.watchCalls.push(ownerUid);
    this.listeners.add(listener);
    if (this.current) listener(this.current);
    return () => this.listeners.delete(listener);
  }

  /** Sends `update` to the listeners. After an error they are dropped, as a Firestore listener stops. */
  emit(update: RestaurantsUpdate): void {
    this.current = update;
    this.listeners.forEach((listener) => listener(update));
    if (update.status === 'error') this.listeners.clear();
  }

  emitRestaurants(restaurants: readonly MerchantRestaurant[]): void {
    this.emit({ status: 'ready', restaurants });
  }

  get listenerCount(): number {
    return this.listeners.size;
  }

  setOfferActive(restaurantId: string, active: boolean): Promise<WriteResult> {
    this.offerActiveCalls.push({ restaurantId, active });
    return this.answerWrite();
  }

  setOfferText(restaurantId: string, offerText: string): Promise<WriteResult> {
    this.offerTextCalls.push({ restaurantId, offerText });
    return this.answerWrite();
  }

  countVisits(restaurantId: string): Promise<CountResult> {
    this.countCalls.push(restaurantId);
    if (this.holdCounts) {
      const held = deferred<CountResult>();
      this.heldCounts.push(held);
      return held.promise;
    }
    return Promise.resolve(this.counts.get(restaurantId) ?? { ok: true, count: 0 });
  }

  /** Answers the oldest held write. */
  resolveWrite(result: WriteResult): void {
    this.heldWrites.shift()?.resolve(result);
  }

  /** Answers the oldest held count. */
  resolveCount(result: CountResult): void {
    this.heldCounts.shift()?.resolve(result);
  }

  private answerWrite(): Promise<WriteResult> {
    if (!this.holdWrites) return Promise.resolve(this.writeResult);
    const held = deferred<WriteResult>();
    this.heldWrites.push(held);
    return held.promise;
  }
}

export function restaurant(overrides: Partial<MerchantRestaurant> & Pick<MerchantRestaurant, 'id'>): MerchantRestaurant {
  return {
    name: `Restaurant ${overrides.id}`,
    address: '1 rue de Test, 75001 Paris',
    validated: true,
    offerActive: true,
    offerText: 'Café offert',
    ...overrides,
  };
}
