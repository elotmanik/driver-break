import { BrowserRouter } from 'react-router';
import { AuthProvider } from './core/auth/AuthProvider';
import type { AuthSource } from './core/auth/authSource';
import { ProfileProvider } from './core/profile/ProfileProvider';
import type { ProfileSource } from './core/profile/profileSource';
import './core/ui/ui.css';
import { AppRoutes } from './routes';

export interface AppProps {
  readonly authSource: AuthSource;
  readonly profileSource: ProfileSource;
}

/** The router, with the sign-in state and the signed-in user's profile. */
export default function App({ authSource, profileSource }: AppProps) {
  return (
    <BrowserRouter>
      <AuthProvider source={authSource}>
        <ProfileProvider source={profileSource}>
          <AppRoutes />
        </ProfileProvider>
      </AuthProvider>
    </BrowserRouter>
  );
}
