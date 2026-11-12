import { Timestamp } from 'firebase/firestore';
import { loadErrorMessage, writeErrorMessage } from './adminMessages';
import { createFirestoreAdminSource, parseOwner, parseRestaurant } from './firestoreAdminSource';

describe('parseRestaurant', () => {
  it('reads every field the admin list shows', () => {
    const createdAt = new Date('2026-03-15T12:00:00Z');

    expect(
      parseRestaurant('r1', {
        id: 'r1',
        ownerUid: 'owner-1',
        name: 'Chez Test',
        address: '1 rue de Test',
        parkingInfo: 'parking facile',
        offerText: 'Café offert',
        offerActive: true,
        validated: true,
        createdAt: Timestamp.fromDate(createdAt),
        location: { geohash: 'u09tvw0f6s' },
      }),
    ).toEqual({
      id: 'r1',
      ownerUid: 'owner-1',
      name: 'Chez Test',
      address: '1 rue de Test',
      parkingInfo: 'parking facile',
      offerText: 'Café offert',
      offerActive: true,
      validated: true,
      createdAt,
    });
  });

  it('reads missing or malformed fields as empty, pending and without a date', () => {
    expect(parseRestaurant('r2', { name: 42, validated: 'true', offerActive: 1, createdAt: null })).toEqual({
      id: 'r2',
      ownerUid: '',
      name: '',
      address: '',
      parkingInfo: '',
      offerText: '',
      offerActive: false,
      validated: false,
      createdAt: null,
    });
  });
});

describe('parseOwner', () => {
  it('reads the name and email, and nothing else', () => {
    expect(parseOwner({ name: 'Marie', email: 'marie@example.com', role: 'merchant', qrToken: 'secret' })).toEqual({
      name: 'Marie',
      email: 'marie@example.com',
    });
  });
});

describe('createFirestoreAdminSource before Firebase is started', () => {
  const source = createFirestoreAdminSource(() => null);

  it('never reports a list, so the page keeps loading instead of reaching a backend', () => {
    const listener = vi.fn();

    source.watchRestaurants(listener)();

    expect(listener).not.toHaveBeenCalled();
  });

  it('returns failures as values for reads and writes', async () => {
    await expect(source.getOwner('owner-1')).resolves.toEqual({ ok: false, code: 'unknown' });
    await expect(source.setValidated('r1', true)).resolves.toEqual({ ok: false, code: 'unknown' });
  });
});

describe('error messages', () => {
  it.each(['unavailable', 'deadline-exceeded'])('tell the admin to check the connection on %s', (code) => {
    expect(loadErrorMessage(code)).toContain('Vérifiez votre connexion Internet');
    expect(writeErrorMessage(code)).toContain("Hors ligne : la modification n'a pas été enregistrée.");
  });

  it('tell the admin to sign in again with the admin account on permission-denied', () => {
    expect(loadErrorMessage('permission-denied')).toContain('reconnectez-vous avec le compte administrateur');
    expect(writeErrorMessage('permission-denied')).toContain('reconnectez-vous avec le compte administrateur');
  });

  it('fall back to a generic French message without technical details', () => {
    expect(loadErrorMessage('internal')).toBe('Impossible de lire les restaurants. Réessayez dans quelques instants.');
    expect(writeErrorMessage('unknown')).toBe(
      "La modification n'a pas été enregistrée. Réessayez dans quelques instants.",
    );
  });
});
