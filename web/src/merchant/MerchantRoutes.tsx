import { Navigate, Route, Routes } from 'react-router';
import { useAuth } from '../core/auth/authContext';
import { Messages } from '../core/ui/messages';
import { getFirebase } from '../firebase';
import { createFirestoreMerchantSource } from './firestoreMerchantSource';
import { MerchantDashboard } from './MerchantDashboard';
import type { MerchantSource } from './merchantSource';
import './merchant.css';

let firestoreSource: MerchantSource | undefined;

/** The Firestore source, created once. Firebase itself starts on its first read. */
function defaultSource(): MerchantSource {
  firestoreSource ??= createFirestoreMerchantSource(() => getFirebase().db);
  return firestoreSource;
}

interface MerchantRoutesProps {
  /** Where the pages read and write. Firestore unless a test passes a fake. */
  readonly source?: MerchantSource;
}

/**
 * The merchant pages under /merchant/*. The guard in routes.tsx has already checked
 * the role. Any other path under /merchant goes back to the dashboard.
 */
export default function MerchantRoutes({ source }: MerchantRoutesProps) {
  const auth = useAuth();
  if (auth.status !== 'signedIn') return null;
  return (
    <>
      <h1>{Messages.MERCHANT_TITLE}</h1>
      <Routes>
        <Route index element={<MerchantDashboard source={source ?? defaultSource()} ownerUid={auth.user.uid} />} />
        <Route path="*" element={<Navigate to="/merchant" replace />} />
      </Routes>
    </>
  );
}
