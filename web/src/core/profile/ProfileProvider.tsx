import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react';
import { useAuth } from '../auth/authContext';
import { ProfileContext, type ProfileState } from './profileContext';
import type { ProfileResult, ProfileSource } from './profileSource';

interface ProfileProviderProps {
  readonly source: ProfileSource;
  readonly children: ReactNode;
}

/**
 * Reads the signed-in user's profile. Everything below it is mounted again for each
 * user, so no state, profile or page data carries over from the previous user.
 */
export function ProfileProvider({ source, children }: ProfileProviderProps) {
  const auth = useAuth();
  const uid = auth.status === 'signedIn' ? auth.user.uid : null;
  return (
    <UserProfileProvider key={uid ?? ''} source={source} uid={uid}>
      {children}
    </UserProfileProvider>
  );
}

interface UserProfileProviderProps extends ProfileProviderProps {
  readonly uid: string | null;
}

interface LoadedProfile {
  readonly attempt: number;
  readonly result: ProfileResult;
}

function UserProfileProvider({ source, uid, children }: UserProfileProviderProps) {
  const [attempt, setAttempt] = useState(0);
  const [loaded, setLoaded] = useState<LoadedProfile | null>(null);

  useEffect(() => {
    if (!uid) return undefined;
    let current = true;
    void source.getProfile(uid).then((result) => {
      if (current) setLoaded({ attempt, result });
    });
    return () => {
      current = false;
    };
  }, [source, uid, attempt]);

  const retry = useCallback(() => setAttempt((value) => value + 1), []);

  const state = useMemo<ProfileState>(() => {
    // A retry shows loading again until its own read is back.
    if (!uid || !loaded || loaded.attempt !== attempt) return { status: 'loading' };
    return loaded.result.ok
      ? { status: 'ready', role: loaded.result.role }
      : { status: 'error', code: loaded.result.code, retry };
  }, [uid, loaded, attempt, retry]);

  return <ProfileContext.Provider value={state}>{children}</ProfileContext.Provider>;
}
