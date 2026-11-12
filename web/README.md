# Driver Break web dashboard

The web dashboard for the admin and merchants. The project layout, the Firebase config and the commands are in [ARCHITECTURE.md](../ARCHITECTURE.md) and [TESTING.md](../TESTING.md).

## Sign-in and roles

Users sign in with email and password on `/sign-in`. There is no sign-up and no role choice on the web: accounts and their `users/{uid}` profile are created in the Android app, and the admin role is set outside the client.

After sign-in, `/` reads the caller's `users/{uid}` profile from the server and follows its `role`:

| Role | Lands on |
| --- | --- |
| `admin` | `/admin` |
| `merchant` | `/merchant` |
| `driver`, no profile, or an unknown role | A message telling them to use the Android app, with sign-out |

- A signed-out visitor to any route is sent to `/sign-in`.
- `/admin/*` is for the admin only and `/merchant/*` for merchants only. Anyone else who opens them is sent back to `/`, which follows their role.
- The profile is never taken from the Firestore cache. While it loads, the page shows a loading state. When it cannot be read, the page shows an error with a retry button, never a role's page.
- The header shows the signed-in email and a sign-out button. Everything below the auth provider is mounted again for each user, so nothing from the previous user is shown to the next one.

| Code | Role |
| --- | --- |
| `src/core/auth/` | Sign-in state over Firebase Auth (`AuthProvider`, `useAuth`), the sign-in page and the signed-in guard |
| `src/core/profile/` | Reading the profile (`ProfileProvider`, `useProfile`), the role redirect and the role guard |
| `src/core/ui/` | Shared layout, loading and error states, and the French messages, including Firebase error codes |
| `src/routes.tsx` | The routes and their guards |
| `src/admin/AdminRoutes.tsx` | Admin pages under `/admin/*` |
| `src/merchant/MerchantRoutes.tsx` | Merchant pages under `/merchant/*` |

The admin and merchant pages only add routes inside their own `AdminRoutes.tsx` or `MerchantRoutes.tsx`. They do not need to check the role again: the guard in `routes.tsx` has already done it.

### Tests

- `src/routes.test.tsx`: the guards and the role redirect with Vitest and Testing Library, over the fake auth and profile sources in `src/test/fakes.ts`. Render other route tests with `src/test/renderRoutes.tsx`.
- `e2e/auth.spec.ts`: one Playwright test per acceptance criterion of sign-in and roles, against the Auth and Firestore emulators. `e2e/support/auth.ts` signs in through the form and creates an account without a profile. `seedUser` in `e2e/support/seed.ts` creates users with a role.
