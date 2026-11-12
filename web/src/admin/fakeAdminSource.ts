import type { AdminRestaurant, AdminSource, OwnerResult, RestaurantsResult, WriteResult } from './adminSource';

/** A restaurant for tests, pending and with an active offer unless `overrides` say otherwise. */
export function restaurant(overrides: Partial<AdminRestaurant> & Pick<AdminRestaurant, 'id'>): AdminRestaurant {
  return {
    ownerUid: 'owner-1',
    name: `Restaurant ${overrides.id}`,
    address: '1 rue de Test, 75001 Paris',
    parkingInfo: 'stationnement souvent disponible',
    offerText: 'Café offert',
    offerActive: true,
    validated: false,
    createdAt: new Date('2026-03-15T12:00:00Z'),
    ...overrides,
  };
}

interface PendingWrite {
  readonly id: string;
  readonly validated: boolean;
  answer(result: WriteResult): void;
}

/**
 * An {@link AdminSource} the test drives. The listener gets nothing until `emit`.
 * Owners answer from `owners`, or stay pending. Writes stay pending until `answerWrite`,
 * and a successful one updates the restaurant and notifies the listener, like Firestore.
 */
export class FakeAdminSource implements AdminSource {
  private listeners = new Set<(result: RestaurantsResult) => void>();
  private restaurants: AdminRestaurant[] = [];
  readonly owners = new Map<string, OwnerResult>();
  readonly ownerCalls: string[] = [];
  private pendingWrites: PendingWrite[] = [];
  /** Every `setValidated` call, answered or not. */
  readonly writeCalls: Array<{ id: string; validated: boolean }> = [];
  watchCount = 0;

  watchRestaurants(listener: (result: RestaurantsResult) => void): () => void {
    this.watchCount += 1;
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  }

  get listenerCount(): number {
    return this.listeners.size;
  }

  emit(restaurants: AdminRestaurant[], fromCache = false): void {
    this.restaurants = restaurants;
    this.notify({ ok: true, restaurants, fromCache });
  }

  fail(code: string): void {
    this.notify({ ok: false, code });
  }

  getOwner(uid: string): Promise<OwnerResult> {
    this.ownerCalls.push(uid);
    const result = this.owners.get(uid);
    return result ? Promise.resolve(result) : new Promise(() => undefined);
  }

  setValidated(id: string, validated: boolean): Promise<WriteResult> {
    this.writeCalls.push({ id, validated });
    return new Promise((resolve) => {
      this.pendingWrites.push({
        id,
        validated,
        answer: (result) => {
          if (result.ok) {
            this.emit(this.restaurants.map((item) => (item.id === id ? { ...item, validated } : item)));
          }
          resolve(result);
        },
      });
    });
  }

  /** Answers the oldest pending write. */
  answerWrite(result: WriteResult): void {
    const write = this.pendingWrites.shift();
    if (!write) throw new Error('No pending write');
    write.answer(result);
  }

  private notify(result: RestaurantsResult): void {
    this.listeners.forEach((listener) => listener(result));
  }
}
