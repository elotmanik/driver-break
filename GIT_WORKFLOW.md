# Git workflow

## Branches

- One branch per issue, created from an up-to-date `main`.
- Name: `<type>/<issue-number>-<short-description>`, for example `feat/5-nearest-partner-search`.

## Commits

Use [Conventional Commits](https://www.conventionalcommits.org/): `<type>(<optional scope>): <description>`.

| Type | Use for |
| --- | --- |
| `feat` | New feature |
| `fix` | Bug fix |
| `docs` | Documentation only |
| `test` | Adding or changing tests |
| `refactor` | Code change with no behavior change |
| `build` | Build system and dependencies |
| `ci` | CI configuration |
| `chore` | Other maintenance |

Examples:

```
feat(driver): add nearest partner search
fix(merchant): reject expired QR tokens
```

Keep each commit focused, in the imperative mood and in English.

## Push rules

- Never push directly to `main`. Every change goes through a pull request.
- Never force-push to `main`.
- Force-push only to your own branch, with `--force-with-lease`.
- Never commit secrets. See [SECURITY.md](SECURITY.md).
- Tests must pass before pushing.

## Merging

- Squash-merge once the pull request is approved. See [PULL_REQUESTS.md](PULL_REQUESTS.md).
- Delete the branch after merging.
