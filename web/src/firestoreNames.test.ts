// @vitest-environment node
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import * as functionsNames from '../../functions/src/firestoreNames';
import { Collections, RestaurantFields, UserFields, UserRoles, VisitFields } from './firestoreNames';

const repoRoot = fileURLToPath(new URL('../..', import.meta.url));
const kotlinDir = resolve(repoRoot, 'app/src/main/kotlin/com/elotmanik/driverbreak/core');

/** The string constants of each `object` in FirestoreNames.kt, by object name. */
function kotlinObjects(): Map<string, string[]> {
  const source = readFileSync(resolve(kotlinDir, 'firebase/FirestoreNames.kt'), 'utf8');
  const objects = new Map<string, string[]>();
  for (const match of source.matchAll(/object (\w+) \{([\s\S]*?)\n\}/g)) {
    // Literal values only: interpolated paths such as "$LOCATION.$LOCATION_GEOHASH" are derived.
    const values = [...match[2].matchAll(/const val \w+ = "([^"$]*)"/g)].map((value) => value[1]);
    objects.set(match[1], values);
  }
  return objects;
}

/** The Firestore values of the UserRole enum in UserRole.kt. */
function kotlinRoles(): string[] {
  const source = readFileSync(resolve(kotlinDir, 'model/UserRole.kt'), 'utf8');
  return [...source.matchAll(/^\s+[A-Z_]+\("([^"]+)"\)/gm)].map((match) => match[1]);
}

const sorted = (values: Iterable<string>) => [...values].sort();

describe('firestoreNames', () => {
  it('holds the collection and field names from ARCHITECTURE.md', () => {
    expect(Collections).toEqual({ USERS: 'users', RESTAURANTS: 'restaurants', VISITS: 'visits' });
    expect(UserFields).toEqual({
      UID: 'uid',
      ROLE: 'role',
      NAME: 'name',
      EMAIL: 'email',
      QR_TOKEN: 'qrToken',
      QR_TOKEN_ISSUED_AT: 'qrTokenIssuedAt',
      CREATED_AT: 'createdAt',
    });
    expect(UserRoles).toEqual({ DRIVER: 'driver', MERCHANT: 'merchant', ADMIN: 'admin' });
    expect(RestaurantFields).toEqual({
      ID: 'id',
      OWNER_UID: 'ownerUid',
      NAME: 'name',
      ADDRESS: 'address',
      LOCATION: 'location',
      GEOPOINT: 'geopoint',
      GEOHASH: 'geohash',
      PARKING_INFO: 'parkingInfo',
      OFFER_TEXT: 'offerText',
      OFFER_ACTIVE: 'offerActive',
      VALIDATED: 'validated',
      CREATED_AT: 'createdAt',
    });
    expect(VisitFields).toEqual({
      ID: 'id',
      DRIVER_UID: 'driverUid',
      RESTAURANT_ID: 'restaurantId',
      SCANNED_AT: 'scannedAt',
      SCANNED_BY_UID: 'scannedByUid',
    });
  });

  it('matches functions/src/firestoreNames.ts', () => {
    expect({ Collections, UserFields, UserRoles, RestaurantFields, VisitFields }).toEqual({ ...functionsNames });
  });

  it('matches the Android app names', () => {
    const kotlin = kotlinObjects();

    expect(sorted(kotlin.get('FirestoreCollections') ?? [])).toEqual(sorted(Object.values(Collections)));
    expect(sorted(kotlin.get('UserFields') ?? [])).toEqual(sorted(Object.values(UserFields)));
    expect(sorted(kotlin.get('RestaurantFields') ?? [])).toEqual(sorted(Object.values(RestaurantFields)));
    expect(sorted(kotlin.get('VisitFields') ?? [])).toEqual(sorted(Object.values(VisitFields)));
    expect(sorted(kotlinRoles())).toEqual(sorted(Object.values(UserRoles)));
  });
});
