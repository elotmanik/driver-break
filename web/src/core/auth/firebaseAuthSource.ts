import { onAuthStateChanged, signInWithEmailAndPassword, signOut, type Auth } from 'firebase/auth';
import { errorCode } from '../errorCode';
import type { AuthResult, AuthSource } from './authSource';

/** {@link AuthSource} over Firebase Auth, with email and password sign-in. */
export function createFirebaseAuthSource(auth: Auth): AuthSource {
  const attempt = async (action: () => Promise<unknown>): Promise<AuthResult> => {
    try {
      await action();
      return { ok: true };
    } catch (error) {
      return { ok: false, code: errorCode(error) };
    }
  };

  return {
    onUserChanged: (listener) =>
      onAuthStateChanged(auth, (user) => listener(user ? { uid: user.uid, email: user.email } : null)),
    signIn: (email, password) => attempt(() => signInWithEmailAndPassword(auth, email, password)),
    signOut: () => attempt(() => signOut(auth)),
  };
}
