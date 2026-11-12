import { useEffect, useMemo, useState, type ReactNode } from 'react';
import { AuthContext, type AuthContextValue, type AuthState } from './authContext';
import type { AuthSource, AuthUser } from './authSource';

interface AuthProviderProps {
  readonly source: AuthSource;
  readonly children: ReactNode;
}

/** Follows the Firebase Auth user and exposes sign-in and sign-out. */
export function AuthProvider({ source, children }: AuthProviderProps) {
  // undefined until the source reports the first user, or none.
  const [user, setUser] = useState<AuthUser | null | undefined>(undefined);

  useEffect(() => source.onUserChanged(setUser), [source]);

  const value = useMemo<AuthContextValue>(() => {
    const state: AuthState =
      user === undefined ? { status: 'loading' } : user ? { status: 'signedIn', user } : { status: 'signedOut' };
    return {
      ...state,
      signIn: (email, password) => source.signIn(email, password),
      signOut: () => source.signOut(),
    };
  }, [source, user]);

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}
