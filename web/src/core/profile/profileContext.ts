import { createContext, useContext } from 'react';
import type { UserRole } from './profileSource';

/**
 * The signed-in user's profile. `role` is null for a user without a profile or
 * with no known role. Signed out, the state stays `loading`: the guards redirect first.
 */
export type ProfileState =
  | { readonly status: 'loading' }
  | { readonly status: 'ready'; readonly role: UserRole | null }
  | { readonly status: 'error'; readonly code: string; retry(): void };

export const ProfileContext = createContext<ProfileState | null>(null);

/** The current user's profile. Only inside a `ProfileProvider`. */
export function useProfile(): ProfileState {
  const value = useContext(ProfileContext);
  if (!value) {
    throw new Error('useProfile must be used inside a ProfileProvider');
  }
  return value;
}
