---
paths:
  - "**/*.xml"
  - "**/*Activity.kt"
  - "**/*Fragment.kt"
  - "**/*Adapter.kt"
  - "**/*.svelte"
---

# Finance UI/UX

## Product character
- Make Ftracker calm, private, fast, and factual—not playful, sales-led, or judgmental.
- Optimize mobile for a 5-second check or correction: current spending, recent transactions, capture status, and the next useful action.
- Prefer reliable local/manual correction over opaque automation. Clearly label parsed, pending, failed, duplicate, and user-edited data.
- Never use shame, confetti, streak pressure, ads, upsells, fake urgency, or unsolicited financial advice.

## Visual system
- Use Material 3 XML components, ViewBinding, and ConstraintLayout. Colors, type, spacing, radius, and motion follow `design-tokens.mdc`; no inline strings or arbitrary gradients.
- Keep one dominant metric/action per screen, then summary, then detail. Reveal advanced filters and metadata progressively.
- Use an 8dp spacing rhythm; default to 24dp screen edges, 16–24dp sections, and 8–12dp related-item gaps.
- Use Material typography with tabular, locale-formatted money. Make amount, currency, sign, date range, and account unambiguous.
- Prefer flat surfaces and dividers; use cards only to group actionable content. Avoid nested cards, heavy shadows, and decorative charts.
- Use color semantically and sparingly: neutral for structure, positive for income/success, warning for attention, error for loss/failure. Always pair color with text or an icon.
- Charts must answer one question, start with a text takeaway, expose exact values on tap, and have an accessible list/table alternative. No 3D, unlabeled pies, or misleading axes.

## Core screens
- Dashboard: lead with this period's spend versus budget or available balance, show change with its comparison period, then actionable exceptions and recent transactions.
- Inbox: card review is a full-height parsed payment (amount, account, card number, time, payee, confidence, remaining count), collapsed raw alert, scrollable category chips with search-or-create Add, and pinned Approve/Discard. Compact list is the audit/filter path. Swipe right approves, swipe left discards; Approve/Discard (or row buttons) stay visible for TalkBack. Filter icon reveals Supported / Today / This month; More opens the full filter sheet.
- Transaction rows: prioritize merchant/category and signed amount; keep account/date secondary; show capture confidence only when action is needed.
- Entry/edit: amount first, then category/account; keep notes and advanced fields optional. Preserve input and make correction faster than re-entry.
- Empty states explain why the screen is empty and offer one relevant action. Errors state what happened, whether data is safe, and how to recover.
- Loading preserves layout with a skeleton or contained progress indicator; never replace known financial values with zero.

## Microinteractions
- Every tap gets immediate pressed/selected feedback. For work over 300ms, disable repeat submission and show progress in place.
- Keep routine transitions subtle and 150–250ms; animate opacity/position only when it explains hierarchy or causality. Honor system animation settings.
- On successful capture/save, update the value/row in place and use a brief snackbar only if confirmation adds value.
- Prefer undo for reversible deletion or recategorization. Require explicit confirmation for irreversible bulk deletion, reset, export sharing, or permission-sensitive actions.
- Never loop decorative motion, auto-advance critical content, or move controls while the user can tap.

## Trust, accessibility, and copy
- Explain notification access before opening Settings: what is read, why, what stays on-device, and how to revoke it. Never imply permission is required if a limited mode exists.
- Keep all controls at least 48dp square with 8dp separation; provide visible focus, logical reading order, content descriptions, and descriptive action labels.
- Meet WCAG AA contrast in light and dark themes. Do not encode income/expense, success/failure, or chart series by color alone.
- Use plain, neutral language: “₹1,250 spent on dining,” not “You overspent badly.” Show exact dates instead of ambiguous relative dates where money is audited.
- Format currency, numbers, dates, and plural text with Android locale APIs; never assemble financial sentences by string concatenation.

## Review gate
- Before shipping UI, verify light/dark themes, large font, TalkBack order, empty/loading/error/success states, long localized text, repeated taps, offline behavior, and destructive recovery.
- Reject any screen that cannot answer: “What happened?”, “Is my data safe?”, and “What can I do next?” within one glance.

## Living audits
- Living audits (tracked): `docs/canvases/plan-implementation-gaps.canvas.tsx` for planned-vs-shipped; `docs/canvases/real-user-ux-audit.canvas.tsx` for phone daily-use issues. Open one, not both, unless the task spans completeness and UX. After e2e is green and every bug found in testing is fixed, update slice docs and these canvases (ship-task) rather than leaving stale copy or severity.
- When changing scope, update the matching canvas.
- Competitor patterns from CRED/Axio are inspiration only; do not copy branding, rewards pressure, or cloud-first product surfaces.
