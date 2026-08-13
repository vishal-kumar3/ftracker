---
name: ship-task
description: >-
  Ftracker-only implement-test-fix-commit loop. Completes coding work in this
  repo, runs mobile Gradle and/or web Vitest end-to-end, plans and fixes bugs,
  then commits. Auto-apply when implementing, fixing, finishing, or shipping
  Ftracker mobile or web changes. Do not apply for questions, plan-only
  requests, reviews, or when the user says not to commit.
---

# Ship task (Ftracker)

Project-only workflow for this repo. Auto-apply when the user wants work **done**, not explained. That is permission to commit in this repo. Do not push unless asked. Do not use this skill in other projects.

## When to apply

Apply when the user asks to implement, fix, finish, ship, or complete Ftracker work (parser, inbox, Room, Sync API, dashboard, statements, budgets, rules).

Skip when the user is only asking a question, wants a plan, wants a review, or says not to commit / not to test.

## Loop

```
Ship:
- [ ] 1. Understand and implement
- [ ] 2. End-to-end test
- [ ] 3. Bug plan (only if tests fail)
- [ ] 4. Fix and re-test until green
- [ ] 5. Commit (skip if user forbade it)
```

Do not skip 2–4. Do not commit on red tests.

## 1. Understand and implement

1. Read root `AGENTS.md`, then `mobile/AGENTS.md` and/or `web/AGENTS.md`.
2. Trace the real flow. Reuse helpers. Smallest working diff.
3. Complete the task. Sync JSON changes update Kotlin DTOs and `web/src/lib/api/` together.
4. Non-trivial logic gets one runnable check in the existing test tree.

## 2. End-to-end test

Run the **full suites for every package the change can affect**, not only the new test.

**Web or shared Sync JSON:**

```bash
cd web && npm test && npm run check
```

**Mobile, parser, Room, or shared Sync JSON:**

```bash
cd mobile && ./gradlew :app:testDebugUnitTest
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

## 5. Commit

When tests are green, commit **all** task files (code, tests, docs, `AGENTS.md` if conventions changed).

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

4. `git status` after. No `git add -i`, no `--no-verify`, no push. `--amend` only per the repo git protocol.

## Do not

- Stop after implementation with “run the tests locally”
- Commit on failing tests or with secrets
- Push or skip hooks
- Add dependencies, modules, Compose, or a cloud API to get tests green
- Rewrite unrelated files to silence a failure
- Apply this workflow outside this Ftracker checkout
