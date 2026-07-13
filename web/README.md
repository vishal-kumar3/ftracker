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
- `npm test` — aggregates + rules checks
