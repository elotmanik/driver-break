# Coding rules

## Language

All code, comments and identifiers are in English.

## Kotlin

- Follow the [official Kotlin coding conventions](https://kotlinlang.org/docs/coding-conventions.html).
- Prefer `val` and immutable data.
- Do not use `!!`. Handle the null case.
- Use coroutines and `Flow` for asynchronous work, not callbacks.

## Naming

| Element | Convention | Example |
| --- | --- | --- |
| Classes | PascalCase | `RestaurantRepository` |
| Functions and variables | camelCase | `findNearestPartner` |
| Constants | UPPER_SNAKE_CASE | `MAX_SEARCH_RADIUS_METERS` |
| Packages | lowercase | `com.elotmanik.driverbreak.driver` |
| Composable screens | `<Name>Screen` | `DashboardScreen` |
| ViewModels | `<Name>ViewModel` | `DashboardViewModel` |
| UI state | `<Name>UiState` | `DashboardUiState` |

Firestore names are defined in [ARCHITECTURE.md](ARCHITECTURE.md). Keep them in one place in `core/`, not as repeated string literals.

## Screen structure

Each screen has three parts:

1. A `<Name>Screen` composable that only displays state and forwards events.
2. A `<Name>ViewModel` that holds the logic and exposes one `StateFlow<<Name>UiState>`.
3. A repository in the data layer. Composables and ViewModels never call Firebase directly.

## Driver safety

- Keep what the driver has to read to a minimum: short voice announcement, yes or no answer.
- Show details only when the car is stopped.

## Error handling

- Repositories return expected failures as values, such as `Result` or a sealed type. Do not let them reach the UI as exceptions.
- Every screen handles its loading, empty and error states.
- Error messages tell the user what they can do next and never show technical details.
- Do not swallow exceptions, and rethrow `CancellationException`.
- Never log tokens, emails or location.
