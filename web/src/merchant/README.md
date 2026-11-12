# Merchant dashboard

`/merchant` is the restaurant owner's page on the web. It has the same actions as the Android merchant dashboard: turn today's offer on or off, edit the offer line, and see the visit count. Signing up a restaurant, and editing its name, address, location or parking info, stay in the Android app.

The guard in `src/routes.tsx` lets only merchants in, so the page does not check the role again. Any other path under `/merchant/` goes back to `/merchant`.

## What the page shows

- Each of the signed-in merchant's restaurants, validated or not, sorted by name: its name, its address, and a "En attente de validation" mark while `validated` is false, because drivers cannot see it yet.
- The `offerActive` switch, with what it means: visible to drivers, visible once the restaurant is validated, or hidden.
- The offer line (`offerText`): one line, trimmed, at most 200 characters (UTF-16 code units), the same limits as `firestore.rules` and the Android dashboard. An empty line is allowed. A longer line, or one with a line break, shows an error and cannot be saved. Enter saves instead of adding a line.
- The number of visits of each restaurant.
- With no restaurant: "Inscrivez votre restaurant depuis l'application Android."

While the restaurants load, the page shows a loading state. An empty answer counts as "no restaurant" only once the server has given it, never from the cache. A read error shows a message and a retry button.

A restaurant document missing a field the page shows, or with a field of the wrong type, puts the whole list in the read error state, as on the Android dashboard. The rules let no client write such a document, so this only happens after a change made outside the apps.

## Reads and writes

| What | Firestore call | Rule it relies on |
| --- | --- | --- |
| The merchant's restaurants | Live `onSnapshot` on `restaurants` where `ownerUid == uid` | A merchant reads only restaurants they own. A query without that filter is refused |
| The visit count | `getCountFromServer` on `visits` where `restaurantId == id`, once per restaurant | A merchant reads visits of their own restaurants. The aggregate count never downloads a visit document |
| The switch | `updateDoc` of `restaurants/{id}` with only `offerActive` | A merchant changes only the offer and listing fields of their own restaurant |
| The offer line | `updateDoc` of `restaurants/{id}` with only `offerText` | The same rule, which also caps `offerText` at 200 characters |

The page writes nothing else, and never creates a visit. A write that gets no answer from the server in 15 seconds (offline, Firestore queues it) is reported as not confirmed. The queued write can still reach the server later, and the live list then shows it.

Errors are read with `errorCode` from `src/core/errorCode.ts`, the shared mapping of the dashboard, and turned into French messages by `merchantErrorMessage` in `merchantMessages.ts`.

## Code

| File | Role |
| --- | --- |
| `MerchantRoutes.tsx` | The title and the routes under `/merchant/*`. It uses the Firestore source unless a test passes another one |
| `MerchantDashboard.tsx` | The restaurant list, its loading, error and empty states |
| `RestaurantCard.tsx` | One restaurant: the waiting mark, the switch, the offer line and its save state |
| `VisitCount.tsx` | The visit count, with a retry when it fails |
| `merchantSource.ts` | The `MerchantSource` interface the page reads and writes through |
| `firestoreMerchantSource.ts` | `MerchantSource` over Firestore |
| `offerText.ts` | The offer line check, `validateOfferText` |
| `merchantMessages.ts` | The French text and error messages |
| `fakeMerchantSource.ts` | The fake source of the unit tests |

## Tests

- `offerText.test.ts`, `merchantMessages.test.ts`: the offer line limits, the visit count label and the error messages.
- `MerchantDashboard.test.tsx`: the list, the waiting mark, the switch and save states, the offer line checks and the count display, with Testing Library over `FakeMerchantSource`.
- `e2e/merchant.spec.ts`: one Playwright test per acceptance criterion, against the Auth and Firestore emulators. `e2e/support/merchant/merchantSeed.ts` seeds visits and reads a restaurant back with the Admin SDK.
