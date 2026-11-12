import type { ReactNode } from 'react';
import { ErrorState, LoadingState } from '../ui/StatusViews';
import { Messages, profileErrorMessage } from '../ui/messages';
import { useProfile } from './profileContext';
import type { UserRole } from './profileSource';

interface ProfileGateProps {
  /** Rendered once the profile is read. `role` is null without a profile or a known role. */
  readonly children: (role: UserRole | null) => ReactNode;
}

/** Shows loading or the profile error, and only renders `children` with a read profile. */
export function ProfileGate({ children }: ProfileGateProps) {
  const profile = useProfile();
  switch (profile.status) {
    case 'loading':
      return <LoadingState />;
    case 'error':
      return (
        <ErrorState
          title={Messages.PROFILE_ERROR_TITLE}
          message={profileErrorMessage(profile.code)}
          onRetry={profile.retry}
        />
      );
    case 'ready':
      return children(profile.role);
  }
}
