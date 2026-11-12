import { createContext, useContext } from 'react';
import type { AuthResult, AuthUser } from './authSource';

/** Loading until Firebase Auth has restored or ruled out a session. */
export type AuthState =
  | { readonly status: 'loading' }
  | { readonly status: 'signedOut' }
  | { readonly status: 'signedIn'; readonly user: AuthUser };

export type AuthContextValue = AuthState & {
  signIn(email: string, password: string): Promise<AuthResult>;
  signOut(): Promise<AuthResult>;
};

export const AuthContext = createContext<AuthContextValue | null>(null);

/** The sign-in state and actions. Only inside an `AuthProvider`. */
export function useAuth(): AuthContextValue {
  const value = useContext(AuthContext);
  if (!value) {
    throw new Error('useAuth must be used inside an AuthProvider');
  }
  return value;
}
