> Mirror of `admin-web` in Shri7ul/BD-Quickmart-. Do not edit here; changes are synced from the main repo.

# BD QuickMart — Admin Web

React + TypeScript + Vite browser console for BD QuickMart operational staff:
manage categories and products, inventory and low-stock alerts, orders, rider
approvals and rider assignment, and view dashboard/analytics numbers.

- Main repository (source of truth): <https://github.com/Shri7ul/BD-Quickmart->
- Installer APKs / releases: <https://github.com/Shri7ul/BD-Quickmart-/releases/tag/v0.2.0>
- Detailed code guide: [`CODE_GUIDE.md`](CODE_GUIDE.md)
- Whole-system guide: <https://github.com/Shri7ul/BD-Quickmart-/blob/main/docs/CODE_GUIDE.md>
- Production deployment: <https://bdquickmart.vercel.app>

> **This repository is a read-only mirror.** Edit code only in the main
> monorepo (`admin-web/`); changes are synced here automatically.

## Features

- Email/password login with role-gated routes (`ADMIN`, `SUPER_ADMIN`,
  `STORE_MANAGER`, `INVENTORY_OPERATOR`), in-memory access token and
  single-flight silent refresh.
- **Products:** create/edit products (including optional Bangla name), search,
  category filter, availability filter, stock filter, min/max price filter and
  backend sorting (relevance, price low→high, price high→low, name A→Z,
  newest).
- **Categories:** list/create/edit/activate/deactivate.
- **Inventory:** stock view, stock adjustments, low-stock page.
- **Orders:** paged order list, status filters, order detail, lifecycle
  actions per status (PENDING: confirm / **reject** / cancel; CONFIRMED:
  prepare / cancel; PREPARING: ready for pickup / cancel; READY_FOR_PICKUP and
  ASSIGNED: cancel), rider assignment only for `READY_FOR_PICKUP` orders, and
  clear server error messages (for example when the chosen rider is offline or
  not active).
- **Riders:** pending rider list with approve/reject actions.
- **Dashboard / Analytics:** live counts and summaries.

## Tech stack

- React 19, TypeScript ~7.0.2, Vite 8 (`@vitejs/plugin-react`)
- `react-router-dom` 7 (`createBrowserRouter`)
- `axios` wrapped by `ApiClient` (envelope unwrapping, single-flight refresh)
- `oxlint` for linting (`npm run lint`)
- No test runner is configured; verification is lint + build
- Hosting: Vercel (`vercel.json`)

## Run locally

```bash
cd admin-web
cp .env.example .env
npm install
npm run dev        # http://localhost:5173
```

`.env.example` documents the public `VITE_*` variables (no secrets — they are
baked into the browser bundle):

| Variable | Local value |
|---|---|
| `VITE_API_BASE_URL` | `http://localhost:8080/api/v1` |
| `VITE_WS_BASE_URL` | `ws://localhost:8080/ws/tracking` |
| `VITE_REQUEST_TIMEOUT` | `30000` |
| `VITE_IS_DEVELOPMENT` | `true` |

The backend's `APP_CORS_ALLOWED_ORIGINS` must include the admin origin
(`http://localhost:5173` locally).

### Production build and deployment

```bash
npm run lint
npm run build
```

The app is deployed on Vercel at <https://bdquickmart.vercel.app> (Root
Directory setting `admin-web`; SPA rewrites and security headers in
`vercel.json`). Production values baked at build time:

| Setting | Value |
|---|---|
| `VITE_API_BASE_URL` | `https://bd-quickmart.onrender.com/api/v1` |
| `VITE_WS_BASE_URL` | `wss://bd-quickmart.onrender.com/ws/tracking` |
| `VITE_IS_DEVELOPMENT` | `false` |

The older `bd-quickmart-backend.onrender.com` host is a suspended service and
must not be used. Changing `VITE_*` values requires a Vercel redeploy.

## Project layout

```
src/
├── main.tsx, App.tsx, index.css
├── app/                      router + route guards
├── components/               AdminLayout, DataTable, StatCard, StatusBadge
├── features/
│   ├── api/commerce.ts       typed API modules (category, product, inventory, order, rider)
│   └── auth/                 AuthProvider, LoginPage, guards, roles, session
├── hooks/useAsync.ts
├── lib/api/client.ts, lib/config/env.ts
├── pages/                    Dashboard, Products, Categories, Inventory, LowStock,
│                             Orders, Riders, Analytics
└── types/index.ts
```

## Security notes and known gaps

- **Refresh token storage is XSS-exposed.** `src/features/auth/session.ts`
  stores the refresh token in `sessionStorage`; the access token is in memory.
  Moving to HttpOnly cookies requires a coordinated backend + all-clients auth
  change and is **not implemented**. See `docs/development/DEPLOYMENT.md` for
  the risk register.
- No Content-Security-Policy in `vercel.json`.
- `VITE_WS_BASE_URL` is declared but no WebSocket client is implemented.
- No privileged-user provisioning UI (backend endpoint exists).
- `env.ts` keeps `http://localhost:8080/api/v1` as a dead `??` fallback string
  in the bundle.
- No automated test script (lint + build only).
