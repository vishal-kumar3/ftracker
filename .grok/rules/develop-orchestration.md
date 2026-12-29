# Develop orchestration

When implementing remaining pending slices as a batch:

- Create slice branches from `develop`, not from `main`.
- Never commit or push `main`.
- Squash a slice into `develop` only after unit tests, lint, device check, and an independent review.
- Update `CHANGELOG.md` with the slice docs.
- After P0/P1/P0b, work P2 in `pending.md` order. Split a bundled P2 line before implementing. Skip sample-blocked P2 items until redacted samples exist.
