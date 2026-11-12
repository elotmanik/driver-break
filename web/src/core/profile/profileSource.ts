import { UserRoles } from '../../firestoreNames';

export type UserRole = (typeof UserRoles)[keyof typeof UserRoles];

/**
 * The caller's `users/{uid}` profile, read from the server. `role` is null when the
 * document is missing or holds no known role. An unreachable server is an error,
 * never a profile from the cache.
 */
export type ProfileResult =
  | { readonly ok: true; readonly role: UserRole | null }
  | { readonly ok: false; readonly code: string };

/** Where the profile comes from. Firestore in the app, a fake in the unit tests. */
export interface ProfileSource {
  getProfile(uid: string): Promise<ProfileResult>;
}

const knownRoles: readonly unknown[] = Object.values(UserRoles);

/** `value` as a role, or null when it is not one of {@link UserRoles}. */
export function parseRole(value: unknown): UserRole | null {
  return knownRoles.includes(value) ? (value as UserRole) : null;
}
