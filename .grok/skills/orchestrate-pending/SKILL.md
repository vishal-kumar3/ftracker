---
name: orchestrate-pending
description: >
  Orchestrate Ftracker pending.md slices onto a local develop branch with
  plan, test, implement, review, and fix subagents. Use when the user asks
  to work remaining pending items, run a develop integration branch, squash
  slices after review, or orchestrate subagents for P-U1, P-C3, P-C4, P-R4,
  or P2.
---

# Orchestrate pending slices

Parent agent coordinates. Subagents do the slice work. Never commit or push `main`.

## Branching

1. Keep `origin/main` untouched. Do not push `main`.
2. Integration branch is `develop`, created from latest `origin/main` if missing.
3. Each pending slice gets its own `feat/<slug>` or `fix/<slug>` from current `develop`.
4. After tests, device checks, review, and fixes are green, squash-merge that slice into `develop`.
5. Do not open a PR to `main` unless the user asks. Do not push unless the user asks.

## Slice loop

Work the first unchecked slice in `docs/planning/pending.md`. After P0/P1/P0b are done, P2 is in scope. If a P2 line bundles several jobs, split it into one-slice checkboxes first. Skip a P2 item that says it needs redacted samples from Harsh until those samples exist.

For each slice, in order:

1. **Plan** — subagent reads the spec, Figma frame, and current code. Returns files, tests, and acceptance. Follow the plan-mode skill shape.
2. **Tests first** — subagent writes failing unit/android tests with synthetic fixtures only.
3. **Implement** — subagent implements the smallest change that makes those tests pass. XML/MVI, no Compose.
4. **Automated test** — `cd mobile && ./gradlew :app:testDebugUnitTest :app:lintDebug`. Web suite if Sync JSON changed. Room: `connectedDebugAndroidTest` when `adb devices` shows a device.
5. **Real-user device check** — install debug on the connected phone, post synthetic notifications, walk the screen. Mask identifiers in notes.
6. **Review** — a separate subagent reviews the diff against the spec, ledger invariants, privacy, and UI rules. No self-review by the implementer.
7. **Fix** — a separate subagent fixes review findings, then re-run tests and the device check.
8. **Docs** — only after tests are green and every bug from testing/review is fixed: slice human docs, living audits, `docs/planning/pending.md` checkbox, `CHANGELOG.md`.
9. **Squash** — squash the slice branch onto `develop` with a why-focused message.

## Subagent contract

- Model: latest Grok medium unless the slice is Room/sync/parser-learning or spend-parity money math, then latest Grok high.
- Give each subagent the slice id, branch name, spec paths, Figma node, device serial, and "do not push main".
- Subagents may spawn their own plan/test/review helpers.
- Parent judges whether the slice is actually done before squash.

## Hard constraints

- Money is `Long` paise. INR. IST for statement days.
- Fixtures stay synthetic. Never commit real bank/UPI data.
- Identifiers show in full in the app. Exports still ask Masked or Full.
- Notification listener only. No `READ_SMS`.
- One `:app` module. No Compose, Hilt, or cloud API.
