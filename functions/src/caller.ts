import { getFirestore } from 'firebase-admin/firestore';
import { CallableRequest, HttpsError } from 'firebase-functions/v2/https';
import { Collections, UserFields } from './firestoreNames';

/**
 * Checks the caller is signed in and has the given role in their `users`
 * profile. Cloud Functions bypass the security rules, so every function checks
 * the caller itself (see SECURITY.md). Returns the caller's uid.
 */
export async function requireRole(request: CallableRequest<unknown>, role: string): Promise<string> {
  const uid = request.auth?.uid;
  if (!uid) {
    throw new HttpsError('unauthenticated', 'Sign in first.');
  }
  const profile = await getFirestore().collection(Collections.USERS).doc(uid).get();
  if (profile.get(UserFields.ROLE) !== role) {
    throw new HttpsError('permission-denied', `Only a ${role} can do this.`);
  }
  return uid;
}
