# Develop orchestration

When implementing remaining pending slices as a batch:

- Create slice branches from `develop`, not from `main`.
- Never commit or push `main`.
- Squash a slice into `develop` only after unit tests, lint, device check, and an independent review.
- Update `CHANGELOG.md` with the slice docs.
