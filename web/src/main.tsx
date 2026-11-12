import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import App from './App';
import { getFirebase } from './firebase';

// Fail at start-up, not on the first sign-in, when the Firebase config is missing.
getFirebase();

const root = document.getElementById('root');
if (!root) {
  throw new Error('Missing #root element in index.html');
}

createRoot(root).render(
  <StrictMode>
    <App />
  </StrictMode>,
);
