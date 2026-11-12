import { doc, getDocFromServer, type Firestore } from 'firebase/firestore';
import { Collections, UserFields } from '../../firestoreNames';
import { errorCode } from '../errorCode';
import { parseRole, type ProfileSource } from './profileSource';

/**
 * {@link ProfileSource} over Firestore. It always reads from the server, so a cached
 * copy (another user's, or an old role) never decides which page is shown.
 */
export function createFirestoreProfileSource(db: Firestore): ProfileSource {
  return {
    async getProfile(uid) {
      try {
        const snapshot = await getDocFromServer(doc(db, Collections.USERS, uid));
        return { ok: true, role: snapshot.exists() ? parseRole(snapshot.get(UserFields.ROLE)) : null };
      } catch (error) {
        return { ok: false, code: errorCode(error) };
      }
    },
  };
}
