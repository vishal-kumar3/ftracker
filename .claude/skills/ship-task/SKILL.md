---
name: ship-task
description: >-
  Ftracker-only implement-test-fix-docs-commit loop. Completes coding work in
  this repo, runs mobile Gradle and/or web Vitest end-to-end, plans and fixes
  bugs, then updates human docs and docs/canvases living audits, then commits on a feature branch and opens a PR.
  Auto-apply when implementing, fixing, finishing, or shipping Ftracker mobile
  or web changes. Do not apply for questions, plan-only requests, reviews, or
  when the user says not to commit.
---

# Ship task (Ftracker)

Project-only workflow for this repo. Auto-apply when the user wants work **done**, not explained. That is permission to commit on a feature branch, push it, and open a PR. Never commit or push to `main`. Do not use this skill in other projects.

## When to apply

Apply when the user asks to implement, fix, finish, ship, or complete Ftracker work (parser, inbox, Room, Sync API, dashboard, statements, budgets, rules).

Skip when the user is only asking a question, wants a plan, wants a review, or says not to commit / not to test.

## Loop

```
Ship:
- [ ] 0. Feature branch (never main)
- [ ] 1. Understand and implement
- [ ] 2. End-to-end test
- [ ] 3. Bug plan (only if tests fail)
- [ ] 4. Fix and re-test until green
- [ ] 5. Update docs and living audits
- [ ] 6. Commit, push branch, open PR (skip if user forbade it)
```

Do not skip 2–5. Do not commit on red tests. Do not write or rewrite docs in step 1–4: wait until e2e is green **and every bug found in testing is fixed**.

## 0. Feature branch

Before step 1, run `git branch --show-current`. Never work on `main`. If on `main`, create the task branch from latest `origin/main`:

```bash
git fetch origin && git switch -c fix/<slug> origin/main
```

Use `feat/<slug>` for a new feature.

## 1. Understand and implement

1. Read root `AGENTS.md`, then `mobile/AGENTS.md` and/or `web/AGENTS.md`.
2. For product, parser, inbox, Home, Accounts, Sync, or dashboard work, open the matching living audit in `docs/canvases/` (do not dump both into context):
   - completeness / “is this built?” → `plan-implementation-gaps.canvas.tsx`
   - phone daily-use / copy / layout → `real-user-ux-audit.canvas.tsx`
3. Trace the real flow. Reuse helpers. Smallest working diff. Prefer closing a listed gap over adding a parallel feature.
4. Complete the task. Sync JSON changes update Kotlin DTOs and `web/src/lib/api/` together.
5. Non-trivial logic gets one runnable check in the existing test tree.

## 2. End-to-end test

Run the **full suites for every package the change can affect**, not only the new test.

Run the same commands as CI.

**Web or shared Sync JSON:**

```bash
cd web && npm test && npm run check && npm run build
```

**Mobile, parser, Room, or shared Sync JSON:**

```bash
cd mobile && ./gradlew :app:testDebugUnitTest :app:lintDebug
```

| Slice | Extra |
| --- | --- |
| Room / migrations | `./gradlew :app:connectedDebugAndroidTest` if `adb devices` shows a `device` |
| Parser | `RegexTransactionParserTest` must stay green; do not drop fixtures |
| Sync API | `SyncApiTest` plus `cd web && npm test` |
| Phone + dashboard | both suites |

If no device, say so and still run unit/check commands. Do not hang. Record commands, pass/fail, skips.

## 3. Plan on the bugs

If anything fails, **stop coding**. Write the plan, then fix from it.

```markdown
## Bug plan
- Symptom: [failing test / command / assertion]
- Root cause: [shared function or invariant, not a caller patch]
- Files: [paths]
- Fix order: [1. … 2. …]
- Recheck: [exact command]
```

Grep callers. Fix the shared function once.

## 4. Fix and re-test

Re-run the **same full suites from step 2**. Repeat 3–4 until green or blocked. If blocked, do not commit; report the bug plan and what passed.

## 5. Update docs and living audits

**Gate:** only after step 2 is green **and** step 3–4 have fixed every bug found in that testing. If still blocked, skip this step and do not commit. Do not update docs from a half-fixed or still-red implementation.

Then bring docs in line with the **shipped** behavior (not the first draft of the change):

**Human docs for the slice** (open only what the change touched):

| Slice | Files |
| --- | --- |
| Parser / regex | `mobile/docs/transaction_parser.md`, `supported_transaction_patterns.md` |
| Inbox / review UX | `mobile/docs/inbox.md` |
| Sync / import API | `mobile/docs/local_sync.md` |
| CSV | `mobile/docs/csv_export.md` |
| Setup / ADB | `mobile/docs/setup.md` |
| Dashboard | `web/README.md` |
| Conventions | root `AGENTS.md`, `mobile/AGENTS.md`, `web/AGENTS.md` |

**Living audits** when the change closed, opened, or changed severity of a listed gap or phone UX issue:

| File | Update when |
| --- | --- |
| `docs/canvases/plan-implementation-gaps.canvas.tsx` | Coverage status, gap list, journey break, or spec drift changed |
| `docs/canvases/real-user-ux-audit.canvas.tsx` | A phone UX issue’s severity, evidence, or “what I got” changed; counts/scorecard if the set of unique issues changed |

How (canvases):

1. Read the existing canvas. Reuse issue ids (`b1`, `h1`, …). Do not duplicate a listed item.
2. Mark shipped work as implemented / drop or downgrade closed UX rows. Add a gap only if the change or tests created one.
3. Keep inline data honest: dates, counts, and evidence paths must match code after this task.
4. If Cursor is in use on this machine, mirror the same two files to `~/.cursor/projects/home-vishal-Desktop-project-ftracker/canvases/` so the live canvas beside chat stays in sync with git. Skip this copy otherwise; git is the source of truth.

Skip this whole step only for comment-only / typo-only diffs that cannot affect docs or audits. When in doubt, update. Include doc and canvas updates in the same commit as the task.

## 6. Commit, push, PR

When tests are green, commit **all** task files (code, tests, docs, canvases, `AGENTS.md` if conventions changed).

1. Parallel: `git status`, `git diff`, `git log -8 --oneline`
2. Stage only task files. Never `.env`, credentials, or unredacted statements.
3. Why-focused message, match `git log` style:

```bash
git commit -m "$(cat <<'EOF'
Subject line

Optional body: why, not a file list.

EOF
)"
```

4. `git status` after. No `git add -i`, no `--no-verify`. `--amend` only per the repo git protocol.
5. Push the feature branch (`git push -u origin HEAD`) and open a PR with `gh pr create`. Never commit or push to `main`.

## Do not

- Stop after implementation with “run the tests locally”
- Commit on failing tests or with secrets
- Commit or push to `main`, or skip hooks
- Add dependencies, modules, Compose, or a cloud API to get tests green
- Rewrite unrelated files to silence a failure
- Update docs or canvases before e2e is green or while test bugs are still open
- Ship without updating slice docs / living audits when behavior, conventions, a listed gap, or a phone UX issue changed
- Apply this workflow outside this Ftracker checkout
