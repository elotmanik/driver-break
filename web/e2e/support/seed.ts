import { FieldValue, GeoPoint } from 'firebase-admin/firestore';
import { Collections, RestaurantFields, UserFields, UserRoles } from '../../src/firestoreNames';
import { adminAuth, adminDb } from './emulators';

export type UserRole = (typeof UserRoles)[keyof typeof UserRoles];

export interface SeededUser {
  readonly uid: string;
  readonly email: string;
  readonly password: string;
  readonly role: UserRole;
}

let counter = 0;
const nextId = (prefix: string) => `${prefix}-${Date.now()}-${++counter}`;

/** Creates an Auth account with email and password, and its `users` profile. */
export async function seedUser(
  role: UserRole,
  overrides: { email?: string; password?: string; name?: string } = {},
): Promise<SeededUser> {
  const email = overrides.email ?? `${nextId(role)}@example.com`;
  const password = overrides.password ?? 'password123';
  const name = overrides.name ?? `Test ${role}`;
  const { uid } = await adminAuth().createUser({ email, password, displayName: name });
  await adminDb()
    .collection(Collections.USERS)
    .doc(uid)
    .set({
      [UserFields.UID]: uid,
      [UserFields.ROLE]: role,
      [UserFields.NAME]: name,
      [UserFields.EMAIL]: email,
      [UserFields.CREATED_AT]: FieldValue.serverTimestamp(),
    });
  return { uid, email, password, role };
}

export interface RestaurantSeed {
  readonly ownerUid: string;
  readonly name?: string;
  readonly address?: string;
  readonly latitude?: number;
  readonly longitude?: number;
  readonly parkingInfo?: string;
  readonly offerText?: string;
  readonly offerActive?: boolean;
  readonly validated?: boolean;
}

/** Creates a restaurant with every field the app writes. Defaults to not validated, offer on. */
export async function seedRestaurant(seed: RestaurantSeed): Promise<string> {
  const id = nextId('restaurant');
  const latitude = seed.latitude ?? 48.8566;
  const longitude = seed.longitude ?? 2.3522;
  await adminDb()
    .collection(Collections.RESTAURANTS)
    .doc(id)
    .set({
      [RestaurantFields.ID]: id,
      [RestaurantFields.OWNER_UID]: seed.ownerUid,
      [RestaurantFields.NAME]: seed.name ?? 'Chez Test',
      [RestaurantFields.ADDRESS]: seed.address ?? '1 rue de Test, 75001 Paris',
      [RestaurantFields.LOCATION]: {
        [RestaurantFields.GEOPOINT]: new GeoPoint(latitude, longitude),
        [RestaurantFields.GEOHASH]: geohash(latitude, longitude),
      },
      [RestaurantFields.PARKING_INFO]: seed.parkingInfo ?? 'stationnement souvent disponible',
      [RestaurantFields.OFFER_TEXT]: seed.offerText ?? 'Café offert',
      [RestaurantFields.OFFER_ACTIVE]: seed.offerActive ?? true,
      [RestaurantFields.VALIDATED]: seed.validated ?? false,
      [RestaurantFields.CREATED_AT]: FieldValue.serverTimestamp(),
    });
  return id;
}

const BASE32 = '0123456789bcdefghjkmnpqrstuvwxyz';

/**
 * Geohash exactly as core/geo/Geo.kt encodes it for the driver search. Like Geo.kt, a
 * coordinate exactly on a cell split goes to the lower half, so (0, 0) is 7zzzzzzzzz.
 */
export function geohash(latitude: number, longitude: number, precision = 10): string {
  let latRange = [-90, 90];
  let lonRange = [-180, 180];
  let hash = '';
  let bits = 0;
  let value = 0;
  let evenBit = true;
  while (hash.length < precision) {
    const range = evenBit ? lonRange : latRange;
    const coordinate = evenBit ? longitude : latitude;
    const mid = (range[0] + range[1]) / 2;
    value <<= 1;
    if (coordinate > mid) {
      value |= 1;
      if (evenBit) lonRange = [mid, range[1]];
      else latRange = [mid, range[1]];
    } else if (evenBit) {
      lonRange = [range[0], mid];
    } else {
      latRange = [range[0], mid];
    }
    evenBit = !evenBit;
    if (++bits === 5) {
      hash += BASE32[value];
      bits = 0;
      value = 0;
    }
  }
  return hash;
}
