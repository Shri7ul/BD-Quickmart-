# BD QuickMart — Admin Web Code Guide (Viva Reference)

This guide explains the admin web console (`admin-web/`) from the real source
code. Every path is relative to the repository root (`BD-Quickmart-`).
No secrets are shown; use placeholders like `<your-api-base-url>`.

> সহজ বাংলায়: এটি React + TypeScript + Vite দিয়ে বানানো অ্যাডমিন ওয়েবসাইট।
> শুধু ADMIN, SUPER_ADMIN, STORE_MANAGER ও INVENTORY_OPERATOR অ্যাকাউন্ট
> লগইন করতে পারে। এখান থেকে প্রোডাক্ট/ক্যাটাগরি, স্টক, অর্ডার, রাইডার
> approve এবং রাইডার assign করা যায়।

---

## A. Purpose and Tech Stack

Purpose: a browser console for operational staff to manage categories and
products, monitor and adjust inventory (including low-stock alerts), process
orders through their lifecycle, assign riders, approve/reject rider accounts,
and view dashboard/analytics numbers.

| Item | Value (from `admin-web/package.json`) |
|---|---|
| UI library | React 19 (`react` ^19.3.1, `react-dom` ^19.3.1) |
| Language | TypeScript ~7.0.2 |
| Build tool | Vite ^8.3.6 with `@vitejs/plugin-react` ^6.1.2 |
| Routing | `react-router-dom` ^7.18.5 (`createBrowserRouter`) |
| HTTP | `axios` ^1.21.0 wrapped by `ApiClient` (`admin-web/src/lib/api/client.ts`) |
| Lint | `oxlint` ^1.90.0 (`npm run lint`) |
| Scripts | `dev` (vite), `build` (`tsc -b && vite build`), `lint`, `preview` |
| Tests | **No test script and no test runner** in `package.json`; verification is lint + build |
| Config | `.env.example` and `vercel.json` (public `VITE_*` values baked at build time; never secrets) |
| Hosting | Vercel (`admin-web/vercel.json`); production origin `https://bdquickmart.vercel.app` |

---

## B. Folder Tree (2–3 levels)

```
admin-web/
├── package.json                 Scripts and dependencies (no test runner)
├── vite.config.ts               Vite + React plugin
├── vercel.json                  Vercel build, SPA rewrite, security headers, public env values
├── .env.example                 Documented VITE_* variables for local dev
├── index.html                   HTML shell with #root and title "BD QuickMart Admin"
├── public/                      Static assets (favicon)
└── src/
    ├── main.tsx                 React root (StrictMode) rendering <App/>
    ├── App.tsx                  <AuthProvider><AppRouter/></AuthProvider>
    ├── index.css                Global styles for layout, tables, forms, badges
    ├── app/
    │   ├── AppRouter.tsx        RouterProvider wrapper
    │   └── router.tsx           createBrowserRouter route table + RequireAuth/RequireRole
    ├── components/
    │   ├── layout/AdminLayout.tsx   Sidebar nav, top bar, user info, Sign out
    │   └── ui/                  DataTable, StatCard, StatusBadge
    ├── features/
    │   ├── api/commerce.ts      Typed API modules: categoryApi, productApi, inventoryApi, orderApi, riderApi
    │   └── auth/                AuthProvider, LoginPage, RequireAuth, RequireRole, UnauthorizedPage,
    │                            auth-context, authApi, roles, session
    ├── hooks/useAsync.ts        Data loading helper (data, loading, error, reload)
    ├── lib/
    │   ├── api/client.ts        Axios ApiClient with bearer token + single-flight refresh
    │   └── config/env.ts        appConfig from VITE_* variables
    ├── pages/                   Dashboard, Orders, Products, Categories, Inventory, LowStock,
    │                            Riders, Analytics
    └── types/index.ts           Shared TypeScript types for API payloads
```

---

## C. File-by-File Table

### C.1 Root and `app/`

| File | What it does | Key classes/functions | Talks to |
|---|---|---|---|
| `admin-web/src/main.tsx` | Mounts React app in StrictMode into `#root` | `createRoot(...).render` | `App.tsx` |
| `admin-web/src/App.tsx` | Wraps router in `AuthProvider` so auth context is available everywhere | `App` | `AuthProvider`, `AppRouter` |
| `admin-web/src/app/AppRouter.tsx` | Renders `RouterProvider` with the router | `AppRouter` | `router.tsx` |
| `admin-web/src/app/router.tsx` | Route table: `/login`, `/unauthorized`; `/` inside `RequireAuth` + `AdminLayout` with children: index `DashboardPage`, `orders`, `products`, `categories`, `inventory`, `inventory/low-stock`, `riders` (inside `RequireRole` with `RIDER_APPROVER_ROLES`), `analytics`; `*` → `/` | `router` | All pages, auth guards |
| `admin-web/src/index.css` | Stylesheet for app shell, tables, forms, badges, auth pages | — | All components |
| `admin-web/src/vite-env.d.ts` | Vite client type reference | — | TypeScript |

### C.2 `lib/` and `hooks/`

| File | What it does | Key classes/functions | Talks to |
|---|---|---|---|
| `admin-web/src/lib/config/env.ts` | Reads `VITE_API_BASE_URL` (default `http://localhost:8080/api/v1`), `VITE_WS_BASE_URL`, `VITE_REQUEST_TIMEOUT` (30000), `VITE_IS_DEVELOPMENT`, `appName` "BD QuickMart Admin" | `appConfig` | `ApiClient`, `authApi`, `LoginPage`, `AdminLayout` |
| `admin-web/src/lib/api/client.ts` | Axios wrapper: request interceptor adds `Authorization: Bearer`; response error handler on 401 (not already retried, refresh handler present) runs single-flight refresh and retries once, otherwise calls `onAuthFailure`; `get/post/put/patch/delete`; `unwrap` returns `body.data`; exported singleton `apiClient` | `ApiResponse<T>`, `ApiError`, `RefreshHandler`, `ApiClient`, `unwrap` | All API modules |
| `admin-web/src/hooks/useAsync.ts` | Small fetch helper with `data`, `loading`, `error`, `reload`, `setData`; re-runs when deps change; ignores results after unmount | `useAsync` | Every page |

### C.3 `features/auth/`

| File | What it does | Key classes/functions | Talks to |
|---|---|---|---|
| `admin-web/src/features/auth/authApi.ts` | Unauthenticated auth calls on a bare axios instance (no interceptors, no refresh loop): login and refresh; converts backend messages to clean `Error` | `loginRequest` (POST `/auth/login`), `refreshRequest` (POST `/auth/refresh`) | Backend `/api/v1/auth/*` |
| `admin-web/src/features/auth/session.ts` | Refresh token in `sessionStorage` under key `bdqm.refreshToken` (XSS-exposed; documented in comments and README) | `readRefreshToken`, `writeRefreshToken`, `clearRefreshToken` | `AuthProvider` |
| `admin-web/src/features/auth/roles.ts` | Role lists: `PRIVILEGED_ROLES` = ADMIN, SUPER_ADMIN, STORE_MANAGER, INVENTORY_OPERATOR; `RIDER_APPROVER_ROLES` = ADMIN, SUPER_ADMIN; `isPrivileged` | `isPrivileged` | `AuthProvider`, `router.tsx` |
| `admin-web/src/features/auth/auth-context.ts` | React context + `useAuth` hook exposing `user`, `status`, `login`, `logout` | `AuthContext`, `useAuth`, `AuthStatus` | `AuthProvider`, components |
| `admin-web/src/features/auth/AuthProvider.tsx` | Owns admin session: registers refresh handler and auth-failure callback on `apiClient`; on mount bootstraps once (`bootstrapStarted` ref for StrictMode) from stored refresh token and rejects non-privileged roles; `login` rejects non-privileged; `logout` calls `POST /auth/logout` best-effort then clears local state | `AuthProvider`, `applyTokens`, `clearSession`, `login`, `logout` | `apiClient`, `authApi`, `session`, `roles` |
| `admin-web/src/features/auth/LoginPage.tsx` | Sign-in form (email/phone + password), error display, note that only privileged roles may sign in; redirects to `from` or `/` after login | `LoginPage`, `handleSubmit` | `useAuth` |
| `admin-web/src/features/auth/RequireAuth.tsx` | Blocks protected routes while status is `loading` ("Restoring your session…"); redirects to `/login` when no user | `RequireAuth` | `useAuth` |
| `admin-web/src/features/auth/RequireRole.tsx` | Redirects to `/unauthorized` when signed-in role is not in `allowedRoles` | `RequireRole` | `useAuth` |
| `admin-web/src/features/auth/UnauthorizedPage.tsx` | "Access denied" page with link back to dashboard | `UnauthorizedPage` | Router |

### C.4 `components/` and `types/`

| File | What it does | Key classes/functions | Talks to |
|---|---|---|---|
| `admin-web/src/components/layout/AdminLayout.tsx` | App shell: sidebar brand/nav (Dashboard, Orders, Products, Categories, Inventory, Low stock, Riders, Analytics), environment label (Development/Production), top bar with user name/role and Sign out button (`handleSignOut` → `logout` → `/login`), `<Outlet/>` for page content | `AdminLayout`, `handleSignOut` | `useAuth`, `appConfig`, router |
| `admin-web/src/components/ui/DataTable.tsx` | Generic typed table with column definitions, optional custom `render`, `rowKey`, empty message | `DataTable<T>` | All list pages |
| `admin-web/src/components/ui/StatCard.tsx` | KPI tile with label, value, optional hint and icon | `StatCard` | Dashboard, Analytics, LowStock |
| `admin-web/src/components/ui/StatusBadge.tsx` | Colored badge for an `OrderStatus` with tone mapping (warning/info/accent/success/neutral/danger) | `StatusBadge`, `STATUS_TONE` | Orders, Dashboard, Riders, Categories, Products |
| `admin-web/src/types/index.ts` | TypeScript interfaces: `UserRole`, `AccountStatus`, `AuthenticatedUser`, `LoginRequest`, `AuthResponse`, `OrderStatus`, `Category`, `Product`, `InventoryRow`, `LowStockItem`, `LowStockResponse`, `Adjustment`, `OrderItem`, `OrderEvent`, `Order`, `RiderEligibility`, `DashboardSummary` | types only | All modules |

### C.5 `features/api/`

| File | What it does | Key classes/functions | Talks to |
|---|---|---|---|
| `admin-web/src/features/api/commerce.ts` | Typed API layer (`base = '/admin'`): `categoryApi` (list/get/create/update/remove), `productApi` (list/get/create/update/remove, `ProductInput` incl. optional `nameBn`, `ProductQuery` incl. `q`, `categoryId`, `availableOnly`, `minPrice`, `maxPrice`, `inStock`, `sort`, `page`, `size`), `inventoryApi` (list/get/lowStock/setStock/setThreshold/adjust/history), `orderApi` (list/get/setStatus/assign/dashboard), `riderApi` (all/eligible/pending typed `UserResponse[]`/approve/reject), `errorMessage` helper | `categoryApi`, `productApi`, `inventoryApi`, `orderApi`, `riderApi`, `errorMessage` | `apiClient`, backend `/api/v1/admin/**` |

### C.6 `pages/`

| File | What it does | Key classes/functions | Talks to |
|---|---|---|---|
| `admin-web/src/pages/DashboardPage.tsx` | Live snapshot from `orderApi.dashboard()`: Total orders, Pending orders, Revenue (delivered only), Active riders, Low-stock items; Refresh button; Recent orders table linking to `/orders` | `DashboardPage`, `refresh`, `money` | `orderApi.dashboard` |
| `admin-web/src/pages/OrdersPage.tsx` | Order management: loads all orders (`orderApi.list`) and eligible riders (`riderApi.eligible`); **client-side** search/status filter in `useMemo`; detail panel (`orderApi.get`) with items, totals, customer info, rider, event history; per-status status buttons from `ADMIN_ACTIONS` (PENDING: CONFIRMED, REJECTED, CANCELLED; CONFIRMED: PREPARING, CANCELLED; PREPARING: READY_FOR_PICKUP, CANCELLED; READY_FOR_PICKUP/ASSIGNED: CANCELLED) excluding current status; assign form shown only when status is `READY_FOR_PICKUP` with rider dropdown (name + online/offline) and Assign rider button; server errors shown via `errorMessage(err)` (for example offline rider `BDQM-0413`); `run` helper reloads orders, detail and riders after each action | `OrdersPage`, `rows`, `run` | `orderApi`, `riderApi` |
| `admin-web/src/pages/ProductsPage.tsx` | Product CRUD: filters (search, category, availability, stock, min/max price) and **sort** (relevance/price_asc/price_desc/name_asc/newest) sent to server via `productApi.list`; create/edit form (name, optional Bangla name `nameBn`, SKU, description, category, base price, discount price, image URL, available) with client validation (name required, basePrice > 0, discountPrice < basePrice); delete with confirm (soft delete on backend) | `ProductsPage`, `openCreate`, `openEdit`, `submit`, `remove` | `productApi`, `categoryApi` |
| `admin-web/src/pages/CategoriesPage.tsx` | Category CRUD: create/edit form (name, image URL, description, active), table with Edit/Delete; delete blocked by backend while category is in use | `CategoriesPage`, `submit`, `remove` | `categoryApi` |
| `admin-web/src/pages/InventoryPage.tsx` | Stock console: inventory table (product, on hand, threshold, low-stock health); "Manage" opens panel to set stock + threshold (`inventoryApi.setStock`), apply relative adjustment with required reason (`inventoryApi.adjust`), and view adjustment history (`inventoryApi.history`); link to low-stock page | `InventoryPage`, `run` | `inventoryApi` |
| `admin-web/src/pages/LowStockPage.tsx` | Low-stock alerts: stats (out of stock, low stock, total alerting) from `LowStockResponse`; search (product/SKU) and status filter (`ALL`/`LOW`/`OUT_OF_STOCK`) sent to server via `inventoryApi.lowStock` on Apply or status change; table with status badge, available flag, updated time; "Set threshold" panel saves via `inventoryApi.setThreshold` | `LowStockPage`, `applyFilters`, `clearFilters`, `saveThreshold` | `inventoryApi.lowStock`, `inventoryApi.setThreshold` |
| `admin-web/src/pages/RidersPage.tsx` | Rider approval queue and fleet list: loads all riders (`riderApi.all`), filters `PENDING` client-side for the approval table; Approve/Reject buttons call `riderApi.approve` / `riderApi.reject`; "All riders" table shows approval status and online/offline availability | `RidersPage`, `act` | `riderApi` |
| `admin-web/src/pages/AnalyticsPage.tsx` | Operational analytics from `orderApi.dashboard()`: Orders placed, Awaiting fulfilment, Delivered revenue, Approved riders, Low-stock SKUs; "Demand forecast: Unavailable — Not implemented in Phase 1" | `AnalyticsPage` | `orderApi.dashboard` |

---

## D. Flow Walkthroughs (Admin Web)

### D.1 Login, token refresh, logout, role check

1. `main.tsx` renders `App` → `AuthProvider` wraps `AppRouter`.
2. On mount `AuthProvider` registers on `apiClient`:
   - refresh handler: reads `bdqm.refreshToken` from `sessionStorage`, calls
     `refreshRequest` (`POST /api/v1/auth/refresh` `{refreshToken}`), saves the
     new pair (`apiClient.setAuthToken` + `writeRefreshToken`) and returns the
     new access token;
   - auth-failure callback: clears refresh token, sets user null and status
     `unauthenticated`.
   Then bootstrap runs once (guarded by `bootstrapStarted` ref because React
   StrictMode runs effects twice): if a refresh token exists it calls
   `POST /api/v1/auth/refresh`; the returned `user.role` must pass
   `isPrivileged` (`ADMIN`, `SUPER_ADMIN`, `STORE_MANAGER`,
   `INVENTORY_OPERATOR`), otherwise the session is cleared. While loading,
   `RequireAuth` shows "Restoring your session…".
3. **Login page:** `LoginPage.handleSubmit` → `useAuth().login(identifier, password)`
   → `loginRequest` → `POST /api/v1/auth/login` `{identifier, password}` (bare
   axios, no interceptors). `AuthProvider.login` rejects non-privileged roles
   with "This account is not permitted to use the admin console...". On success
   the access token goes to memory (`ApiClient`), refresh token to
   `sessionStorage` (`bdqm.refreshToken`), user to React state; `LoginPage`
   navigates to `from` (the blocked path) or `/`.
4. **Refresh on 401:** `ApiClient` response error handler checks status 401,
   not already retried, and a refresh handler is set; it runs
   `runSingleFlightRefresh()` (concurrent 401s share one refresh call) and
   retries the original request once with the new token. If refresh fails it
   calls `onAuthFailure`, which makes `RequireAuth` redirect to `/login`.
5. **Logout:** `AdminLayout.handleSignOut` → `useAuth().logout` →
   `apiClient.post('/auth/logout')` (best effort) → clears access token,
   refresh token, user; navigates to `/login`.
6. **Role check:** `RequireAuth` requires a signed-in user for all app routes.
   `RequireRole` on `/riders` allows only `RIDER_APPROVER_ROLES`
   (`ADMIN`, `SUPER_ADMIN`) and redirects others to `/unauthorized`.
   `AuthProvider.login`/bootstrap reject roles outside `PRIVILEGED_ROLES`.
   The backend independently enforces authorities on `/api/v1/admin/**`.

> সহজ বাংলায়: লগইন সফল হলে access token শুধু মেমোরিতে থাকে, refresh token
> ব্রাউজারের sessionStorage-এ থাকে (এটি XSS-প্রবণ, কোডে স্পষ্টভাবে লেখা আছে)।
> পেজ রিলোড করলে refresh token দিয়ে সেশন ফিরে আসে। শুধু অনুমোদিত রোল
> লগইন করতে পারে; `/riders` পেজে শুধু ADMIN ও SUPER_ADMIN ঢুকতে পারে।

### D.2 Product listing

- `ProductsPage` calls `productApi.list({search, categoryId, availableOnly})`
  → `GET /api/v1/admin/products?search=&categoryId=&availableOnly=` →
  `AdminCatalogController.products` → `CatalogService.listProducts`.
- Data source: `products` table with category name and inventory stock; soft
  deleted products are excluded.
- Filters are sent to the **server** as query parameters whenever the search
  input, category dropdown or availability dropdown changes (the `useAsync`
  deps include them). Search matches product name/SKU; `availableOnly=true`
  filters to available products; `categoryId` filters by category id.
- **Ordering:** backend returns name order (`OrderByNameAsc`); the page has no
  sort control.
- **Pagination:** none; the response is the full filtered list
  (`List<ProductResponse>`).
- Categories for the dropdown come from `categoryApi.list()` →
  `GET /api/v1/admin/categories`.

### D.3 Search, category filter, and sorting

- **Products page:** search (`q`), category, availability, stock and min/max
  price are **server-side** filters via query parameters (see D.2), and the
  sort dropdown sends `sort` (`relevance`, `price_asc`, `price_desc`,
  `name_asc`, `newest`) to the backend. The list shows optional `nameBn`.
- **Orders page:** search (matches `publicId`, `customerName`, `contactPhone`
  in memory) and status dropdown are **client-side** filters in the `useMemo`
  over the full `orderApi.list()` result (`GET /api/v1/admin/orders`). No
  sorting control; the backend returns newest first
  (`findAllByOrderByCreatedAtDesc`).
- **Low-stock page:** search (name/SKU) and status (`LOW` / `OUT_OF_STOCK`)
  are **server-side** via `inventoryApi.lowStock({search, status})` →
  `GET /api/v1/admin/inventory/low-stock`. The backend sorts out-of-stock
  first, then quantity, then name.
- **Inventory page:** no search or sort; `inventoryApi.list()` returns rows
  in backend order.

### D.4 Product detail, add to cart, cart update

The admin web has **no cart and no product detail page** (product editing is
inline in `ProductsPage`). Relevant admin actions instead:

- **Create product:** `POST /api/v1/admin/products` → backend creates the
  product AND a zero-stock `inventory` row (threshold 5).
- **Update product:** `PUT /api/v1/admin/products/{publicId}`.
- **Delete product:** `DELETE /api/v1/admin/products/{publicId}` (soft delete;
  it can no longer be ordered).
- **Stock update:** `InventoryPage` → `inventoryApi.setStock` →
  `PUT /api/v1/admin/inventory/{productPublicId}/stock` `{quantityOnHand,
  reorderThreshold}`; relative adjustment → `inventoryApi.adjust` →
  `POST /api/v1/admin/inventory/{productPublicId}/adjust` `{delta, reason}`
  (reason required in the UI; backend writes an `inventory_adjustments` row);
  history → `GET /api/v1/admin/inventory/{productPublicId}/history`.
- Product details are viewed on the customer app (not in admin web).

### D.5 Checkout / place order, stock reduction, idempotency (admin view)

The admin web does **not** place orders. Orders are created only by the
customer app via `POST /api/v1/customer/checkout` (COD only, idempotency key,
pessimistic stock lock, stock deducted at that moment). The admin's part:

1. A new order appears as `PENDING` in `OrdersPage` (`GET /api/v1/admin/orders`).
2. Admin opens "Details" → `GET /api/v1/admin/orders/{publicId}` shows items,
   amounts (subtotal, discount, delivery, total), customer name/phone/address,
   notes, rider name, and the event history.
3. Admin moves the order forward with the status buttons → `orderApi.setStatus`
   → `POST /api/v1/admin/orders/{publicId}/status` `{status, note}`.
4. If the admin sets `CANCELLED` (or an admin calls `REJECTED` through the
   API), the backend `OrderService.transition` restores stock for every item
   (`InventoryService.restoreForCancellation`, adjustment reason
   `ORDER_CANCELLED`). The UI offers only `CANCELLED` among cancellation-type
   statuses (`ADMIN_ACTIONS`).
5. Idempotency is enforced on the customer checkout side (unique
   `orders.idempotency_key`); the admin console never creates orders, so it
   does not send an idempotency key.

### D.6 Order status lifecycle and admin permissions

State machine (backend
`backend/src/main/java/com/bdquickmart/modules/order/OrderStatus.java`):

```
PENDING → CONFIRMED | CANCELLED | REJECTED
CONFIRMED → PREPARING | CANCELLED
PREPARING → READY_FOR_PICKUP | CANCELLED
READY_FOR_PICKUP → ASSIGNED | CANCELLED
ASSIGNED → PICKED_UP | CANCELLED
PICKED_UP → OUT_FOR_DELIVERY | FAILED_DELIVERY
OUT_FOR_DELIVERY → DELIVERED | FAILED_DELIVERY
DELIVERED, CANCELLED, REJECTED, FAILED_DELIVERY → terminal
```

- **Admin/operational roles** may set any state allowed by the machine
  **except** the four rider-only statuses `PICKED_UP`, `OUT_FOR_DELIVERY`,
  `DELIVERED`, `FAILED_DELIVERY` (backend throws FORBIDDEN). The UI's
  `ADMIN_ACTIONS` in `OrdersPage.tsx` is a per-status map:
  PENDING → CONFIRMED, REJECTED, CANCELLED; CONFIRMED → PREPARING, CANCELLED;
  PREPARING → READY_FOR_PICKUP, CANCELLED; READY_FOR_PICKUP / ASSIGNED →
  CANCELLED. It hides the button matching the current status.
- **Rider** may only set `PICKED_UP`, `OUT_FOR_DELIVERY`, `DELIVERED`,
  `FAILED_DELIVERY` on orders assigned to them (rider app
  `DeliveryScreen`).
- **Customer** cannot change status; it only polls its order detail.
- Every transition is validated by `OrderStatus.canTransitionTo` and recorded
  in `order_status_events` (shown in the admin detail "History" list).

### D.7 Admin assigns rider → rider sees assignment → marks delivered

1. **Admin:** `OrdersPage` loads eligible riders with
   `riderApi.eligible()` → `GET /api/v1/admin/riders/eligible`
   (`AdminRiderController.eligible` → `RiderService.eligibleRiders`, ACTIVE
   only, each with `online`). The assign form appears only when the selected
   order's status is `READY_FOR_PICKUP`.
2. Admin selects a rider and clicks "Assign rider" → `orderApi.assign` →
   `POST /api/v1/admin/orders/{publicId}/assign` `{riderPublicId}` →
   `AdminOrderController.assign` → `OrderService.assignRider`: order status
   must be `READY_FOR_PICKUP`; rider must be role `RIDER` with status `ACTIVE`
   (else 409 `BDQM-0414`); rider must be online in `rider_availability` (else
   409 `BDQM-0413`); rider must have no active deliveries (counted in
   `ASSIGNED`, `PICKED_UP`, `OUT_FOR_DELIVERY`) — otherwise `CONFLICT`. The
   order becomes `ASSIGNED` with `riderId`/`assignedAt` and event "Rider
   assigned: <name>". `run` reloads orders, detail and riders; errors are
   shown via `errorMessage(err)`.
3. **Rider app:** `GET /api/v1/rider/orders/assigned` shows the order on the
   Dashboard/Assignments screens; `DeliveryScreen` sends
   `POST /api/v1/rider/orders/{publicId}/status` for `PICKED_UP`,
   `OUT_FOR_DELIVERY`, then `DELIVERED` or `FAILED_DELIVERY`.
4. **Admin sees the result:** admin pages do not auto-poll; clicking Refresh
   or reloading the page re-fetches `orderApi.list()`/`orderApi.get()` and the
   dashboard. The order status badge updates to `PICKED_UP`,
   `OUT_FOR_DELIVERY`, `DELIVERED`, etc., and the event history shows each
   step. `GET /api/v1/admin/orders/assignments/available` still exists on the
   backend but is no longer used by the admin web.

### D.8 Wishlist, reorder, low-stock alert

- **Wishlist / reorder:** not part of the admin web (customer app only).
- **Low-stock alert (admin):**
  1. `LowStockPage` calls `inventoryApi.lowStock({search, status})` →
     `GET /api/v1/admin/inventory/low-stock?search=&status=` →
     `AdminInventoryController.lowStock` → `InventoryService.listLowStock`.
  2. Low stock is a **derived state** (`quantityOnHand <= reorderThreshold`);
     there are no alert records. Status is `OUT_OF_STOCK` when quantity is 0,
     else `LOW`. Response `LowStockResponse`:
     `{items, totalItems, lowCount, outOfStockCount}`; items carry
     `productPublicId, productName, sku, quantityOnHand, reorderThreshold,
     status, available, updatedAt`. The three `StatCard`s show the counts.
  3. Search is applied by `applyFilters` (Apply button or Enter); the status
     `<select>` changes the `useAsync` dependency and reloads immediately.
  4. "Set threshold" opens a small panel; `saveThreshold` →
     `inventoryApi.setThreshold` →
     `PUT /api/v1/admin/inventory/{productPublicId}/threshold`
     `{reorderThreshold}` → `InventoryService.setThreshold` (no adjustment row
     is written). Raising the threshold above stock keeps the alert active;
     lowering below stock resolves it.
  5. Replenishment via `InventoryPage` (`setStock` or `adjust`) moves the
     product out of the low-stock list automatically on next load.
  6. Dashboard `lowStockItems` and Analytics "Low-stock SKUs" come from
     `InventoryService.countLowStock` via `GET /api/v1/admin/dashboard/summary`.

### D.9 Language switching (Bangla / English)

Not implemented in the admin web. The console is English-only; there is no
i18n library, no language setting and no locale storage. Language switching
exists only in the customer and rider Flutter apps (`LocaleController`, prefs
key `app_locale`).

### D.10 Rider online/offline availability

- **View only:** `RidersPage` loads all riders with `riderApi.all()` →
  `GET /api/v1/admin/riders` → `AdminRiderController.all`, which maps each
  RIDER user to `RiderEligibilityResponse {publicId, fullName, phone, status,
  online}` using `RiderService.isOnline(userId)`. The "All riders" table shows
  "Online" / "Offline".
- `OrdersPage` also shows online/offline next to each rider in the assignment
  dropdown (`riderApi.eligible()`, which includes `online`).
- Admin cannot change availability; only the rider app toggles it via
  `POST /api/v1/rider/availability`. Assignment does **not** require the rider
  to be online (backend `OrderService.assignRider` checks ACTIVE status and
  active-delivery count only).

---

## E. API Endpoints Used by the Admin Web

Base URL: `appConfig.apiBaseUrl` (`VITE_API_BASE_URL`, local default
`http://localhost:8080/api/v1`). Every call except login/refresh goes through
`ApiClient` with `Authorization: Bearer <accessToken>`.

| Method | Path | Role | Backend Controller.method | Backend Service method | Tables touched |
|---|---|---|---|---|---|
| POST | `/api/v1/auth/login` | Public | `AuthController.login` | `AuthService.login` | users, refresh_tokens |
| POST | `/api/v1/auth/refresh` | Public | `AuthController.refresh` | `AuthService.refresh` | refresh_tokens, users |
| POST | `/api/v1/auth/logout` | Authenticated | `AuthController.logout` | `AuthService.logout` | refresh_tokens, users |
| GET | `/api/v1/admin/categories` | ADMIN, SUPER_ADMIN, STORE_MANAGER, INVENTORY_OPERATOR | `AdminCatalogController.categories` | `CatalogService.listCategories` | categories |
| GET | `/api/v1/admin/categories/{publicId}` | same four roles | `AdminCatalogController.category` | `CatalogService.getCategory` | categories |
| POST | `/api/v1/admin/categories` | same four roles | `AdminCatalogController.createCategory` | `CatalogService.createCategory` | categories |
| PUT | `/api/v1/admin/categories/{publicId}` | same four roles | `AdminCatalogController.updateCategory` | `CatalogService.updateCategory` | categories |
| DELETE | `/api/v1/admin/categories/{publicId}` | same four roles | `AdminCatalogController.deleteCategory` | `CatalogService.deleteCategory` | categories, products (in-use check) |
| GET | `/api/v1/admin/products` | same four roles | `AdminCatalogController.products` | `ProductSearchService.search` | products, categories, inventory, product_keywords, search_synonyms |
| GET | `/api/v1/admin/products/{publicId}` | same four roles | `AdminCatalogController.product` | `CatalogService.getProduct` | products, categories, inventory |
| POST | `/api/v1/admin/products` | same four roles | `AdminCatalogController.createProduct` | `CatalogService.createProduct` | products, inventory, categories |
| PUT | `/api/v1/admin/products/{publicId}` | same four roles | `AdminCatalogController.updateProduct` | `CatalogService.updateProduct` | products, categories, inventory |
| DELETE | `/api/v1/admin/products/{publicId}` | same four roles | `AdminCatalogController.deleteProduct` | `CatalogService.deleteProduct` | products |
| GET | `/api/v1/admin/inventory` | same four roles | `AdminInventoryController.all` | `InventoryService.list` | inventory, products |
| GET | `/api/v1/admin/inventory/low-stock` | same four roles | `AdminInventoryController.lowStock` | `InventoryService.listLowStock` | inventory, products |
| GET | `/api/v1/admin/inventory/{productPublicId}` | same four roles | `AdminInventoryController.one` | `InventoryService.getByProductPublicId` | inventory, products |
| GET | `/api/v1/admin/inventory/{productPublicId}/history` | same four roles | `AdminInventoryController.history` | `InventoryService.history` | inventory_adjustments, inventory, products |
| PUT | `/api/v1/admin/inventory/{productPublicId}/stock` | same four roles | `AdminInventoryController.setStock` | `InventoryService.setStock` | inventory, inventory_adjustments, products |
| PUT | `/api/v1/admin/inventory/{productPublicId}/threshold` | same four roles | `AdminInventoryController.setThreshold` | `InventoryService.setThreshold` | inventory, products |
| POST | `/api/v1/admin/inventory/{productPublicId}/adjust` | same four roles | `AdminInventoryController.adjust` | `InventoryService.adjust` | inventory, inventory_adjustments, products |
| GET | `/api/v1/admin/orders` | same four roles | `AdminOrderController.orders` | `OrderService.listAll` | orders, order_items, order_status_events, users |
| GET | `/api/v1/admin/orders/{publicId}` | same four roles | `AdminOrderController.order` | `OrderService.getOrder` | orders, order_items, order_status_events, users |
| POST | `/api/v1/admin/orders/{publicId}/status` | same four roles | `AdminOrderController.status` | `OrderService.transition(riderAction=false)` | orders, order_status_events, inventory, inventory_adjustments (on cancellation) |
| POST | `/api/v1/admin/orders/{publicId}/assign` | same four roles | `AdminOrderController.assign` | `OrderService.assignRider` | orders, order_status_events, users |
| GET | `/api/v1/admin/orders/assignments/available` | same four roles | `AdminOrderController.availableAssignments` | `OrderService.availableAssignments` | orders, order_items, order_status_events |
| GET | `/api/v1/admin/dashboard/summary` | same four roles | `AdminOrderController.dashboard` | `OrderService.dashboard` | orders, users, inventory |
| GET | `/api/v1/admin/riders` | `PERM_APPROVE_RIDERS` (ADMIN, SUPER_ADMIN) | `AdminRiderController.all` | `RiderService.isOnline` per user | users, rider_availability |
| GET | `/api/v1/admin/riders/eligible` | `PERM_APPROVE_RIDERS` | `AdminRiderController.eligible` | `RiderService.eligibleRiders`, `RiderService.isOnline` | users, rider_availability |
| GET | `/api/v1/admin/riders/pending` | `PERM_APPROVE_RIDERS` | `AdminRiderController.pending` | `AuthService.pendingRiders` | users |
| POST | `/api/v1/admin/riders/{publicId}/approve` | `PERM_APPROVE_RIDERS` | `AdminRiderController.approve` | `AuthService.approveRider` | users |
| POST | `/api/v1/admin/riders/{publicId}/reject` | `PERM_APPROVE_RIDERS` | `AdminRiderController.reject` | `AuthService.rejectRider` | users |

`orderApi.availableAssignments` was removed from `commerce.ts` in Step 2
(unused; the backend route still exists). `riderApi.pending` is typed
`UserResponse[]` and is not called by any page (RidersPage uses `riderApi.all`
and filters PENDING client-side).

---

## F. Database (Admin-Relevant View)

The admin web never touches the database directly; it uses the API. Tables
behind its pages (full schema in `backend/CODE_GUIDE.md`):

- **users** — `public_id`, `full_name`, `email`, `phone`, `role`, `status`
  (rider approval changes PENDING → ACTIVE or REJECTED).
- **refresh_tokens** — `token_hash`, `family_id`, `user_id`, `expires_at`,
  `revoked_at`.
- **categories** — `public_id`, `name`, `description`, `image_url`,
  `is_active`, `deleted_at`.
- **products** — `public_id`, `name`, `description`, `sku`, `category_id`,
  `base_price`, `discount_price`, `image_url`, `is_available`, `deleted_at`.
- **inventory** — `product_id`, `quantity_on_hand`, `reorder_threshold`.
- **inventory_adjustments** — `public_id`, `product_id`, `delta`,
  `quantity_after`, `reason`, `reference`, `created_at`.
- **orders** — `public_id`, `idempotency_key`, `customer_id`, `rider_id`,
  `status`, `payment_method` (`COD`), `delivery_address`, `contact_phone`,
  `notes`, totals, `assigned_at`, `picked_up_at`, `delivered_at`.
- **order_items** — `order_id`, `product_name`, `unit_price`, `quantity`,
  `line_total`.
- **order_status_events** — `order_id`, `from_status`, `to_status`, `note`,
  `created_at`.
- **rider_availability** — `user_id`, `online`, `updated_at`.
- **low_stock_products** (V4 view) — derived low-stock projection.

```mermaid
erDiagram
    USERS ||--o{ ORDERS : "places as customer"
    USERS ||--o{ ORDERS : "delivers as rider"
    USERS ||--o| RIDER_AVAILABILITY : "sets"
    USERS ||--o{ REFRESH_TOKENS : "owns"
    CATEGORIES ||--o{ PRODUCTS : "groups"
    PRODUCTS ||--|| INVENTORY : "has stock"
    PRODUCTS ||--o{ INVENTORY_ADJUSTMENTS : "audited by"
    PRODUCTS ||--o{ ORDER_ITEMS : "snapshotted in"
    PRODUCTS ||--o{ PRODUCT_KEYWORDS : "has search keywords"
    ORDERS ||--|{ ORDER_ITEMS : "contains"
    ORDERS ||--o{ ORDER_STATUS_EVENTS : "records"

    USERS {
        bigint id PK
        varchar public_id
        varchar email
        varchar phone
        varchar full_name
        varchar role
        varchar status
    }
    REFRESH_TOKENS {
        bigint id PK
        varchar token_hash
        varchar family_id
        bigint user_id FK
        timestamptz expires_at
        timestamptz revoked_at
    }
    CATEGORIES {
        bigint id PK
        varchar public_id
        varchar name
        boolean is_active
        timestamptz deleted_at
    }
    PRODUCTS {
        bigint id PK
        varchar public_id
        varchar name
        varchar name_bn
        varchar sku
        bigint category_id FK
        numeric base_price
        numeric discount_price
        boolean is_available
        timestamptz deleted_at
    }
    PRODUCT_KEYWORDS {
        bigint id PK
        bigint product_id FK
        varchar keyword
    }
    SEARCH_SYNONYMS {
        bigint id PK
        varchar term
        varchar mapped_term
    }
    INVENTORY {
        bigint id PK
        bigint product_id FK
        integer quantity_on_hand
        integer reorder_threshold
    }
    INVENTORY_ADJUSTMENTS {
        bigint id PK
        varchar public_id
        bigint product_id FK
        integer delta
        integer quantity_after
        varchar reason
        varchar reference
    }
    ORDERS {
        bigint id PK
        varchar public_id
        varchar idempotency_key
        bigint customer_id FK
        bigint rider_id FK
        varchar status
        varchar payment_method
        numeric subtotal_amount
        numeric discount_amount
        numeric delivery_fee
        numeric total_amount
    }
    ORDER_ITEMS {
        bigint id PK
        bigint order_id FK
        varchar product_name
        numeric unit_price
        integer quantity
        numeric line_total
    }
    ORDER_STATUS_EVENTS {
        bigint id PK
        bigint order_id FK
        varchar from_status
        varchar to_status
        varchar note
    }
    RIDER_AVAILABILITY {
        bigint user_id PK
        boolean online
        timestamptz updated_at
    }
```

Flyway migrations (applied out-of-band; the app never runs them):

| Version | File | Purpose |
|---|---|---|
| V1 | `backend/src/main/resources/db/migration/V1__init_auth_schema.sql` | `users`, `refresh_tokens` |
| V2 | `backend/src/main/resources/db/migration/V2__commerce_schema.sql` | `categories`, `products`, `inventory`, `inventory_adjustments`, `orders`, `order_items`, `order_status_events`, `rider_availability` |
| V3 | `backend/src/main/resources/db/migration/V3__wishlist_schema.sql` | `wishlists` |
| V4 | `backend/src/main/resources/db/migration/V4__inventory_low_stock.sql` | low-stock partial index + `low_stock_products` view |
| V5 | `backend/src/main/resources/db/migration/V5__search_schema.sql` | `pg_trgm`, `products.name_bn`, trigram GIN indexes, `product_keywords`, `search_synonyms` + small synonym seed |
| V6 | `backend/src/main/resources/db/migration/V6__recommendation_indexes.sql` | recommendation indexes (`idx_order_items_product`, `idx_orders_customer_status`, `idx_orders_delivered_created`) |

---

## G. Sequence Diagrams

### G.1 Login (admin web)

```mermaid
sequenceDiagram
    autonumber
    participant LP as LoginPage
    participant AP as AuthProvider
    participant AA as authApi (bare axios)
    participant BE as Backend /api/v1/auth
    participant CL as ApiClient
    participant SS as sessionStorage

    LP->>AP: login(identifier, password)
    AP->>AA: loginRequest(identifier, password)
    AA->>BE: POST /api/v1/auth/login
    BE-->>AA: 200 ApiResponse data AuthResponse
    AA-->>AP: AuthResponse
    AP->>AP: isPrivileged(user.role)
    alt not privileged
        AP-->>LP: Error message shown
    else privileged
        AP->>CL: setAuthToken(accessToken)
        AP->>SS: writeRefreshToken(refreshToken) key bdqm.refreshToken
        AP-->>LP: user set, status authenticated
        LP->>LP: navigate to from or /
    end
    Note over CL,BE: Later a request returns 401
    CL->>AP: refresh handler
    AP->>AA: refreshRequest(refreshToken)
    AA->>BE: POST /api/v1/auth/refresh
    BE-->>AA: new token pair
    AP->>CL: setAuthToken and retry original request once
```

### G.2 Place order (what the admin needs to know)

The admin web does not place orders; it processes orders created by the
customer app:

```mermaid
sequenceDiagram
    autonumber
    participant CApp as Customer App
    participant BE as Backend
    participant OP as OrdersPage
    participant OA as orderApi

    CApp->>BE: POST /api/v1/customer/checkout COD with idempotencyKey
    BE-->>CApp: 201 OrderResponse status PENDING
    OP->>OA: list()
    OA->>BE: GET /api/v1/admin/orders
    BE-->>OA: orders including the new PENDING order
    OP->>OA: setStatus(publicId, CONFIRMED, note)
    OA->>BE: POST /api/v1/admin/orders/{publicId}/status
    BE-->>OA: OrderResponse status CONFIRMED
    OP->>OA: setStatus(publicId, PREPARING, note)
    OA->>BE: POST /api/v1/admin/orders/{publicId}/status
    OP->>OA: setStatus(publicId, READY_FOR_PICKUP, note)
    OA->>BE: POST /api/v1/admin/orders/{publicId}/status
```

### G.3 Rider delivery (admin assigns, rider delivers)

```mermaid
sequenceDiagram
    autonumber
    participant OP as OrdersPage
    participant RA as riderApi
    participant OA as orderApi
    participant BE as Backend
    participant RApp as Rider App

    OP->>RA: eligible()
    RA->>BE: GET /api/v1/admin/riders/eligible
    BE-->>RA: ACTIVE riders with online flag
    OP->>OA: assign(publicId, riderPublicId)
    OA->>BE: POST /api/v1/admin/orders/{publicId}/assign
    BE->>BE: OrderService.assignRider checks status, ACTIVE rider, active count
    BE-->>OA: OrderResponse status ASSIGNED
    RApp->>BE: GET /api/v1/rider/orders/assigned
    RApp->>BE: POST /api/v1/rider/orders/{publicId}/status PICKED_UP
    RApp->>BE: POST /api/v1/rider/orders/{publicId}/status OUT_FOR_DELIVERY
    RApp->>BE: POST /api/v1/rider/orders/{publicId}/status DELIVERED
    OP->>OA: get(publicId) on refresh or Details click
    OA->>BE: GET /api/v1/admin/orders/{publicId}
    BE-->>OA: OrderResponse status DELIVERED with events
```

---

## H. Error Handling and Security

- **Envelope:** every backend response is
  `{success, code, message, data, path, timestamp, traceId}`.
  `ApiClient.unwrap` returns `body.data` when `success` is true; otherwise it
  throws `ApiError` with the backend message (e.g. `BDQM-0403`, `BDQM-0409`).
  `errorMessage` in `commerce.ts` extracts a readable message for inline
  alerts.
- **Auth calls:** `authApi.ts` uses a separate bare axios instance with no
  interceptors so a 401 from login/refresh never starts a refresh loop; it
  converts backend messages into clean `Error` text.
- **401 handling:** `ApiClient` has a response error interceptor: on 401, not
  already retried, with a refresh handler registered, it runs
  `runSingleFlightRefresh()` (one shared refresh promise for concurrent
  requests), stores the new pair and retries once. On failure it calls
  `onAuthFailure` → user cleared → `RequireAuth` redirects to `/login`.
- **Token storage (documented risk):** access token only in memory in
  `ApiClient`; refresh token in `sessionStorage` key `bdqm.refreshToken`.
  `admin-web/src/features/auth/session.ts` and `admin-web/README.md` state
  clearly that this is XSS-exposed and not HttpOnly-cookie protection. Moving
  to HttpOnly cookies would change the backend auth contract for all clients
  and is not implemented.
- **Role enforcement:** client guards `RequireAuth`, `RequireRole`
  (`RIDER_APPROVER_ROLES` for `/riders`), and `isPrivileged` in
  `AuthProvider`; server `SecurityConfig` enforces authorities:
  `/api/v1/admin/**` for the four operational roles,
  `/api/v1/admin/riders/**` only for `PERM_APPROVE_RIDERS` (ADMIN,
  SUPER_ADMIN), `POST /api/v1/admin/users/provision` only for SUPER_ADMIN.
- **Security headers:** `admin-web/vercel.json` sets `X-Content-Type-Options:
  nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy`,
  `Permissions-Policy`, and `Strict-Transport-Security`. There is **no
  Content-Security-Policy**.
- **CORS:** the backend `WebConfig` allows the production origin
  `https://bdquickmart.vercel.app` plus localhost dev origins; credentials are
  allowed so `*` is invalid. If the Vercel origin changes, update
  `APP_CORS_ALLOWED_ORIGINS` on Render.
- **Environment values:** `VITE_*` values are baked into the browser bundle
  and are public; `.env.example` warns never to put secrets there.

---

## I. How to Demo and Prove It Live

### Run locally

1. Start backend: `.\start-backend.ps1` from repo root (loads root `.env`),
   or `cd backend && mvn spring-boot:run` with env vars; check
   `http://localhost:8080/api/v1/health`.
2. Configure admin web: copy `admin-web/.env.example` to `admin-web/.env`
   (default `VITE_API_BASE_URL=http://localhost:8080/api/v1`,
   `VITE_IS_DEVELOPMENT=true`). `VITE_API_BASE_URL` origin must be in the
   backend's `APP_CORS_ALLOWED_ORIGINS` (defaults include
   `http://localhost:5173`).
3. Run: `cd admin-web && npm ci && npm run dev` (Vite dev server, default
   `http://localhost:5173`).
4. Checks: `npm run lint` (oxlint) and `npm run build` (`tsc -b && vite build`).
   There is no automated test suite.
5. Login needs a privileged account. Create one via the SUPER_ADMIN
   provisioning endpoint `POST /api/v1/admin/users/provision` (SUPER_ADMIN
   only) or the opt-in bootstrap runner (`APP_BOOTSTRAP_ADMIN_ENABLED=true`
   with `app.bootstrap.admin.*` placeholders); never commit real passwords.

### Prove in the browser DevTools (Network tab)

- **Login:** submit form → `POST /api/v1/auth/login` → 200 with
  `data.accessToken`, `data.refreshToken`, `data.user.role`. Next request has
  `Authorization: Bearer ...`. Reload the page → `POST /api/v1/auth/refresh`
  restores the session.
- **Role guard:** log in as STORE_MANAGER and open `/riders` → redirected to
  `/unauthorized`; direct `GET /api/v1/admin/riders` returns 403 `BDQM-0403`.
  Log in as CUSTOMER → login rejected with a message.
- **Product list:** `/products` → `GET /api/v1/admin/products` (add
  `?search=...&categoryId=...&availableOnly=true` via the filter controls);
  response is name-ordered and unpaginated.
- **Low-stock alert:** `/inventory/low-stock` → `GET
  /api/v1/admin/inventory/low-stock`; response has `totalItems`, `lowCount`,
  `outOfStockCount`, `items`; set a threshold → `PUT
  /api/v1/admin/inventory/{productPublicId}/threshold`.
- **Stock adjustment:** `/inventory` → Manage → Save stock (`PUT .../stock`) or
  Apply adjustment (`POST .../adjust` with reason) → history reloads
  (`GET .../history`).
- **Order lifecycle:** `/orders` → Details (`GET /api/v1/admin/orders/{publicId}`)
  → click CONFIRMED → `POST /api/v1/admin/orders/{publicId}/status` `{status:
  "CONFIRMED", note}` → 200; then PREPARING, READY_FOR_PICKUP.
- **Assign rider:** with status READY_FOR_PICKUP select rider → Assign rider
  → `POST /api/v1/admin/orders/{publicId}/assign` `{riderPublicId}` → 200 with
  status `ASSIGNED`. The dropdown is filled from
  `GET /api/v1/admin/riders/eligible`; an offline rider returns 409
  `BDQM-0413` and a non-active rider 409 `BDQM-0414`, shown in the page error
  box.
- **Rider approval:** `/riders` → Approve → `POST
  /api/v1/admin/riders/{publicId}/approve` → user status ACTIVE; the rider
  appears in the eligible list for assignment.
- **Dashboard/Analytics:** `GET /api/v1/admin/dashboard/summary` returns
  `totalOrders`, `pendingOrders`, `revenue`, `activeRiders`, `lowStockItems`,
  `recentOrders`; Analytics shows "Demand forecast: Unavailable — Not
  implemented in Phase 1".
- **Logout:** Sign out → `POST /api/v1/auth/logout` → 200 → `/login`; the
  refresh token is removed from sessionStorage.

---

## J. Not Implemented / Known Limitations (Honest List)

- **No automated tests:** `admin-web/package.json` has no `test` script and no
  test runner dependency; only `npm run lint` and `npm run build` exist.
- **Refresh token in `sessionStorage` is XSS-exposed** (documented in
  `admin-web/src/features/auth/session.ts` and `admin-web/README.md`); not
  HttpOnly-cookie based. No Content-Security-Policy in `vercel.json`.
- **No WebSocket client:** `VITE_WS_BASE_URL` / `wsBaseUrl` is declared but no
  code connects to `/ws/tracking`.
- **No demand forecasting / AI:** `AnalyticsPage` explicitly shows
  "Demand forecast: Unavailable — Not implemented in Phase 1".
- **No language switching (English only).**
- **No customer or rider management pages** other than rider approval; there
  is no UI to provision privileged users (`POST /api/v1/admin/users/provision`
  exists on the backend but has no page).
- **Admin pages do not auto-refresh/poll:** order status changes made by
  riders appear only after a manual reload or clicking Details/Refresh.
- **Client-side filtering on Orders page:** it loads all orders
  (`orderApi.list()`) and filters search/status in memory; there is no order
  pagination or server-side order search. **Products** filters and sort are
  server-side; other lists use backend order.
- **Dev fallback literal:** `env.ts` keeps `'http://localhost:8080/api/v1'`
  as a `??` fallback, which remains in the built bundle when env is missing.
- **Category/Product "Status" column reuses `StatusBadge`** with
  `CONFIRMED`/`CANCELLED` to display active/inactive, which is a visual reuse
  of order status tones rather than real category/product statuses.

---

## K. Where to Change What (Cheat Sheet)

| I want to change... | Edit this file |
|---|---|
| API base URL, timeout, app name | `admin-web/src/lib/config/env.ts`, `admin-web/.env.example`, `admin-web/vercel.json` |
| HTTP client, bearer header, 401 refresh | `admin-web/src/lib/api/client.ts` |
| Auth session logic, login/logout, bootstrap | `admin-web/src/features/auth/AuthProvider.tsx` |
| Login/refresh HTTP calls | `admin-web/src/features/auth/authApi.ts` |
| Refresh token storage key/mechanism | `admin-web/src/features/auth/session.ts` |
| Allowed roles for console and rider approval | `admin-web/src/features/auth/roles.ts` |
| Routes and role guards | `admin-web/src/app/router.tsx` |
| Sidebar navigation and Sign out | `admin-web/src/components/layout/AdminLayout.tsx` |
| API endpoint wrappers | `admin-web/src/features/api/commerce.ts` |
| Shared types | `admin-web/src/types/index.ts` |
| Dashboard cards and recent orders | `admin-web/src/pages/DashboardPage.tsx` |
| Order lifecycle buttons and rider assignment UI | `admin-web/src/pages/OrdersPage.tsx` (`ADMIN_ACTIONS`) |
| Product CRUD form, filters and sort | `admin-web/src/pages/ProductsPage.tsx` |
| Admin API wrappers / types | `admin-web/src/features/api/commerce.ts`, `admin-web/src/types/index.ts` |
| Category CRUD form | `admin-web/src/pages/CategoriesPage.tsx` |
| Stock set/adjust/history UI | `admin-web/src/pages/InventoryPage.tsx` |
| Low-stock filters and threshold editing | `admin-web/src/pages/LowStockPage.tsx` |
| Rider approve/reject and fleet table | `admin-web/src/pages/RidersPage.tsx` |
| Analytics cards / forecast placeholder | `admin-web/src/pages/AnalyticsPage.tsx` |
| Table, stat card, status badge look | `admin-web/src/components/ui/` and `admin-web/src/index.css` |
| Vercel rewrites/headers | `admin-web/vercel.json` |
