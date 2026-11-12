import { useState, type FormEvent } from 'react';
import { Navigate } from 'react-router';
import { LoadingState } from '../ui/StatusViews';
import { Messages, signInErrorMessage } from '../ui/messages';
import { useAuth } from './authContext';

/** Email and password sign-in. A signed-in user goes on to `/`, which follows the role. */
export function SignInPage() {
  const auth = useAuth();
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  if (auth.status === 'loading') return <LoadingState />;
  if (auth.status === 'signedIn') return <Navigate to="/" replace />;

  const handleSubmit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setSubmitting(true);
    setErrorMessage(null);
    const result = await auth.signIn(email.trim(), password);
    // On success this page is replaced; only a failure needs the form again.
    if (!result.ok) {
      setSubmitting(false);
      setPassword('');
      setErrorMessage(signInErrorMessage(result.code));
    }
  };

  return (
    <main className="panel">
      <h1>{Messages.SIGN_IN_TITLE}</h1>
      <form className="form" onSubmit={(event) => void handleSubmit(event)} noValidate>
        <label>
          {Messages.SIGN_IN_EMAIL}
          <input
            type="email"
            name="email"
            autoComplete="username"
            required
            value={email}
            onChange={(event) => setEmail(event.target.value)}
          />
        </label>
        <label>
          {Messages.SIGN_IN_PASSWORD}
          <input
            type="password"
            name="password"
            autoComplete="current-password"
            required
            value={password}
            onChange={(event) => setPassword(event.target.value)}
          />
        </label>
        {errorMessage && (
          <p role="alert" className="error">
            {errorMessage}
          </p>
        )}
        <button type="submit" disabled={submitting}>
          {submitting ? Messages.SIGN_IN_SUBMITTING : Messages.SIGN_IN_SUBMIT}
        </button>
      </form>
    </main>
  );
}
