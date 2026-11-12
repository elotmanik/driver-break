import { Navigate, Route, Routes } from 'react-router';
import type { AdminSource } from './adminSource';
import { firestoreAdminSource } from './firestoreAdminSource';
import { RestaurantsPage } from './RestaurantsPage';

interface AdminRoutesProps {
  /** Firestore by default. The unit tests pass a fake. */
  readonly source?: AdminSource;
}

/** The admin pages under /admin/*. The guard in routes.tsx has already checked the role. */
export default function AdminRoutes({ source = firestoreAdminSource }: AdminRoutesProps) {
  return (
    <Routes>
      <Route index element={<RestaurantsPage source={source} />} />
      <Route path="*" element={<Navigate to="/admin" replace />} />
    </Routes>
  );
}
