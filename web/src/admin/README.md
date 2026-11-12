# Admin pages

The admin validates restaurants here instead of in the Firebase console. Only the admin reaches `/admin/*`: the role guard in `src/routes.tsx` sends anyone else back to `/`. Any other path under `/admin` goes back to `/admin`.

## `/admin`: restaurant validation

- The list shows every restaurant. Pending ones come first, then validated ones, and within each group the oldest first, so the restaurant waiting the longest is at the top. A restaurant without a known `createdAt` comes last in its group.
- The "Tous", "En attente" and "Validés" filters show how many restaurants each holds. "Tous" is selected when the page opens.
- Each row shows the name, the status, `address`, `parkingInfo`, `offerText`, whether the offer is active (`offerActive`), `createdAt`, and the owner's `name` and `email`. A missing owner profile, or a restaurant without `ownerUid`, shows "Propriétaire inconnu".
- A pending row has a "Valider" button, a validated row a "Retirer la validation" button. Each asks for a confirmation in the row first. While the change is saved, the buttons are disabled.
- The list follows a Firestore listener, so a change from the admin, a merchant or another admin session shows up without reloading.

## Reads and writes

| Operation | Firestore | When |
| --- | --- | --- |
| Read | Listener on the whole `restaurants` collection, with metadata changes | While the page is open |
| Read | `users/{ownerUid}`, once per owner | When an owner first appears in the list |
| Write | `restaurants/{id}`: `validated` only, `true` or `false`, in a transaction | When the admin confirms "Valider" or "Retirer la validation" |

The security rules let the admin read every restaurant and every profile (#48), and change nothing but `validated` on a restaurant. The page never writes another field, and never creates or deletes a restaurant.

The write is a transaction that reads the restaurant before updating it. Offline it therefore fails instead of waiting in the write queue, and it never recreates a restaurant that was deleted in the meantime.

## Errors

The Firestore error code is read with `errorCode` from `src/core/errorCode.ts`, and turned into a French message in `adminMessages.ts`, like the shared messages of `src/core/ui/messages.ts`.

| Situation | What the page shows |
| --- | --- |
| The list cannot be read (permission denied, server out of reach) | An error with what to do next and a "Réessayer" button that listens again |
| The list comes from the cache (offline) | The list, with a notice that it may be out of date. It clears once the server answers |
| An owner profile cannot be read | "Propriétaire indisponible pour le moment." on the row. It is read again when the owners in the list change |
| A validation change fails (permission denied, offline, restaurant deleted) | An error on the row, which keeps its previous status |

## Code

| File | Role |
| --- | --- |
| `AdminRoutes.tsx` | The routes under `/admin/*`, with the Firestore source by default |
| `RestaurantsPage.tsx` | The list, the filters, the rows and the confirmation |
| `useAdminData.ts` | The live restaurant list, with retry, and the owner profiles |
| `adminSource.ts` | The `AdminSource` interface, its result types, and the sort and filter |
| `firestoreAdminSource.ts` | `AdminSource` over Firestore |
| `adminMessages.ts` | The French text and error messages |
| `fakeAdminSource.ts` | A fake `AdminSource` for the unit tests |

`firestoreAdminSource` only uses Firebase once `main.tsx` has started it. A unit test that renders the routes without `main.tsx`, such as `src/routes.test.tsx`, then sees the page loading and never reaches a backend.

## Tests

- `RestaurantsPage.test.tsx`: sorting, filters, owner display including a missing profile, button states, confirmation, live updates and errors, over `FakeAdminSource`.
- `adminSource.test.ts` and `firestoreAdminSource.test.ts`: the sort and filter, reading documents, and the error messages.
- `e2e/admin.spec.ts`: against the Auth and Firestore emulators, with seeded pending and validated restaurants and their owners. It validates and unvalidates, and checks in Firestore that no other field changed. It also checks that a merchant or a driver opening `/admin` never sees the list.
