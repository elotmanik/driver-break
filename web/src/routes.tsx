import { Navigate, Route, Routes } from 'react-router';
import AdminRoutes from './admin/AdminRoutes';
import { RequireSignedIn } from './core/auth/RequireSignedIn';
import { SignInPage } from './core/auth/SignInPage';
import { RequireRole, RoleRedirect } from './core/profile/roleRoutes';
import { SignedInLayout } from './core/ui/SignedInLayout';
import { UserRoles } from './firestoreNames';
import MerchantRoutes from './merchant/MerchantRoutes';

/**
 * Every dashboard route. Signed-out visitors land on /sign-in, `/` follows the role,
 * and each role is kept out of the other role's routes.
 */
export function AppRoutes() {
  return (
    <Routes>
      <Route path="/sign-in" element={<SignInPage />} />
      <Route element={<RequireSignedIn />}>
        <Route element={<SignedInLayout />}>
          <Route index element={<RoleRedirect />} />
          <Route
            path="admin/*"
            element={
              <RequireRole role={UserRoles.ADMIN}>
                <AdminRoutes />
              </RequireRole>
            }
          />
          <Route
            path="merchant/*"
            element={
              <RequireRole role={UserRoles.MERCHANT}>
                <MerchantRoutes />
              </RequireRole>
            }
          />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Route>
      </Route>
    </Routes>
  );
}
