# Pull requests

Every change reaches `main` through a pull request that follows these rules.

## Template

```markdown
## Summary
What changed and why.

Closes #<issue-number>

## Tests
Which tests were added or changed, and how they were run.

## Manual checks
What was checked on a real phone, or "Not applicable".

## Checklist
- [ ] Every acceptance criterion in the issue is met
- [ ] Integration tests are added and pass
- [ ] No secrets, tokens or personal data in the code or logs
- [ ] New Android permissions are justified below, or none were added
- [ ] Documentation is updated if the structure or rules changed
```

## Acceptance criteria

A pull request is accepted only if:

- It covers one issue and links it with `Closes #<issue-number>`.
- It meets every acceptance criterion in the issue.
- It includes the tests required by [TESTING.md](TESTING.md), and they pass.
- It follows [CODING_RULES.md](CODING_RULES.md), [GIT_WORKFLOW.md](GIT_WORKFLOW.md) and [SECURITY.md](SECURITY.md).
- Its title follows the Conventional Commits format, since it becomes the squash commit.

## Required tests

Tests never get removed or weakened to make a pull request pass. If a test has to change, explain why in the pull request.

## Review

- The lead developer reviews every pull request before merge, including pull requests written by agents.
- Agents do not approve or merge pull requests.
