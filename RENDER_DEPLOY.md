# Render Deployment Guide (Web + Express + SQLite + Capacitor Android)

LiveConnect runs from a single repository serving the React + TypeScript + Vite web app and Express + SQLite backend (`server.ts` / `server/db.ts`), while pointing Capacitor native Android API requests to `VITE_API_BASE_URL`.

## Render Web Service Settings

- **Runtime:** `Node` (Node `>= 22.0.0`, enforced via `package.json` `engines` for `node:sqlite` support) or `Docker` (uses the root `Dockerfile`)
- **Build Command:** `npm install && npm run build`
- **Start Command:** `npm start`
- **Health Check Path:** `/api/health`

## Environment Variables

- `NODE_ENV=production`
- `PORT=3000` (Render sets `PORT` automatically; `server.ts` listens on `process.env.PORT || 3000`)
- `VITE_API_BASE_URL=https://<your-render-service>.onrender.com` (used when building the Capacitor Android bundle via `npm run build:android`)
- `GEMINI_API_KEY` (optional, for `/api/messages/translate`)

## Persistent Disk (Optional for SQLite)

Mount a Render Persistent Disk at `/app/data` (or `data/` relative to working directory) so `data/liveconnect.db` persists across deploys.

## Capacitor Android Commands

- Sync built web assets to Android: `npm run build:android`
- Open Android project in Android Studio: `npm run cap:open`
