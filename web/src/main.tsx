import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import App from './App';
import { createFirebaseAuthSource } from './core/auth/firebaseAuthSource';
import { createFirestoreProfileSource } from './core/profile/firestoreProfileSource';
import { getFirebase } from './firebase';

// Fail at start-up, not on the first sign-in, when the Firebase config is missing.
const { auth, db } = getFirebase();
const authSource = createFirebaseAuthSource(auth);
const profileSource = createFirestoreProfileSource(db);

const root = document.getElementById('root');
if (!root) {
  throw new Error('Missing #root element in index.html');
}

createRoot(root).render(
  <StrictMode>
    <App authSource={authSource} profileSource={profileSource} />
  </StrictMode>,
);
