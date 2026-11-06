# Agent instructions

This is the entry point for every coding agent working in this repository (Claude Code, GitHub Copilot, Grok). Read it before making changes. Every pull request must follow these rules to be accepted.

## The project

Driver Break is an Android app for taxi and ride-hailing drivers. A driver who is free and hungry taps a button, hears a short voice announcement of a nearby partner restaurant with easy parking, and can show a QR code for an optional promotion. The product context is in [docs/PROJECT_BRIEF.md](docs/PROJECT_BRIEF.md).

## Architecture summary

- One native Android app in Kotlin and Jetpack Compose, with driver and merchant roles.
- Firebase backend: Authentication, Firestore and Cloud Functions in TypeScript.
- Driver location is used only after the driver activates the search.
- Restaurants are visible to drivers only once validated by the admin and with an active offer.
- Visits are created only by the scan Cloud Function.

## Rules

Read the file that applies to your task:

| File | Covers |
| --- | --- |
| [ARCHITECTURE.md](ARCHITECTURE.md) | Module layout, Firestore structure, collection and field names |
| [CODING_RULES.md](CODING_RULES.md) | Kotlin conventions, naming, screen structure, error handling |
| [GIT_WORKFLOW.md](GIT_WORKFLOW.md) | Branches, commits and push rules |
| [PULL_REQUESTS.md](PULL_REQUESTS.md) | Pull request template, acceptance criteria and review |
| [SECURITY.md](SECURITY.md) | Secrets, Firestore rules, location data and Android permissions |
| [TESTING.md](TESTING.md) | Test tools, expected coverage and test runs |

## Working on an issue

1. Work on one issue at a time, on its own branch.
2. Check the issue's dependencies are done before starting.
3. Write integration tests with the feature. They are mandatory.
4. Open a pull request. Never push directly to `main`.

If a rule conflicts with the task, or the brief leaves a decision open, ask the lead developer instead of guessing.

## Agent-specific files

- Claude Code reads [CLAUDE.md](CLAUDE.md), which points here.
- GitHub Copilot reads [.github/copilot-instructions.md](.github/copilot-instructions.md), which points here.
- Grok Build reads this file directly, so it has no separate pointer.
