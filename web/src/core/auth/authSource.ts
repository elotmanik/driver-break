/** The signed-in Firebase user, reduced to what the dashboard needs. */
export interface AuthUser {
  readonly uid: string;
  readonly email: string | null;
}

/** An expected failure is a value, never an exception. `code` is a Firebase error code. */
export type AuthResult = { readonly ok: true } | { readonly ok: false; readonly code: string };

/**
 * Where the dashboard's sign-in state comes from. Firebase Auth in the app,
 * a fake in the unit tests.
 */
export interface AuthSource {
  /** Calls `listener` with the current user, then on every change. Returns the unsubscribe. */
  onUserChanged(listener: (user: AuthUser | null) => void): () => void;
  signIn(email: string, password: string): Promise<AuthResult>;
  signOut(): Promise<AuthResult>;
}
