import type { ReactNode } from 'react';
import { Navigate } from 'react-router';
import { UserRoles } from '../../firestoreNames';
import { Messages } from '../ui/messages';
import { ProfileGate } from './ProfileGate';
import type { UserRole } from './profileSource';

/** The home route of each role that has one on the web. */
const roleHomes: Readonly<Partial<Record<UserRole, string>>> = {
  [UserRoles.ADMIN]: '/admin',
  [UserRoles.MERCHANT]: '/merchant',
};

/** `/`: sends the admin and merchants to their pages, and tells everyone else to use the app. */
export function RoleRedirect() {
  return (
    <ProfileGate>
      {(role) => {
        const home = role ? roleHomes[role] : undefined;
        return home ? <Navigate to={home} replace /> : <NoWebAccess />;
      }}
    </ProfileGate>
  );
}

interface RequireRoleProps {
  readonly role: UserRole;
  readonly children: ReactNode;
}

/** Renders `children` for `role` only. Any other user goes back to `/`, which follows their role. */
export function RequireRole({ role, children }: RequireRoleProps) {
  return <ProfileGate>{(actual) => (actual === role ? children : <Navigate to="/" replace />)}</ProfileGate>;
}

/** For drivers and users without a profile: the dashboard is not for them. */
export function NoWebAccess() {
  return (
    <section className="panel">
      <h1>{Messages.NO_WEB_ACCESS_TITLE}</h1>
      <p>{Messages.NO_WEB_ACCESS}</p>
    </section>
  );
}
