import { Navigate, Outlet } from 'react-router';
import { LoadingState } from '../ui/StatusViews';
import { useAuth } from './authContext';

/** Renders the nested routes for a signed-in user, and sends anyone else to `/sign-in`. */
export function RequireSignedIn() {
  const auth = useAuth();
  if (auth.status === 'loading') return <LoadingState />;
  if (auth.status === 'signedOut') return <Navigate to="/sign-in" replace />;
  return <Outlet />;
}
