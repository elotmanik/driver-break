import { useState } from 'react';
import { Outlet } from 'react-router';
import { useAuth } from '../auth/authContext';
import { Messages } from './messages';

/** Header with the signed-in user's email and a sign-out button, above the page. */
export function SignedInLayout() {
  const auth = useAuth();
  const [signOutFailed, setSignOutFailed] = useState(false);
  const [signingOut, setSigningOut] = useState(false);

  const handleSignOut = async () => {
    setSigningOut(true);
    setSignOutFailed(false);
    const result = await auth.signOut();
    // On success the guard leaves this layout for /sign-in.
    if (!result.ok) {
      setSigningOut(false);
      setSignOutFailed(true);
    }
  };

  return (
    <>
      <header className="header">
        <span className="brand">{Messages.APP_NAME}</span>
        {auth.status === 'signedIn' && <span className="email">{auth.user.email}</span>}
        <button type="button" onClick={() => void handleSignOut()} disabled={signingOut}>
          {Messages.SIGN_OUT}
        </button>
      </header>
      {signOutFailed && (
        <p role="alert" className="banner">
          {Messages.SIGN_OUT_FAILED}
        </p>
      )}
      <main className="content">
        <Outlet />
      </main>
    </>
  );
}
