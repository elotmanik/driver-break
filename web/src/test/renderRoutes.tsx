import { render } from '@testing-library/react';
import { MemoryRouter, useLocation } from 'react-router';
import { AuthProvider } from '../core/auth/AuthProvider';
import { ProfileProvider } from '../core/profile/ProfileProvider';
import { AppRoutes } from '../routes';
import type { FakeAuthSource, FakeProfileSource } from './fakes';

// A test helper, never hot-reloaded, so it can sit next to the render function.
// eslint-disable-next-line react-refresh/only-export-components
function CurrentPath() {
  return <div data-testid="path">{useLocation().pathname}</div>;
}

/** Renders the dashboard routes at `path`, with fake sources and the current path in `data-testid="path"`. */
export function renderRoutes(path: string, auth: FakeAuthSource, profiles: FakeProfileSource) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <AuthProvider source={auth}>
        <ProfileProvider source={profiles}>
          <AppRoutes />
          <CurrentPath />
        </ProfileProvider>
      </AuthProvider>
    </MemoryRouter>,
  );
}
