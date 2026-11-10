/**
 * Firestore collection and field names, as defined in ARCHITECTURE.md.
 * Mirrors the app's core/firebase/FirestoreNames.kt and functions/src/firestoreNames.ts.
 * firestoreNames.test.ts fails when they drift apart.
 */
export const Collections = {
  USERS: 'users',
  RESTAURANTS: 'restaurants',
  VISITS: 'visits',
} as const;

export const UserFields = {
  UID: 'uid',
  ROLE: 'role',
  NAME: 'name',
  EMAIL: 'email',
  QR_TOKEN: 'qrToken',
  QR_TOKEN_ISSUED_AT: 'qrTokenIssuedAt',
  CREATED_AT: 'createdAt',
} as const;

export const UserRoles = {
  DRIVER: 'driver',
  MERCHANT: 'merchant',
  ADMIN: 'admin',
} as const;

export const RestaurantFields = {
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
} as const;

export const VisitFields = {
  ID: 'id',
  DRIVER_UID: 'driverUid',
  RESTAURANT_ID: 'restaurantId',
  SCANNED_AT: 'scannedAt',
  SCANNED_BY_UID: 'scannedByUid',
} as const;
