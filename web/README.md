# Ftracker dashboard

Svelte 5 + Vite SPA that talks to the phone Sync Mode API.

## Dev

```bash
cd web
npm install
# optional: point the Vite proxy at the phone
# echo 'VITE_SYNC_ORIGIN=http://192.168.1.20:8080' > .env.local
npm run dev
```

Open `http://localhost:5173`, enter the phone Sync URL + PIN.

Same-origin (after `npm run build` and an Android assemble that copies `web/dist`): open `http://PHONE_IP:8080/` while Sync Mode is running.

## Scripts

- `npm run dev` — Vite on `:5173` (CORS allowed on the phone)
- `npm run build` — output to `dist/` (packaged into the Android APK)
- `npm test` — aggregates, account setup, and due-timeline checks

## Due clarity

Cards includes a due timeline (Overdue / Due soon / Later / Paid) with mark-paid. Mark paid calls `PUT /api/v1/statements/{id}/payment` on the phone; it records status only and does not pay banks.

## Phase 4 workspace notes

- Ledger search matches merchant, reference, bank code, and last digits.
- Review supports categorize-with-undo and Apply merchant rules.
- Sidebar shows last synced time; use Refresh after phone-side changes.

