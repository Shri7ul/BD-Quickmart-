# BD QuickMart — Rider App Code Guide (Viva Reference)

This guide explains the Flutter rider app (`rider-app/`) from the real source
code. Every path is relative to the repository root (`BD-Quickmart-`).
No secrets are shown; use placeholders like `<your-api-base-url>`.

> সহজ বাংলায়: এটি রাইডারদের Flutter অ্যাপ। নতুন রাইডার রেজিস্টার করলে
> অ্যাকাউন্ট PENDING থাকে; অ্যাডমিন approve করলে ACTIVE হয়। তারপর রাইডার
> online/offline টগল করতে পারে, নিজের অ্যাসাইন করা অর্ডার দেখতে পারে এবং
> pickup → out for delivery → delivered ধাপে স্টেটাস আপডেট করতে পারে।

---

## A. Purpose and Tech Stack

Purpose: riders register (pending admin approval), sign in, toggle
online/offline availability, view assigned deliveries, and update delivery
status (`PICKED_UP`, `OUT_FOR_DELIVERY`, `DELIVERED`, `FAILED_DELIVERY`).

| Item | Value (from `rider-app/pubspec.yaml`) |
|---|---|
| Framework | Flutter (Dart 3), app version `0.2.0+3` |
| Routing | `go_router` ^14.6.2 |
| State | `provider` ^6.1.5 (`ChangeNotifier` controllers) |
| HTTP | `dio` ^5.7.0 with custom `ApiClient` (single-flight refresh) |
| Token storage | `flutter_secure_storage` ^9.2.2 |
| Local key-value | `shared_preferences` ^2.5.5 (server URL override, locale) |
| Logging | `logger` ^2.5.0 |
| Localization | `flutter_localizations` + hand-written `AppLocalizations` |
| Android id | `com.bdquickmart.rider_app` (`rider-app/android/app/build.gradle.kts`) |
| Build config | `rider-app/dart-defines/production.json.example` (`API_BASE_URL`, `WS_BASE_URL`, `IS_DEVELOPMENT`) |
| Not included | no maps, no geolocation plugin, no push notifications |

---

## B. Folder Tree (2–3 levels)

```
rider-app/
├── pubspec.yaml                 Dependencies and app version
├── dart-defines/
│   └── production.json.example  Build-time config keys
├── android/                     Android project (release signing, INTERNET permission)
├── ios/                         iOS project shell
├── assets/                      App assets
├── lib/
│   ├── main.dart                Composition root: prefs, config, ApiClient, AuthController(RIDER, pendingAllowed), runApp
│   ├── app/
│   │   └── app.dart             RiderApp: MultiProvider + MaterialApp.router
│   ├── core/
│   │   ├── config/              AppConfig (indigo theme color, unused location constants), AppLogger, ServerConfig
│   │   ├── localization/        AppLocalizations (rider vocabulary), LocaleController
│   │   ├── network/             ApiClient (dio + refresh), ApiException
│   │   ├── router/              AppRoutes and createAppRouter (pending allowed for riders)
│   │   ├── storage/             KeyValueStore, PrefsKeyValueStore, TokenStorage
│   │   ├── theme/               AppTheme
│   │   └── widgets/             AppScaffold, EmptyState, StatusPill, RiderNav
│   └── features/
│       ├── auth/                AuthApi, models, AuthController, login/register/pending/splash screens
│       ├── assignments/         RiderApi, RiderOrderModel, AssignmentsScreen, unused DeliveryAssignment model
│       ├── availability/        Unused RiderStatus/RiderLocation domain model
│       ├── dashboard/           DashboardScreen (availability switch, metrics, active delivery)
│       ├── delivery/            DeliveryScreen (status workflow)
│       ├── earnings/            EarningsScreen (delivered order count and total order value)
│       └── profile/             ProfileScreen (account, language, sign out; Vehicle/Documents tiles inert)
└── test/                        app_test, auth_test, availability_test
```

---

## C. File-by-File Table

### C.1 Entry, app shell and `core/`

| File | What it does | Key classes/functions | Talks to |
|---|---|---|---|
| `rider-app/lib/main.dart` | Loads prefs, `ServerConfig`, `LocaleController`; creates `ApiClient`, `AuthApi`, `AuthController(allowedRole: 'RIDER', pendingAllowed: true)`; calls `attach()` and `bootstrap()`; runs `RiderApp` | `main` | `ApiClient`, `AuthController` |
| `rider-app/lib/app/app.dart` | `RiderApp` `StatefulWidget`; `MultiProvider` (AuthController, ServerConfig, ApiClient, LocaleController); `MaterialApp.router` title "BD QuickMart Rider", locale from controller | `RiderApp`, `_RiderAppState.build` | Router, theme, localizations |
| `rider-app/lib/core/config/app_config.dart` | Compile-time config: `apiBaseUrl` (dev default `http://10.0.2.2:8080/api/v1`), `wsBaseUrl`, timeout 30 s, supported locales `bn`/`en`, default `bn`; also defines `locationUpdateInterval` (10 s) and `locationFreshnessWindow` (30 s) constants that are not used by any code | `AppConfig` | `ApiClient` |
| `rider-app/lib/core/config/env.dart` | Static logging wrapper | `AppLogger.d/i/w/e` | All screens |
| `rider-app/lib/core/config/server_config.dart` | Runtime base-URL override in prefs key `bdqm.server.baseUrl`; login screen dialog uses it | `ServerConfig.load`, `setBaseUrl`, `isOverridden` | `ApiClient`, `LoginScreen` |
| `rider-app/lib/core/localization/app_localizations.dart` | Hand-written strings + delegate; rider vocabulary (dashboard, online/offline, go online/offline, offers, pickup, drop off, earnings, etc.) | `AppLocalizations`, `of(context)`, delegate | `app.dart` |
| `rider-app/lib/core/localization/locale_controller.dart` | Loads/saves language code in prefs key `app_locale` (default `bn`) | `LocaleController.load`, `setLanguageCode`, `locale` | `ProfileScreen`, `app.dart` |
| `rider-app/lib/core/network/api_client.dart` | Dio wrapper: sets base URL from `ServerConfig`, adds Bearer token, single-flight refresh on 401 and one retry, skips `/auth/` paths; `get/post/put/patch/delete` (`post` takes only path + data) | `ApiClient`, `_runSingleFlightRefresh`, `_unwrap` | All API classes |
| `rider-app/lib/core/network/api_exception.dart` | Error wrapper with message/status/code | `ApiException`, `apiExceptionFromDio` | Screens |
| `rider-app/lib/core/router/app_router.dart` | `AppRoutes` (splash `/`, login, register, pending, dashboard `/dashboard`, assignments `/assignments`, delivery `/delivery` + `:publicId`, earnings `/earnings`, profile `/profile`); redirect: unknown→splash, unauthenticated→login, pending→pending, authenticated→dashboard | `AppRoutes`, `createAppRouter` | All screens, `AuthController` |
| `rider-app/lib/core/storage/key_value_store.dart` | Key-value abstraction + in-memory fake | `KeyValueStore`, `InMemoryKeyValueStore` | `ServerConfig`, `LocaleController` |
| `rider-app/lib/core/storage/prefs_store.dart` | SharedPreferences implementation | `PrefsKeyValueStore.create` | `main.dart` |
| `rider-app/lib/core/storage/token_storage.dart` | Secure storage for tokens (`bdqm.accessToken`, `bdqm.refreshToken`) + in-memory fake | `StoredTokens`, `TokenStorage`, `SecureTokenStorage`, `InMemoryTokenStorage` | `AuthController` |
| `rider-app/lib/core/theme/app_theme.dart` | Rider theme (indigo primary `0xFF1A3C8B`) and shared colors | `AppTheme` | All screens |
| `rider-app/lib/core/widgets/app_scaffold.dart` | Common scaffold; `EmptyState`; `StatusPill` badge | `AppScaffold`, `EmptyState`, `StatusPill` | All screens |
| `rider-app/lib/core/widgets/rider_nav.dart` | Bottom navigation: Home (dashboard), Orders (assignments), Delivery (delivery), Earnings (earnings) | `RiderNav` | Dashboard, Assignments, Delivery, Earnings |

### C.2 `features/auth/`

| File | What it does | Key classes/functions | Talks to |
|---|---|---|---|
| `rider-app/lib/features/auth/auth_exception.dart` | Auth rejection error | `AuthException` | Login/Register screens |
| `rider-app/lib/features/auth/data/auth_api.dart` | Auth HTTP calls on bare Dio: register, login, refresh, me | `AuthApi.register`, `login`, `refresh`, `me` | Backend `/api/v1/auth/*` |
| `rider-app/lib/features/auth/models/auth_user.dart` | User model (publicId, fullName, email, phone, role, status) | `AuthUser.fromJson` | `AuthController` |
| `rider-app/lib/features/auth/models/auth_result.dart` | Token + user response model | `AuthResult.fromJson` | `AuthApi`, `AuthController` |
| `rider-app/lib/features/auth/state/auth_controller.dart` | Same session logic as customer app but `allowedRole = 'RIDER'` and `pendingAllowed = true`, so a `PENDING` rider gets `AuthStatus.pending` and stays signed in to see the pending screen; `refreshSession` re-checks status after admin approval | `AuthController.attach`, `bootstrap`, `login`, `register`, `logout`, `refreshSession`, `_refresh`, `_commit`, `_rejectionFor`, `_resolveStatus` | `AuthApi`, `ApiClient`, `TokenStorage` |
| `rider-app/lib/features/auth/presentation/login_screen.dart` | Login form + server URL dialog | `LoginScreen`, `_submit`, `_openServerSettings` | `AuthController`, `ServerConfig` |
| `rider-app/lib/features/auth/presentation/register_screen.dart` | Rider registration form (role sent is `RIDER`, account becomes PENDING) | `RegisterScreen`, `_submit` | `AuthController` |
| `rider-app/lib/features/auth/presentation/pending_screen.dart` | Waiting-for-approval screen with a "Check status" button calling `refreshSession()`; when admin approves, refresh returns ACTIVE and router redirects to `/dashboard` | `PendingScreen`, `_checkStatus` | `AuthController` |
| `rider-app/lib/features/auth/presentation/splash_screen.dart` | Startup spinner while status is `unknown` | `SplashScreen` | Router |

### C.3 Rider features

| File | What it does | Key classes/functions | Talks to |
|---|---|---|---|
| `rider-app/lib/features/assignments/data/rider_api.dart` | Rider HTTP calls: `availability()` (GET `/rider/availability`), `setAvailability(bool)` (POST `/rider/availability` `{online}`), `assignedOrders()` (GET `/rider/orders/assigned`), `order(publicId)` (GET `/rider/orders/{publicId}`), `setStatus(publicId, status, {note})` (POST `/rider/orders/{publicId}/status`) | `RiderApi` | Backend rider endpoints |
| `rider-app/lib/features/assignments/domain/rider_order.dart` | `RiderOrderModel` (publicId, status, totalAmount, deliveryAddress, contactPhone, customerName, notes, items, events, createdAt, riderName); `isActive` is true for `ASSIGNED`, `PICKED_UP`, `OUT_FOR_DELIVERY`; `RiderOrderItem`, `RiderOrderEvent` | `fromJson` factories | `RiderApi`, screens |
| `rider-app/lib/features/assignments/domain/delivery_assignment.dart` | **Unused** legacy model: `AssignmentStatus` enum and `DeliveryAssignment` class; nothing imports it | — | — |
| `rider-app/lib/features/assignments/presentation/assignments_screen.dart` | Lists assigned orders (`assignedOrders()`), pull-to-refresh, tap opens `/delivery/{publicId}` | `AssignmentsScreen`, `_load` | `RiderApi` |
| `rider-app/lib/features/availability/domain/rider_status.dart` | **Unused** domain model: `RiderStatus` enum (offline/online/busy/offShift) and `RiderLocation` with `isFresh()`; no geolocation package exists | — | — |
| `rider-app/lib/features/dashboard/presentation/dashboard_screen.dart` | Rider home: `_load()` calls `assignedOrders()` then `availability()` to restore the online switch; `_toggle(value)` calls `setAvailability(value)`; shows Online/Offline card with Switch, Active deliveries and Completed counts, and the first active delivery card linking to `/delivery/{publicId}` | `DashboardScreen`, `_load`, `_toggle`, `_metric` | `RiderApi` |
| `rider-app/lib/features/delivery/presentation/delivery_screen.dart` | Delivery workflow: `_load` fetches assigned orders; uses `publicId` route param if present, else picks first active order and loads its detail with `order(publicId)`. `_update(status)` calls `setStatus(publicId, status, note: 'Updated by rider')`. Buttons: `ASSIGNED` → "Confirm pickup" (`PICKED_UP`); `PICKED_UP` → "Out for delivery" (`OUT_FOR_DELIVERY`); `OUT_FOR_DELIVERY` → "Complete delivery" (`DELIVERED`) and "Report delivery failure" (`FAILED_DELIVERY`). Shows items, address, customer phone and event history | `DeliveryScreen`, `_load`, `_update` | `RiderApi` |
| `rider-app/lib/features/earnings/presentation/earnings_screen.dart` | Loads assigned orders, keeps `DELIVERED` ones; shows count "Completed deliveries" and sum of `totalAmount` labelled "Total order value". There is no rider payout/commission model | `EarningsScreen`, `_load` | `RiderApi` |
| `rider-app/lib/features/profile/presentation/profile_screen.dart` | User card, Account tile (role/status), Vehicle and Documents tiles whose `onTap` is empty (inert), Bangla/English radio group → `LocaleController.setLanguageCode`, Sign out → `AuthController.logout` | `ProfileScreen` | `AuthController`, `LocaleController` |

### C.4 Tests

| File | What it does | Key classes/functions | Talks to |
|---|---|---|---|
| `rider-app/test/app_test.dart` | App-level widget tests | — | `RiderApp` |
| `rider-app/test/auth_test.dart` | Auth logic tests (including pending rider handling) | — | Auth feature |
| `rider-app/test/availability_test.dart` | Availability API/controller tests | — | `RiderApi`, dashboard |

---

## D. Flow Walkthroughs (Rider App)

### D.1 Login, token refresh, logout, role check

1. `main.dart` creates `AuthController(allowedRole: 'RIDER', pendingAllowed: true)`,
   calls `attach()` and `bootstrap()`. Bootstrap reads stored tokens and calls
   `AuthApi.refresh` (`POST /api/v1/auth/refresh`); `_commit` checks the role is
   `RIDER`.
2. **Login:** `LoginScreen._submit` → `AuthController.login` →
   `POST /api/v1/auth/login` `{identifier, password}`.
3. `_rejectionFor(user)`: wrong role (e.g. CUSTOMER) → "This is not a RIDER
   account..."; `REJECTED`/`DISABLED` → rejected with message; `PENDING` is
   allowed because `pendingAllowed=true`; `_resolveStatus` returns `pending`
   for PENDING and `authenticated` for ACTIVE. The router
   (`refreshListenable: auth`) sends `pending` to `/pending` and
   `authenticated` to `/dashboard`.
4. **Registration:** `RegisterScreen` → `AuthController.register` calls
   `POST /api/v1/auth/register` with `role: 'RIDER'`, then logs in with the
   same email/password. The new account is PENDING, so the rider lands on
   `/pending`. `PendingScreen._checkStatus` calls `refreshSession()` →
   `AuthApi.refresh`; after an admin approves the rider (`POST
   /api/v1/admin/riders/{publicId}/approve`), the refreshed user has status
   ACTIVE and the router opens `/dashboard`.
5. **Token refresh on 401:** `ApiClient` intercepts 401 (not `/auth/` paths),
   runs single-flight `AuthController._refresh()`, stores rotated tokens and
   retries once. If the refreshed user is no longer valid (e.g. disabled), the
   session is cleared.
6. **Logout:** `ProfileScreen` → `AuthController.logout` →
   `POST /api/v1/auth/logout` (best effort) → clear tokens → `/login`.
7. **Role check:** client-side in `AuthController._rejectionFor`; server-side
   `/api/v1/rider/**` requires `PERM_RIDER_ACTIVE`, which is only granted to a
   RIDER with status ACTIVE. A PENDING rider can log in but gets 403 from
   rider endpoints.

> সহজ বাংলায়: নতুন রাইডার লগইন করলে PENDING স্ক্রিন দেখে। অ্যাডমিন approve
> করার পর "Check status" চাপলে বা অ্যাপ রিস্টার্ট করলে ACTIVE হয়ে ড্যাশবোর্ডে
> যায়। ACTIVE না হওয়া পর্যন্ত রাইডার API 403 দেয়।

### D.2 Product listing

Not applicable. The rider app has no product catalogue. Its lists are
assigned orders from `GET /api/v1/rider/orders/assigned`
(`RiderApi.assignedOrders` → `RiderController.assigned` →
`OrderService.listForRider`), returned as a plain list (no pagination),
ordered newest first by the backend repository query.

### D.3 Search, category filter, and sorting

Not applicable. The rider app has no search, category filter or sorting
controls; the assigned-order list is shown in backend order.

### D.4 Product detail, add to cart, cart update

Not applicable. The rider app has no product detail, cart or checkout. The
closest screen is `DeliveryScreen`, which shows one assigned order's details
(`RiderOrderModel`: items, address, contact phone, notes, events) loaded from
`GET /api/v1/rider/orders/{publicId}` or from the assigned list.

### D.5 Checkout / place order

Not applicable. Riders do not place orders. Orders are created by the customer
app through `POST /api/v1/customer/checkout` (COD only) and stock is reduced
on the backend at that time.

### D.6 Order status lifecycle (rider's part)

The full state machine is in backend
`backend/src/main/java/com/bdquickmart/modules/order/OrderStatus.java`. The
rider can only move an assigned order through:

```
ASSIGNED → PICKED_UP → OUT_FOR_DELIVERY → DELIVERED
ASSIGNED → CANCELLED (admin only)
PICKED_UP → FAILED_DELIVERY
OUT_FOR_DELIVERY → FAILED_DELIVERY
```

- `DeliveryScreen._update(status)` sends
  `POST /api/v1/rider/orders/{publicId}/status` with `{status, note: 'Updated by rider'}`
  → `RiderController.status` checks `requireAssignedToMe` (order must belong to
  this rider) then `OrderService.transition(publicId, request, riderAction=true)`.
- Rider-only statuses are `PICKED_UP`, `OUT_FOR_DELIVERY`, `DELIVERED`,
  `FAILED_DELIVERY`; anything else is rejected. Admin cannot set these four.
- The backend validates `OrderStatus.canTransitionTo`, saves an
  `OrderStatusEventEntity`, sets `pickedUpAt`/`deliveredAt` where relevant, and
  restores stock for cancellation-type statuses (`FAILED_DELIVERY` included).
- The app shows the returned `OrderResponse` immediately and reloads the list
  (`_load()`); the customer app sees the change on its next 5-second poll.

### D.7 Admin assigns rider → rider sees assignment → marks delivered

1. **Admin** uses the admin web Orders page:
   `GET /api/v1/admin/riders/eligible` lists ACTIVE riders with online flag;
   `POST /api/v1/admin/orders/{publicId}/assign` `{riderPublicId}` →
   `AdminOrderController.assign` → `OrderService.assignRider`. The order must
   be `CONFIRMED` or `READY_FOR_PICKUP`; the rider must be ACTIVE and have no
   other active delivery; the order becomes `ASSIGNED` with `riderId`.
2. **Rider sees it:** `DashboardScreen._load` / `AssignmentsScreen._load` call
   `GET /api/v1/rider/orders/assigned` → `OrderService.listForRider`. The
   dashboard shows the first active order (`isActive`: ASSIGNED, PICKED_UP,
   OUT_FOR_DELIVERY); tapping opens `/delivery/{publicId}`. `AssignmentsScreen`
   lists all assigned orders and opens `/delivery/{publicId}` on tap.
3. **Mark delivered:** in `DeliveryScreen`, the rider presses the button for
   the current status:
   - `ASSIGNED` → "Confirm pickup" sends `PICKED_UP`
   - `PICKED_UP` → "Out for delivery" sends `OUT_FOR_DELIVERY`
   - `OUT_FOR_DELIVERY` → "Complete delivery" sends `DELIVERED`, or "Report
     delivery failure" sends `FAILED_DELIVERY`
   Each call is `POST /api/v1/rider/orders/{publicId}/status`
   (`RiderApi.setStatus`) → `RiderController.status` →
   `OrderService.transition(..., riderAction=true)`. On `DELIVERED`,
   `OrderEntity.transitionTo` sets `deliveredAt`. The order then disappears
   from the active list (its status is no longer `isActive`) and appears in
   `EarningsScreen` as a completed delivery.

### D.8 Wishlist, reorder, low-stock alert

Not applicable to the rider app: no wishlist, no reorder, no inventory views.
(Low-stock alerts are admin-only on the admin web Inventory / Low-stock pages;
wishlist and reorder are customer-only in the customer app.)

### D.9 Language switching (Bangla / English)

- `LocaleController` persists the chosen code in prefs key `app_locale`
  (default `bn`). `ProfileScreen` radio buttons call `setLanguageCode('bn')`
  or `setLanguageCode('en')`.
- `RiderApp` watches `LocaleController` and passes `locale` to
  `MaterialApp.router`; `AppLocalizations` (rider vocabulary) provides the
  localized strings and `isBangla` helper.
- Many rider screen texts are still hardcoded English; localization coverage
  is partial. The backend is not involved; nothing is stored server-side.

### D.10 Rider online/offline availability

1. **Read:** `DashboardScreen._load` calls `RiderApi.availability()` →
   `GET /api/v1/rider/availability` → `RiderController.availability` →
   `RiderService.getAvailability(publicId)` → `{online}`. The result sets the
   Switch value. No row means offline (false).
2. **Write:** toggling the Switch calls `DashboardScreen._toggle(value)` →
   `RiderApi.setAvailability(value)` →
   `POST /api/v1/rider/availability` `{online}` →
   `RiderController.availability` → `RiderService.setAvailability(publicId, online)`.
   The backend requires a RIDER with status ACTIVE (else CONFLICT), upserts the
   single `rider_availability` row (primary key = user id) and returns message
   "You are online" / "You are offline". On error the app shows a SnackBar and
   keeps the old switch value.
3. **Effect:** admin sees the online flag on `GET /api/v1/admin/riders` and
   `GET /api/v1/admin/riders/eligible`. The backend does **not** require a
   rider to be online before assignment (`OrderService.assignRider` checks
   role ACTIVE and active-delivery count only); online is informational.

---

## E. API Endpoints Used by the Rider App

Base URL: `AppConfig.apiBaseUrl` (dev default `http://10.0.2.2:8080/api/v1`,
overridable in the login screen via `ServerConfig`).

| Method | Path | Role | Backend Controller.method | Backend Service method | Tables touched |
|---|---|---|---|---|---|
| POST | `/api/v1/auth/register` | Public | `AuthController.register` | `AuthService.register` | users |
| POST | `/api/v1/auth/login` | Public | `AuthController.login` | `AuthService.login` | users, refresh_tokens |
| POST | `/api/v1/auth/refresh` | Public | `AuthController.refresh` | `AuthService.refresh` | refresh_tokens, users |
| POST | `/api/v1/auth/logout` | Authenticated | `AuthController.logout` | `AuthService.logout` | refresh_tokens, users |
| GET | `/api/v1/auth/me` | Authenticated | `AuthController.me` | `AuthService.me` | users |
| GET | `/api/v1/rider/availability` | `PERM_RIDER_ACTIVE` | `RiderController.availability` | `RiderService.getAvailability` | rider_availability |
| POST | `/api/v1/rider/availability` | `PERM_RIDER_ACTIVE` | `RiderController.availability` | `RiderService.setAvailability` | rider_availability, users |
| GET | `/api/v1/rider/orders/assigned` | `PERM_RIDER_ACTIVE` | `RiderController.assigned` | `OrderService.listForRider` | orders, order_items, order_status_events |
| GET | `/api/v1/rider/orders/{publicId}` | `PERM_RIDER_ACTIVE` | `RiderController.order` | `OrderService.getOrder` | orders, order_items, order_status_events, users |
| POST | `/api/v1/rider/orders/{publicId}/status` | `PERM_RIDER_ACTIVE` | `RiderController.status` | `OrderService.getOrder`, `OrderService.transition(riderAction=true)` | orders, order_status_events, inventory, inventory_adjustments (on FAILED_DELIVERY) |

All responses use the envelope `{success, code, message, data, path,
timestamp, traceId}`; the app reads `data`.

---

## F. Database (Rider-Relevant View)

The rider app never touches the database; it uses these tables through the
API (full schema in `backend/CODE_GUIDE.md`):

- **users** — `id`, `public_id`, `full_name`, `phone`, `role` (`RIDER`),
  `status` (`PENDING` → `ACTIVE` after approval), `deleted_at`.
- **refresh_tokens** — `token_hash`, `family_id`, `user_id`, `expires_at`,
  `revoked_at`.
- **rider_availability** — `user_id` (PK), `online`, `updated_at`.
- **orders** — `public_id`, `customer_id`, `rider_id`, `status`,
  `payment_method`, `delivery_address`, `contact_phone`, `notes`, totals,
  `assigned_at`, `picked_up_at`, `delivered_at`.
- **order_items** — `order_id`, `product_name`, `unit_price`, `quantity`,
  `line_total`.
- **order_status_events** — `order_id`, `from_status`, `to_status`, `note`,
  `created_at`.
- **inventory / inventory_adjustments** — touched by the backend when a
  delivery fails (`FAILED_DELIVERY` restores stock with reason
  `ORDER_CANCELLED`).

```mermaid
erDiagram
    USERS ||--o{ ORDERS : "delivers as rider"
    USERS ||--o| RIDER_AVAILABILITY : "sets"
    USERS ||--o{ REFRESH_TOKENS : "owns"
    ORDERS ||--|{ ORDER_ITEMS : "contains"
    ORDERS ||--o{ ORDER_STATUS_EVENTS : "records"
    PRODUCTS ||--o{ ORDER_ITEMS : "snapshotted in"
    PRODUCTS ||--|| INVENTORY : "has stock"

    USERS {
        bigint id PK
        varchar public_id
        varchar email
        varchar phone
        varchar full_name
        varchar role
        varchar status
    }
    RIDER_AVAILABILITY {
        bigint user_id PK
        boolean online
        timestamptz updated_at
    }
    REFRESH_TOKENS {
        bigint id PK
        varchar token_hash
        varchar family_id
        bigint user_id FK
        timestamptz expires_at
        timestamptz revoked_at
    }
    ORDERS {
        bigint id PK
        varchar public_id
        bigint customer_id FK
        bigint rider_id FK
        varchar status
        varchar payment_method
        varchar delivery_address
        varchar contact_phone
        numeric total_amount
        timestamptz assigned_at
        timestamptz picked_up_at
        timestamptz delivered_at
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
    PRODUCTS {
        bigint id PK
        varchar public_id
        varchar name
        varchar name_bn
        boolean is_available
    }
    INVENTORY {
        bigint id PK
        bigint product_id FK
        integer quantity_on_hand
        integer reorder_threshold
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

### G.1 Login (rider app)

```mermaid
sequenceDiagram
    autonumber
    participant UI as LoginScreen
    participant AC as AuthController
    participant API as AuthApi
    participant BE as Backend /api/v1/auth
    participant ST as SecureTokenStorage

    UI->>AC: login(identifier, password)
    AC->>API: login(identifier, password)
    API->>BE: POST /api/v1/auth/login
    BE-->>API: 200 ApiResponse data AuthResponse
    API-->>AC: AuthResult
    alt user is ACTIVE RIDER
        AC->>ST: write accessToken and refreshToken
        AC->>AC: status authenticated
        UI->>UI: redirect to /dashboard
    else user is PENDING RIDER
        AC->>ST: write accessToken and refreshToken
        AC->>AC: status pending
        UI->>UI: redirect to /pending
    else wrong role or disabled
        AC-->>UI: AuthException message shown
    end
```

### G.2 Place order (what the rider needs to know)

The rider app does not place orders. For context, an order is created in the
customer app and the rider receives it only after admin assignment:

```mermaid
sequenceDiagram
    autonumber
    participant CApp as Customer App
    participant BE as Backend
    participant AW as Admin Web
    participant RApp as Rider App

    CApp->>BE: POST /api/v1/customer/checkout COD
    BE-->>CApp: 201 OrderResponse status PENDING
    AW->>BE: POST /api/v1/admin/orders/{publicId}/status CONFIRMED
    AW->>BE: POST /api/v1/admin/orders/{publicId}/status PREPARING
    AW->>BE: POST /api/v1/admin/orders/{publicId}/status READY_FOR_PICKUP
    AW->>BE: POST /api/v1/admin/orders/{publicId}/assign riderPublicId
    BE-->>AW: OrderResponse status ASSIGNED
    RApp->>BE: GET /api/v1/rider/orders/assigned
    BE-->>RApp: list including the new ASSIGNED order
```

### G.3 Rider delivery

```mermaid
sequenceDiagram
    autonumber
    participant RApp as Rider App DeliveryScreen
    participant RC as RiderController
    participant OS as OrderService
    participant DB as PostgreSQL

    RApp->>RC: GET /api/v1/rider/orders/{publicId}
    RC->>OS: getOrder(publicId, riderPublicId, true)
    RC->>RC: requireAssignedToMe
    RC-->>RApp: OrderResponse status ASSIGNED
    RApp->>RC: POST /api/v1/rider/orders/{publicId}/status PICKED_UP
    RC->>OS: transition(publicId, request, riderAction true)
    OS->>DB: validate canTransitionTo, save OrderStatusEventEntity
    RC-->>RApp: OrderResponse status PICKED_UP
    RApp->>RC: POST /api/v1/rider/orders/{publicId}/status OUT_FOR_DELIVERY
    RC->>OS: transition(publicId, request, riderAction true)
    RC-->>RApp: OrderResponse status OUT_FOR_DELIVERY
    RApp->>RC: POST /api/v1/rider/orders/{publicId}/status DELIVERED
    RC->>OS: transition(publicId, request, riderAction true)
    OS->>DB: set deliveredAt, save OrderStatusEventEntity
    RC-->>RApp: OrderResponse status DELIVERED
```

---

## H. Error Handling and Security

- **Envelope:** `{success, code, message, data, ...}`; `ApiClient._unwrap`
  returns `body['data']` when it is a Map; list calls read `body['data']` as a
  list. Errors become `ApiException` (e.g. `BDQM-0403` when a PENDING rider
  calls a rider endpoint, `BDQM-0409` for an invalid status transition).
- **401 handling:** `ApiClient` intercepts 401 (skips `/auth/` paths and
  already-retried calls), runs single-flight refresh via
  `AuthController._refresh()` and retries once; on failure clears the session
  and the router shows `/login`.
- **Tokens:** access token only in memory in `ApiClient`; both tokens in
  `flutter_secure_storage`. Non-sensitive settings (server URL, locale) are in
  `SharedPreferences`.
- **Role/status enforcement:** client `AuthController._rejectionFor` accepts
  only role `RIDER`; PENDING riders get a session but no `PERM_RIDER_ACTIVE`
  authority, so the backend rejects rider calls with 403 until an admin
  approves them. `requireAssignedToMe` in `RiderController` prevents a rider
  from reading or updating another rider's order (403 `BDQM-0403`).
- **Status validation:** only `PICKED_UP`, `OUT_FOR_DELIVERY`, `DELIVERED`,
  `FAILED_DELIVERY` are accepted from riders, and only when allowed by
  `OrderStatus.canTransitionTo`.
- **Cleartext HTTP:** local dev uses `http://10.0.2.2:8080`; production
  dart-defines use `https://`/`wss://`.

---

## I. How to Demo and Prove It Live

### Run locally

1. Start backend: `.\start-backend.ps1` from repo root or
   `cd backend && mvn spring-boot:run`; check
   `http://localhost:8080/api/v1/health`.
2. Emulator: default `http://10.0.2.2:8080/api/v1`; physical device: use the
   login screen server dialog with `http://<lan-ip>:8080/api/v1`.
3. Run: `cd rider-app && flutter run`. Release APK:
   `flutter build apk --release --dart-define-from-file=dart-defines/production.json.example`
   (release signing reads `rider-app/android/key.properties`, not committed).
4. Tests: `cd rider-app && flutter test`.

### Prove the flow

- **Register a rider:** `POST /api/v1/auth/register` with `role: "RIDER"` → 201
  user with `status: "PENDING"`; app shows `/pending`.
- **Approve:** admin web Riders page → Approve →
  `POST /api/v1/admin/riders/{publicId}/approve` → user `ACTIVE`; rider taps
  "Check status" → `POST /api/v1/auth/refresh` returns the ACTIVE user → app
  opens `/dashboard`.
- **Availability:** toggle Switch → `POST /api/v1/rider/availability`
  `{online: true}` → 200; reopen app → `GET /api/v1/rider/availability`
  returns `{online: true}`; admin Riders page shows "Online".
- **Assignment:** admin Orders page assigns an order →
  `POST /api/v1/admin/orders/{publicId}/assign`; rider pull-to-refresh →
  `GET /api/v1/rider/orders/assigned` includes it.
- **Delivery status:** in Delivery screen press Confirm pickup →
  `POST /api/v1/rider/orders/{publicId}/status` `{status: "PICKED_UP"}` → 200;
  Out for delivery → `OUT_FOR_DELIVERY`; Complete delivery → `DELIVERED`.
  Trying to skip a step returns 422 `BDQM-0409`. Calling the endpoint for
  another rider's order returns 403.
- **Earnings:** after delivery, Earnings screen shows Completed deliveries
  count and Total order value from the delivered orders.

---

## J. Not Implemented / Known Limitations (Honest List)

- **No GPS / maps / live location:** `RiderLocation` and `RiderStatus` in
  `rider-app/lib/features/availability/domain/rider_status.dart`, the
  `locationUpdateInterval` and `locationFreshnessWindow` constants in
  `AppConfig`, and `wsBaseUrl` are unused; no geolocation or map packages are
  in `pubspec.yaml`. No WebSocket client.
- **No rider offer/accept/reject flow:** admin assigns directly; the
  localization strings for offers exist but no screen implements them.
- **`DeliveryAssignment` / `AssignmentStatus` model is unused** (legacy).
- **Assignment now requires the rider to be online:** the backend
  `OrderService.assignRider` rejects offline riders (409 `BDQM-0413`) and
  non-active riders (409 `BDQM-0414`) and only accepts `READY_FOR_PICKUP`
  orders. The rider app itself does not change for this — the rider must
  toggle Online on the dashboard before an admin can assign a delivery.
- **Earnings is not a payout calculation:** it shows the sum of delivered
  order `totalAmount` (order value); there is no commission, fee or payout
  model. The screen title is "Earnings" but the label says "Total order value".
- **Profile Vehicle/Documents tiles do nothing** (`onTap: () {}`).
- **No push notifications** for new assignments; the rider must refresh.
- **No rider-side earnings history pagination**; it loads all assigned orders
  and filters `DELIVERED` in memory.
- **Partial localization:** many labels are hardcoded English.
- **Stale comment:** `PendingScreen` comment mentions `/home`, but the rider
  route is `/dashboard`.
- **`rider-app/README.md`** was rewritten in Step 2 with real project
  instructions (no longer the Flutter template).
- **Version `0.2.0+3`:** only the version bump and the backend assignment rules
  changed for the rider app in Step 2; the Step 2 Flutter changes were not run
  in the build environment (no Flutter SDK), so `flutter analyze`/`flutter test`
  and the v0.2.0 APK build must be run manually (see
  `installers/RELEASE_NOTES_v0.2.0.md`).

---

## K. Where to Change What (Cheat Sheet)

| I want to change... | Edit this file |
|---|---|
| Default backend URL / timeout / theme color | `rider-app/lib/core/config/app_config.dart` |
| Runtime server URL override | `rider-app/lib/core/config/server_config.dart` |
| API client headers, refresh, unwrap | `rider-app/lib/core/network/api_client.dart` |
| Routes and auth redirects | `rider-app/lib/core/router/app_router.dart` |
| Login/refresh/logout/pending policy | `rider-app/lib/features/auth/state/auth_controller.dart` |
| Auth HTTP calls | `rider-app/lib/features/auth/data/auth_api.dart` |
| Pending approval screen | `rider-app/lib/features/auth/presentation/pending_screen.dart` |
| Rider HTTP calls | `rider-app/lib/features/assignments/data/rider_api.dart` |
| Order model fields | `rider-app/lib/features/assignments/domain/rider_order.dart` |
| Dashboard availability switch and metrics | `rider-app/lib/features/dashboard/presentation/dashboard_screen.dart` |
| Delivery status buttons / workflow | `rider-app/lib/features/delivery/presentation/delivery_screen.dart` |
| Assigned orders list | `rider-app/lib/features/assignments/presentation/assignments_screen.dart` |
| Earnings calculation / labels | `rider-app/lib/features/earnings/presentation/earnings_screen.dart` |
| Language strings / default language | `rider-app/lib/core/localization/app_localizations.dart`, `locale_controller.dart` |
| Theme colors | `rider-app/lib/core/theme/app_theme.dart` |
| Bottom navigation | `rider-app/lib/core/widgets/rider_nav.dart` |
| Token storage keys | `rider-app/lib/core/storage/token_storage.dart` |
