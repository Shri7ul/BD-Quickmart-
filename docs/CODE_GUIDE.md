# BD QuickMart — Whole-System Code Guide (Viva Reference)

This is the top-level code guide for BD QuickMart. It explains how the four
parts fit together: the Spring Boot backend, the Flutter customer app, the
Flutter rider app, and the React admin web. Everything here is based on the
actual source code in this repository; nothing is invented. Every path is
relative to the repository root (`BD-Quickmart-`). No secrets are shown —
placeholders like `<your-jwt-secret>` are used instead.

Each part also has its own detailed guide:

- `backend/CODE_GUIDE.md`
- `customer-app/CODE_GUIDE.md`
- `rider-app/CODE_GUIDE.md`
- `admin-web/CODE_GUIDE.md`

> সহজ বাংলায়: BD QuickMart একটি অনলাইন গ্রোসারি শপিং সিস্টেম। এতে আছে —
> ১) কাস্টমার অ্যাপ (Flutter), ২) রাইডার অ্যাপ (Flutter), ৩) অ্যাডমিন
> ওয়েবসাইট (React), আর ৪) সবাইকে সেবা দেওয়া একটি Spring Boot ব্যাকএন্ড
> যেটি Supabase PostgreSQL ডেটাবেস ব্যবহার করে। পেমেন্ট শুধু Cash on
> Delivery (COD)।

---

## A. Purpose and Tech Stack

**What BD QuickMart does (only what is implemented):** customers register and
log in, browse categories and products, search with typo tolerance and
Bangla/Banglish synonyms, filter (category, price range, in stock) and sort
server-side, keep a local cart, place COD orders, view paged order history,
reorder, keep a wishlist, see recommendations ("Buy again", "Popular now",
"Frequently bought together"), track order status (5-second polling), chat with
the Groq AI shopping assistant (when enabled), and switch Bangla/English.
Riders register (pending admin approval), sign in, set online/offline
availability, view assigned deliveries, and update delivery status. Admin
staff manage categories/products (including Bangla name, filters and sorting),
stock and low-stock thresholds, order lifecycle (including rejecting PENDING
orders), rider approval and rider assignment, and see dashboard numbers. An
opt-in demo seeder creates clearly labelled demo data and can clean it up.

| Layer | Technology (from actual files) |
|---|---|
| Backend | Java 21, Spring Boot 3.5.6, Maven (`backend/pom.xml`); modules: web, validation, security, data-jpa, actuator, websocket, flyway, springdoc-openapi 2.8.13; jjwt 0.12.6; PostgreSQL driver 42.7.7 |
| Database | Supabase PostgreSQL 17; schema via Flyway SQL files V1–V6 in `backend/src/main/resources/db/migration/` applied out-of-band (`spring.flyway.enabled=false` by default); `pg_trgm` trigram search indexes (V5) and recommendation indexes (V6) |
| AI assistant | Groq OpenAI-compatible chat completions (`GROQ_BASE_URL`, default `https://api.groq.com/openai/v1`), model `GROQ_MODEL` (default `openai/gpt-oss-120b`), tool calling via JDK `HttpClient` (`GroqClient`), disabled unless `AI_ENABLED=true` and `GROQ_API_KEY` is set |
| Auth | Stateless JWT (HS256) access token (900 s) + rotating refresh token (604800 s) stored as SHA-256 hash in `refresh_tokens`; BCrypt password hashing |
| Customer app | Flutter 3.35.1 / Dart 3, `go_router`, `provider`, `dio`, `flutter_secure_storage`, `shared_preferences` (`customer-app/pubspec.yaml`) |
| Rider app | Flutter, same core libraries (`rider-app/pubspec.yaml`) |
| Admin web | React 19, TypeScript ~7.0.2, Vite 8, `react-router-dom` 7, axios 1.21, oxlint (`admin-web/package.json`) |
| API style | REST JSON under `/api/v1/**`, uniform envelope `ApiResponse`, business codes `BDQM-xxxx` |
| Hosting | Backend: Render Docker service (rootDir `backend`, `render.yaml`, `backend/Dockerfile`); Admin: Vercel (`admin-web/vercel.json`); DB: Supabase; Apps: Android release APKs built with Flutter |

---

## Architecture Diagram

```mermaid
flowchart TB
    subgraph Clients["Clients"]
        CA["Customer App - Flutter (Android / iOS)"]
        RA["Rider App - Flutter (Android / iOS)"]
        AW["Admin Web - React + TypeScript + Vite (browser)"]
    end
    subgraph Hosting["Hosting and Infrastructure"]
        VER["Vercel - https://bdquickmart.vercel.app"]
        REN["Render Docker service - https://bd-quickmart.onrender.com"]
        SUP["Supabase PostgreSQL 17"]
    end
    subgraph Backend["Spring Boot 3.5.6 modular monolith (backend/)"]
        SEC["SecurityConfig + JwtAuthenticationFilter"]
        CTRL["Controllers under /api/v1/**"]
        SVC["Services: AuthService, CatalogService, ProductSearchService, RecommendationService, OrderService, InventoryService, RiderService, WishlistService, AiChatService, DemoDataSeeder"]
        REPO["Spring Data JPA Repositories + ProductSearchRepository"]
        WS["/ws/tracking - NoopTrackingHandler placeholder"]
    end
    GROQ["Groq API - api.groq.com/openai/v1 (only when AI_ENABLED=true and GROQ_API_KEY set)"]
    CA -->|"HTTPS JSON /api/v1 with Bearer JWT"| REN
    RA -->|"HTTPS JSON /api/v1 with Bearer JWT"| REN
    AW --> VER
    VER -->|"HTTPS JSON /api/v1 via VITE_API_BASE_URL"| REN
    REN --> SEC
    SEC --> CTRL
    CTRL --> SVC
    SVC --> REPO
    REPO --> SUP
    SVC -->|"chat completions + tool calls (GroqClient)"| GROQ
    WS --- SEC
    CA -.->|"wsBaseUrl configured but no WebSocket client exists"| WS
```

Plain-English reading of the diagram:

- The customer and rider apps call the Render-hosted backend directly with
  HTTPS; the admin web is served by Vercel and calls the same backend from the
  browser (`admin-web/src/lib/config/env.ts`).
- Every backend request passes `SecurityConfig` → `JwtAuthenticationFilter`
  (for protected routes) → a controller → a service → repositories →
  PostgreSQL.
- The WebSocket endpoint exists (`backend/src/main/java/com/bdquickmart/config/WebSocketConfig.java`)
  but no client connects to it; live order status in the customer app is
  5-second polling.

---

## Repository Map (Source of Truth and Mirrors)

| Location | Role |
|---|---|
| Main monorepo `https://github.com/Shri7ul/BD-Quickmart-` (branch `main`) | **Source of truth.** All code and docs are edited here only. Hosted on Render (backend) and Vercel (admin web). |
| `customer-app/` → mirror `BD-QuickMart-Customer` | Auto-synced read-only mirror of the customer Flutter app; `CODE_GUIDE.md` appears at its root |
| `rider-app/` → mirror `BD-QuickMart-Rider` | Auto-synced read-only mirror of the rider Flutter app; `CODE_GUIDE.md` appears at its root |
| `admin-web/` → mirror `BD-QuickMart-Admin` | Auto-synced read-only mirror of the admin web; `CODE_GUIDE.md` appears at its root |
| Everything except `customer-app/`, `rider-app/`, `admin-web/` → mirror `BD-Quickmart-Backend` | Auto-synced read-only mirror of backend + docs + scripts, keeping the same folder layout as the main repo; the guides appear as `backend/CODE_GUIDE.md` and `docs/CODE_GUIDE.md` (there is no root `CODE_GUIDE.md` there) |
| `scripts/sync-repos.sh`, `scripts/sync-repos.ps1` (`-DryRun`) | Manual/CI one-way sync: git subtree split for the three app mirrors and `git filter-repo` for the backend mirror; deterministic commit ids; adds a README banner |
| `.github/workflows/sync-repos.yml` | Runs the sync automatically on push to `main`; requires repository secret `SYNC_TOKEN` |
| `docs/development/REPO_SYNC.md` | How the sync works and how to configure `SYNC_TOKEN` |

Rule: **edit only in the main repo**; mirrors are overwritten by the next
sync. If `SYNC_TOKEN` is not configured, run `bash scripts/sync-repos.sh
--dry-run` first and then `bash scripts/sync-repos.sh` manually.

> সহজ বাংলায়: মূল রিপো (main repo) হলো একমাত্র জায়গা যেখানে কোড এডিট করতে
> হবে। বাকি ৪টি mirror রিপো স্বয়ংক্রিয়ভাবে sync হয়; সেখানে সরাসরি কিছু
> লিখলে পরের sync-এ মুছে যাবে।

Other top-level folders: `backend/` (Spring Boot), `customer-app/`,
`rider-app/`, `admin-web/`, `docs/` (architecture, database, development
guides), `installers/` (release APKs + checksums), `infrastructure/` (SQL
templates), `apps/` (legacy APKs), `ai/` (README only), `render.yaml`,
`start-backend.ps1` (loads root `.env` and runs Maven), `.github/workflows/`,
`scripts/`.

---

## B. Folder Tree (Whole Repo, 2–3 Levels)

```
BD-Quickmart-/
├── backend/                     Spring Boot API (see backend/CODE_GUIDE.md)
│   ├── pom.xml, Dockerfile
│   └── src/main/java/com/bdquickmart/
│       ├── common/              API envelope, error codes, exceptions, trace filter
│       ├── config/              Security, CORS, JWT, WebSocket, OpenAPI, DB URL, bootstrap, AppProperties, DemoProperties
│       └── modules/             auth, user, catalog, customer, admin, inventory, order, rider, wishlist, recommendation, ai, demo (+ empty placeholders)
│   └── src/main/resources/      application.yml, db/migration/V1..V6
│   └── src/test/                integration + unit tests (H2 PostgreSQL mode)
├── customer-app/                Flutter customer app (see customer-app/CODE_GUIDE.md)
│   ├── lib/core/                config, localization, network, router, storage, theme, widgets
│   ├── lib/features/            auth, catalog, chat, home, products, cart, orders, wishlist, profile
│   └── test/
├── rider-app/                   Flutter rider app (see rider-app/CODE_GUIDE.md)
│   ├── lib/core/                config, localization, network, router, storage, theme, widgets
│   ├── lib/features/            auth, assignments, availability, dashboard, delivery, earnings, profile
│   └── test/
├── admin-web/                   React admin console (see admin-web/CODE_GUIDE.md)
│   ├── src/app/                 router + guards
│   ├── src/components/          layout (AdminLayout), ui (DataTable, StatCard, StatusBadge)
│   ├── src/features/            api (commerce.ts), auth (provider, login, guards, session)
│   ├── src/hooks/               useAsync
│   ├── src/lib/                 api client, config
│   ├── src/pages/               Dashboard, Orders, Products, Categories, Inventory, LowStock, Riders, Analytics
│   └── src/types/
├── docs/                        Architecture, database, development docs + this CODE_GUIDE.md
├── scripts/                     sync-repos.sh / sync-repos.ps1, check-code-guide.sh / .ps1 + check_code_guide.py
├── .github/workflows/           sync-repos.yml
├── installers/                  Release-signed APKs, SHA256SUMS.txt, README.md
├── infrastructure/              SQL templates
├── apps/                        Legacy APKs
├── ai/                          README only
├── render.yaml                  Render backend deployment blueprint
├── start-backend.ps1            Loads root .env and starts backend
├── PROJECT_KNOWLEDGE.md         Project notes and known issues
└── README.md
```

---

## C. File-by-File Tables (Index)

The complete file-by-file tables (every controller, service, repository,
entity, DTO, config/security class, screen, provider/state, API client, model,
router, page, component, hook, store, route) are in the per-part guides:

| Part | Guide with full file table | Key groups covered |
|---|---|---|
| Backend | `backend/CODE_GUIDE.md` (section C) | `common/`, `config/`, `modules/auth`, `user`, `catalog`, `customer`, `admin`, `inventory`, `order`, `rider`, `wishlist`, placeholders, resources, tests |
| Customer app | `customer-app/CODE_GUIDE.md` (section C) | `main.dart`, `app.dart`, all `core/` files, all `features/` APIs, models, controllers, screens, tests |
| Rider app | `rider-app/CODE_GUIDE.md` (section C) | `main.dart`, `app.dart`, all `core/` files, all `features/` APIs, models, screens, unused domain models, tests |
| Admin web | `admin-web/CODE_GUIDE.md` (section C) | `main.tsx`, `App.tsx`, `app/`, `components/`, `features/api`, `features/auth`, `hooks`, `lib`, all `pages/`, `types/` |

Quick orientation table for the most important backend classes:

| File | What it does | Key classes/functions | Talks to |
|---|---|---|---|
| `backend/src/main/java/com/bdquickmart/BdQuickMartApplication.java` | Spring Boot entry point | `main` | Whole app |
| `backend/src/main/java/com/bdquickmart/common/api/ApiResponse.java` | Uniform JSON envelope | `ApiResponse<T>` | All controllers |
| `backend/src/main/java/com/bdquickmart/common/api/ApiCode.java` | `BDQM-xxxx` codes | enum constants | Exceptions |
| `backend/src/main/java/com/bdquickmart/common/exception/GlobalExceptionHandler.java` | Maps exceptions to responses | `handleBusiness`, `handleValidation`, ... | All controllers |
| `backend/src/main/java/com/bdquickmart/common/util/TraceIdFilter.java` | `X-Trace-Id` + MDC `traceId` | `doFilterInternal` | All requests |
| `backend/src/main/java/com/bdquickmart/config/SecurityConfig.java` | Route→authority rules, BCrypt | `filterChain`, `passwordEncoder` | Security filter chain |
| `backend/src/main/java/com/bdquickmart/config/WebConfig.java` | CORS origin list | `corsConfigurationSource` | `SecurityConfig` |
| `backend/src/main/java/com/bdquickmart/modules/auth/AuthService.java` | Login/refresh/logout/approval/provision | `register`, `login`, `refresh`, `logout`, `approveRider`, `rejectRider`, `provision` | `users`, `refresh_tokens` |
| `backend/src/main/java/com/bdquickmart/modules/auth/JwtAuthenticationFilter.java` | Parses JWT, rebuilds authorities from DB | `doFilterInternal` | `JwtService`, `UserRepository` |
| `backend/src/main/java/com/bdquickmart/modules/catalog/CatalogService.java` | Category/product CRUD + filters | `listProducts`, `listCustomerProducts`, `getProduct` | products, categories, inventory |
| `backend/src/main/java/com/bdquickmart/modules/catalog/ProductSearchService.java` | Typo-tolerant search, suggestions, sort whitelist | `search`, `suggest` | `ProductSearchRepository`, `SearchSynonymRepository` |
| `backend/src/main/java/com/bdquickmart/modules/catalog/ProductSearchRepository.java` | Native PostgreSQL query with named parameters + static ORDER BY whitelist; Java trigram fallback for H2 | `search`, `count`, `suggest` | products, categories, inventory, product_keywords, search_synonyms |
| `backend/src/main/java/com/bdquickmart/modules/catalog/ProductSort.java` | Allowed sort values | `parse` (`relevance`, `price_asc`, `price_desc`, `name_asc`, `newest`) | controllers |
| `backend/src/main/java/com/bdquickmart/modules/catalog/TrigramSimilarity.java` | Portable trigram Jaccard similarity used by the H2 fallback | `score` | `ProductSearchRepository` |
| `backend/src/main/java/com/bdquickmart/modules/recommendation/RecommendationService.java` | SQL recommendations (co-occurrence, buy again, popular) | `frequentlyBoughtTogether`, `buyAgain`, `popular` | `OrderItemRepository` |
| `backend/src/main/java/com/bdquickmart/modules/ai/AiChatService.java` | Chat orchestration, tool loop, fallback, rate limit, safe logging | `chat`, `isEnabled`, `status` | `GroqClient`, `AiToolService`, `AiRateLimiter`, `ProductSearchService` |
| `backend/src/main/java/com/bdquickmart/modules/ai/AiToolService.java` | Tool definitions and execution scoped to the JWT customer | `toolDefinitions`, `execute` | `ProductSearchService`, `OrderService` |
| `backend/src/main/java/com/bdquickmart/modules/ai/GroqClient.java` | OpenAI-compatible HTTP client (JDK `HttpClient`) | `complete` | Groq API |
| `backend/src/main/java/com/bdquickmart/modules/ai/AiRateLimiter.java` | Per-user in-memory sliding 1-minute window | `tryAcquire` | `AiChatService` |
| `backend/src/main/java/com/bdquickmart/modules/demo/DemoDataSeeder.java` | Demo data seed + scoped cleanup | `seed`, `cleanup` | `OrderRepository`, `OrderStatusEventRepository`, `UserRepository` |
| `backend/src/main/java/com/bdquickmart/modules/order/OrderService.java` | Checkout, transitions, assignment, dashboard | `checkout`, `transition`, `assignRider`, `reorder`, `dashboard` | orders, inventory, users |
| `backend/src/main/java/com/bdquickmart/modules/order/OrderStatus.java` | State machine | `canTransitionTo`, `isCancellation` | `OrderService` |
| `backend/src/main/java/com/bdquickmart/modules/inventory/InventoryService.java` | Stock, adjustments, low stock | `deductForOrder`, `restoreForCancellation`, `listLowStock` | inventory |
| `backend/src/main/java/com/bdquickmart/modules/rider/RiderService.java` | Availability + eligible riders | `setAvailability`, `getAvailability`, `isOnline`, `eligibleRiders` | rider_availability, users |
| `backend/src/main/java/com/bdquickmart/modules/wishlist/WishlistService.java` | Wishlist + move-to-cart | `add`, `remove`, `list`, `moveToCart` | wishlists, products, inventory |

Quick orientation table for client entry files:

| File | What it does | Key classes/functions | Talks to |
|---|---|---|---|
| `customer-app/lib/main.dart` | Wires storage, config, API client, auth, cart, wishlist | `main` | Backend `/api/v1` |
| `customer-app/lib/core/network/api_client.dart` | Dio + Bearer + single-flight refresh | `ApiClient` | Backend |
| `customer-app/lib/core/router/app_router.dart` | Routes + auth redirects | `createAppRouter`, `AppRoutes` | All customer screens |
| `rider-app/lib/main.dart` | Wires rider auth (`pendingAllowed: true`) | `main` | Backend `/api/v1` |
| `rider-app/lib/features/assignments/data/rider_api.dart` | Rider API calls | `RiderApi` | Backend `/api/v1/rider/**` |
| `admin-web/src/lib/api/client.ts` | Axios + Bearer + single-flight refresh | `ApiClient` | Backend |
| `admin-web/src/features/auth/AuthProvider.tsx` | Admin session + role rejection | `AuthProvider` | Backend `/api/v1/auth/*` |
| `admin-web/src/app/router.tsx` | Admin routes + guards | `router` | All admin pages |

---

## D. Flow Walkthroughs (All 10 Flows, Whole System)

### D.1 Login, token refresh, logout, role check

1. **Register (customer or rider):** `POST /api/v1/auth/register`
   (`backend/src/main/java/com/bdquickmart/modules/auth/AuthController.java` →
   `AuthService.register`). Only roles `CUSTOMER` and `RIDER` allowed. Email is
   trimmed + lowercased; phone trimmed; BCrypt hash stored. Customer starts
   `ACTIVE`; rider starts `PENDING`. Returns 201 `UserResponse` (no tokens).
2. **Login:** `POST /api/v1/auth/login` with `{identifier, password}` (email
   or phone). `AuthService.login` checks password with BCrypt, rejects
   `DISABLED`/`REJECTED` (`AccountDisabledException`, `BDQM-0412`), and issues
   `AuthResponse {accessToken, refreshToken, tokenType, expiresInSeconds,
   user}`. Access token: HS256, `purpose=access`, 900 s. Refresh token:
   `purpose=refresh`, `familyId`, 604800 s; only its SHA-256 hash is stored in
   `refresh_tokens` (`JwtService.hashToken`). A `PENDING` rider can log in.
3. **Client role check:**
   - Customer app: `AuthController(allowedRole: 'CUSTOMER', pendingAllowed: false)`
     in `customer-app/lib/features/auth/state/auth_controller.dart` rejects
     other roles and PENDING accounts.
   - Rider app: `AuthController(allowedRole: 'RIDER', pendingAllowed: true)` in
     `rider-app/lib/features/auth/state/auth_controller.dart`; PENDING goes to
     the `/pending` screen; "Check status" calls `refreshSession()`.
   - Admin web: `AuthProvider.login` in
     `admin-web/src/features/auth/AuthProvider.tsx` requires `isPrivileged`
     (`ADMIN`, `SUPER_ADMIN`, `STORE_MANAGER`, `INVENTORY_OPERATOR` from
     `admin-web/src/features/auth/roles.ts`).
4. **Authenticated requests:** every client sends
   `Authorization: Bearer <accessToken>`. Backend
   `JwtAuthenticationFilter` skips public paths, parses the JWT
   (`JwtService.parse`), requires `purpose=access`, loads the user from
   `users` by `publicId` (`sub`), and rebuilds authorities from the DB:
   `ROLE_<role>`; `PERM_RIDER_ACTIVE` for ACTIVE riders;
   `PERM_APPROVE_RIDERS` for ADMIN and SUPER_ADMIN;
   `PERM_PROVISION_PRIVILEGED` for SUPER_ADMIN. `SecurityConfig` maps paths to
   authorities (table in section E). Expired token → 401 `BDQM-0411`; invalid
   → 401 `BDQM-0410` (`RestAuthenticationEntryPoint`); missing authority →
   403 `BDQM-0403` (`RestAccessDeniedHandler`).
5. **Refresh:** `POST /api/v1/auth/refresh` `{refreshToken}`. `AuthService.refresh`
   locks the stored row with `RefreshTokenRepository.findByHashForUpdate`,
   rejects wrong purpose/expired/disabled users, detects replay (a revoked row
   revokes the whole `familyId`), rotates: old row gets `revokedAt` and
   `replacedByHash`, a new pair is issued in the same family. Clients retry
   once after a 401 using single-flight refresh:
   `customer-app/lib/core/network/api_client.dart`,
   `rider-app/lib/core/network/api_client.dart`,
   `admin-web/src/lib/api/client.ts`. Auth calls themselves use a bare client
   with no refresh (`AuthApi`, `admin-web/src/features/auth/authApi.ts`).
6. **Logout:** `POST /api/v1/auth/logout` (Bearer). `AuthService.logout` revokes
   all live refresh tokens of the user (`RefreshTokenRepository.findLiveByUserId`).
   Clients clear local tokens. Admin web calls it best-effort in
   `AuthProvider.logout`; apps call it in `AuthController.logout`.
7. **Me:** `GET /api/v1/auth/me` returns the current `UserResponse`.
8. **Token storage:** customer/rider apps store both tokens in
   `flutter_secure_storage` (`customer-app/lib/core/storage/token_storage.dart`,
   `rider-app/lib/core/storage/token_storage.dart`, keys `bdqm.accessToken`,
   `bdqm.refreshToken`); admin web keeps access token in memory in `ApiClient`
   and refresh token in `sessionStorage` key `bdqm.refreshToken`
   (`admin-web/src/features/auth/session.ts`, documented as XSS-exposed).

### D.2 Product listing (data source, endpoint, pagination)

- **Data source:** PostgreSQL `products` (not soft-deleted; customers see only
  `available = true`) joined in `CatalogService.toResponse` with
  `categories.name` and the `inventory` row (`stockQuantity`,
  `inStock = available && stock > 0`, `effectivePrice = discountPrice ??
  basePrice`). `ProductResponse` includes optional `nameBn`.
- **Customer endpoint:** `GET /api/v1/customer/products` with optional query
  parameters `q` (alias `search`), `categoryId`, `minPrice`, `maxPrice`,
  `inStock`, `sort`, `page`, `size`
  → `CustomerCatalogController.products` → `ProductSearchService.search` →
  `ProductSearchRepository` (native PostgreSQL query with named parameters and
  a static ORDER BY whitelist) or the portable Java trigram fallback on H2.
  Response `ApiResponse<List<ProductResponse>>`; default page size 50, max 100.
  Legacy `search` is kept; `q` wins when both are sent.
- **Admin endpoint:** `GET /api/v1/admin/products` accepts the same filters
  plus `availableOnly` → `AdminCatalogController.products` →
  `ProductSearchService.search` (admin list is not forced to available-only).
- **Ordering:** `sort` is whitelisted in `ProductSort.parse` (`relevance`,
  `price_asc`, `price_desc`, `name_asc`, `newest`); unknown values → HTTP 400
  `BDQM-0400`. Default is `relevance` when `q` is present, otherwise
  `name_asc`. User input is never concatenated into SQL.
- **Pagination:** product lists accept `page`/`size` query parameters; the
  response is still a list (page metadata is used for slicing). Customer order
  history is paged separately: `GET /api/v1/customer/orders/page?page=0&size=10`
  → `OrderService.listForCustomerPaged` returns `OrderPageResponse {content,
  page, size, totalElements, totalPages, last}` (size 1..50 validated).
- **Customer app UI:** `HomeScreen` loads categories + products and shows up to
  6; `ProductsScreen` sends `q`, filters and `sort` to the server and renders
  the returned list directly.

### D.3 Search, category filter, and sorting

- **Search (server-side):** `ProductSearchService.search` normalises `q`,
  maps Bangla/Banglish synonyms through `search_synonyms` (for example
  `chal`/`চাল` → rice, `dal` → lentil, `dim`/`ডিম` → egg, `doodh`/`দুধ` →
  milk, `alu` → potato, `piyaj` → onion) and matches `product_keywords`
  (per-product extra keywords), product `name`, `name_bn` and SKU. On
  PostgreSQL it uses `pg_trgm` (`ILIKE`, `%` similarity operator,
  `similarity()` ranking) backed by GIN trigram indexes
  (`idx_products_name_trgm`, `idx_products_name_bn_trgm`); on H2 tests it uses
  `TrigramSimilarity` (trigram Jaccard) as a portable fallback.
- **Suggestions:** `GET /api/v1/customer/products/suggest?q=` →
  `CustomerCatalogController.suggest` → `ProductSearchService.suggest`
  (returns up to 8 product suggestions, only for meaningful queries).
- **Category/price/stock filters (server-side):** `categoryId`, `minPrice`,
  `maxPrice`, `inStock` are bound as named parameters in
  `ProductSearchRepository`; customer list always excludes unavailable
  products, admin list can pass `availableOnly`.
- **Sorting (server-side, whitelisted):** `ProductSort.parse` maps
  `relevance` (trigram score then name), `price_asc`, `price_desc`,
  `name_asc`, `newest` to fixed SQL ORDER BY fragments — never user text.
  Customer `ProductsScreen` sort dropdown and admin `ProductsPage` sort
  dropdown both call the backend. Admin `OrdersPage` filter remains
  client-side in memory over `orderApi.list()`; admin `LowStockPage` filters
  are server-side (`inventoryApi.lowStock`).

### D.4 Product detail, add to cart, cart update

1. **Product detail:** customer `ProductDetailScreen._load` →
   `CatalogApi.product(publicId)` → `GET /api/v1/customer/products/{publicId}`
   → `CustomerCatalogController.product` → `CatalogService.getProduct`.
2. **Add to cart:** local only. `ProductCard` / `ProductDetailScreen` call
   `CartController.add(product)` in
   `customer-app/lib/features/cart/state/cart_controller.dart`; quantity is
   clamped to `stockQuantity`; lines are saved as JSON in SharedPreferences key
   `bdqm.cart.v1`; no server call. There is no server cart (`modules/cart` is
   an empty placeholder).
3. **Cart update:** `CartScreen` +/- call
   `CartController.setQuantity(publicId, qty)` (≤ 0 removes). Totals:
   `subtotal` = Σ `effectivePrice × qty`; `discount` = Σ (`basePrice −
   effectivePrice`) × qty; `delivery` = 0 if cart empty or subtotal ≥ 1000
   else 40; `total = subtotal − discount + delivery`.
4. **Admin equivalent:** admin web has no cart; `ProductsPage` creates, edits
   and deletes products via `POST /api/v1/admin/products`,
   `PUT /api/v1/admin/products/{publicId}` and
   `DELETE /api/v1/admin/products/{publicId}`; `InventoryPage` sets stock and
   adjustments via `PUT /api/v1/admin/inventory/{productPublicId}/stock`,
   `POST /api/v1/admin/inventory/{productPublicId}/adjust` and reads
   `GET /api/v1/admin/inventory/{productPublicId}/history`.

### D.5 Checkout / place order (COD), stock reduction, idempotency

1. Customer `CheckoutScreen` creates `_idempotencyKey = newIdempotencyKey()`
   (`customer-app/lib/features/orders/data/order_api.dart`) once per screen.
2. Before sending, `CheckoutScreen._placeOrder` fetches fresh products and
   calls `CartController.revalidate(fresh)`; unavailable product, changed
   price, or quantity above stock blocks the order with a message.
3. `OrderApi.checkout` → `POST /api/v1/customer/checkout` with
   `{idempotencyKey, items: [{productPublicId, quantity}], deliveryAddress,
   contactPhone, notes, paymentMethod: "COD"}` →
   `CustomerOrderController.checkout` → `OrderService.checkout`.
4. **Idempotency:** `OrderRepository.findByIdempotencyKey` first: same key +
   same customer returns the original order; other customer → `CONFLICT`.
   DB unique constraint `uk_orders_idempotency_key`.
5. **Validation & merge:** lines merged by product id (`mergeQuantities`);
   each product must exist, be available, not deleted.
6. **Stock reduction (no oversell):** for each product
   `InventoryService.deductForOrder` → `InventoryRepository.findByProductIdForUpdate`
   (`@Lock(PESSIMISTIC_WRITE)`), insufficient stock → `CONFLICT` "Insufficient
   stock for product"; otherwise reduces `quantityOnHand` and writes
   `inventory_adjustments` with reason `ORDER_PLACED`.
7. **Totals (server):** `subtotal` = Σ `basePrice × qty`; `discount` = Σ
   (`basePrice − effectivePrice`) × qty; `deliveryFee` = 0 when subtotal ≥
   `FREE_DELIVERY_THRESHOLD` (1000.00) else `DELIVERY_FEE` (40.00);
   `total` = subtotal − discount + deliveryFee. Payment method only `COD`
   (`PaymentMethod` enum, `@Pattern("COD")`, DB CHECK).
8. **Save:** `OrderEntity` status `PENDING`, `OrderItemEntity` snapshots
   (name, unitPrice, lineTotal), first `OrderStatusEventEntity` "Order placed".
   Response 201 `OrderResponse`.
9. **After success:** customer app clears the cart and opens
   `/home/orders/{publicId}`. Retry after error reuses the same idempotency key.
10. **Admin view:** order appears as PENDING in `OrdersPage`; admin changes
    status via `POST /api/v1/admin/orders/{publicId}/status`; cancelling restores
    stock (`InventoryService.restoreForCancellation`, reason `ORDER_CANCELLED`).

### D.6 Order status lifecycle (state machine) and who can change what

`backend/src/main/java/com/bdquickmart/modules/order/OrderStatus.java`
(`canTransitionTo`):

```
PENDING          → CONFIRMED, CANCELLED, REJECTED
CONFIRMED        → PREPARING, CANCELLED
PREPARING        → READY_FOR_PICKUP, CANCELLED
READY_FOR_PICKUP → ASSIGNED, CANCELLED
ASSIGNED         → PICKED_UP, CANCELLED
PICKED_UP        → OUT_FOR_DELIVERY, FAILED_DELIVERY
OUT_FOR_DELIVERY → DELIVERED, FAILED_DELIVERY
DELIVERED, CANCELLED, REJECTED, FAILED_DELIVERY → terminal
```

| Actor | Endpoint | Allowed statuses | Extra rule |
|---|---|---|---|
| Admin / operational roles | `POST /api/v1/admin/orders/{publicId}/status` → `OrderService.transition(..., riderAction=false)` | Any transition allowed by the machine **except** `PICKED_UP`, `OUT_FOR_DELIVERY`, `DELIVERED`, `FAILED_DELIVERY` (those throw FORBIDDEN) | Admin UI buttons per status in `ADMIN_ACTIONS` (`admin-web/src/pages/OrdersPage.tsx`): PENDING → CONFIRMED / REJECTED / CANCELLED; CONFIRMED → PREPARING / CANCELLED; PREPARING → READY_FOR_PICKUP / CANCELLED; READY_FOR_PICKUP / ASSIGNED → CANCELLED |
| Rider | `POST /api/v1/rider/orders/{publicId}/status` → `OrderService.transition(..., riderAction=true)` | Only `PICKED_UP`, `OUT_FOR_DELIVERY`, `DELIVERED`, `FAILED_DELIVERY` | `RiderController.requireAssignedToMe`; app sends them from `DeliveryScreen` |
| Customer | none | none | only reads via `GET /api/v1/customer/orders/{publicId}` |

Every transition saves `OrderStatusEventEntity` (from, to, note). Cancellation-
type statuses (`CANCELLED`, `REJECTED`, `FAILED_DELIVERY`, via
`isCancellation()`) restore stock. `OrderEntity.transitionTo` sets `riderId`/
`assignedAt` on ASSIGNED, `pickedUpAt`, `deliveredAt`, clears `riderId` on
cancellation. Invalid transition → `BusinessException(CONFLICT)`.

### D.7 Admin assigns rider → rider sees assignment → marks delivered

1. Admin web `OrdersPage` loads eligible riders: `riderApi.eligible()` →
   `GET /api/v1/admin/riders/eligible` → `AdminRiderController.eligible` →
   `RiderService.eligibleRiders` (ACTIVE riders, each with `online`).
2. Assign form shows only for orders in `READY_FOR_PICKUP`; "Assign rider" →
   `orderApi.assign` → `POST /api/v1/admin/orders/{publicId}/assign`
   `{riderPublicId}` → `AdminOrderController.assign` → `OrderService.assignRider`:
   order must be `READY_FOR_PICKUP` (else 409 CONFLICT — the state machine
   only allows `READY_FOR_PICKUP → ASSIGNED`); rider must be RIDER + ACTIVE
   (else 409 `BDQM-0414`) and currently online in `rider_availability` (else
   409 `BDQM-0413`); rider must have no active deliveries (counted in
   `ASSIGNED`, `PICKED_UP`, `OUT_FOR_DELIVERY` via
   `OrderRepository.countByRiderIdAndStatus`) else `CONFLICT`. Order becomes
   `ASSIGNED` with `riderId`/`assignedAt`; event "Rider assigned: <name>".
   Admin `OrdersPage` shows the server error message (`errorMessage(err)`) if
   assignment is rejected.
3. Rider app `DashboardScreen` / `AssignmentsScreen` call
   `RiderApi.assignedOrders()` → `GET /api/v1/rider/orders/assigned` →
   `RiderController.assigned` → `OrderService.listForRider`. Tapping opens
   `/delivery/{publicId}` (`DeliveryScreen`).
4. Rider presses buttons in `DeliveryScreen._update`:
   `ASSIGNED` → `PICKED_UP` ("Confirm pickup"), `PICKED_UP` →
   `OUT_FOR_DELIVERY` ("Out for delivery"), `OUT_FOR_DELIVERY` → `DELIVERED`
   ("Complete delivery") or `FAILED_DELIVERY` ("Report delivery failure"), note
   "Updated by rider" → `RiderApi.setStatus` →
   `POST /api/v1/rider/orders/{publicId}/status` →
   `RiderController.status` (`requireAssignedToMe`) →
   `OrderService.transition(..., riderAction=true)`.
5. Customer app `OrderDetailScreen` polls every 5 seconds and shows the new
   status and events. Admin web sees the update after a reload or clicking
   Details/Refresh (no polling on admin pages).

### D.8 Wishlist, reorder, low-stock alert (admin)

- **Wishlist (customer app only):**
  - `POST /api/v1/customer/wishlist` `{productPublicId}` →
    `CustomerWishlistController.add` → `WishlistService.add` (idempotent; 404
    if product deleted/missing; 422 if unavailable).
  - `GET /api/v1/customer/wishlist` → `WishlistService.list`: live status per
    item `AVAILABLE`, `OUT_OF_STOCK`, `UNAVAILABLE`, `DELETED`; response
    `{items, totalItems, availableItems}`.
  - `DELETE /api/v1/customer/wishlist/{productPublicId}`.
  - `POST /api/v1/customer/wishlist/{productPublicId}/move-to-cart?remove=true`
    with optional `{quantity}` (1..99) → `WishlistService.moveToCart`:
    validates product/stock, clamps quantity to stock, returns
    `WishlistCartLineResponse` with live price/stock, deletes the wishlist row
    when `remove=true`, **no stock deducted**. Customer app adds the returned
    line to `CartController`.
  - Customer UI: heart on `ProductCard` / `ProductDetailScreen` toggles via
    `WishlistController.toggle`; `WishlistScreen` lists and moves to cart.
- **Reorder (customer app only):**
  `POST /api/v1/customer/orders/{publicId}/reorder` → `OrderService.reorder`:
  ownership check, each original line compared with current product/stock →
  reasons `PRODUCT_REMOVED`, `PRODUCT_UNAVAILABLE`, `OUT_OF_STOCK` or
  available with `suggestedQuantity = min(requested, stock)`; no writes, not a
  price quote. Response `ReorderResponse {sourceOrderPublicId, totalItems,
  reorderableItems, items}`. `ReorderScreen` adds available lines to the cart;
  checkout recalculates.
- **Low-stock alert (admin web only):**
  Derived state `quantityOnHand <= reorderThreshold`; no alert rows.
  `GET /api/v1/admin/inventory/low-stock?search=&status=LOW|OUT_OF_STOCK` →
  `AdminInventoryController.lowStock` → `InventoryService.listLowStock`
  (status `OUT_OF_STOCK` when qty 0 else `LOW`; search by name/SKU; sorted
  out-of-stock first, then quantity, then name) → `LowStockResponse {items,
  totalItems, lowCount, outOfStockCount}`. `LowStockPage` shows counts and
  rows; `PUT /api/v1/admin/inventory/{productPublicId}/threshold` →
  `InventoryService.setThreshold` (no adjustment row). Dashboard/Analytics
  show `lowStockItems` from `InventoryService.countLowStock`.

### D.9 Language switching (Bangla / English) and where stored

- Client-side only; backend has no locale endpoint and stores no language.
- Customer and rider apps: `LocaleController` in
  `customer-app/lib/core/localization/locale_controller.dart` and
  `rider-app/lib/core/localization/locale_controller.dart` stores the code in
  SharedPreferences key `app_locale` (default `bn`). `ProfileScreen` radio
  buttons (`বাংলা` / `English`) call `setLanguageCode`. `app.dart` rebuilds
  `MaterialApp.router` with `locale` and `AppLocalizations` from
  `app_localizations.dart`. Translation coverage is partial (many labels are
  hardcoded English).
- Admin web: English only.

### D.10 Rider online/offline availability

1. Rider app `DashboardScreen._load` → `RiderApi.availability()` →
   `GET /api/v1/rider/availability` → `RiderController.availability` →
   `RiderService.getAvailability(publicId)` → `{online}` (default false).
2. Toggle → `RiderApi.setAvailability(bool)` →
   `POST /api/v1/rider/availability` `{online}` → `RiderController.availability`
   → `RiderService.setAvailability(publicId, online)`: requires RIDER +
   ACTIVE else `CONFLICT`; upserts `rider_availability` (PK user id).
3. Admin sees it via `GET /api/v1/admin/riders` and `/riders/eligible`
   (`RiderService.isOnline`); `RidersPage` shows Online/Offline, `OrdersPage`
   shows it in the rider dropdown.
4. Assignment now requires the rider to be online: `OrderService.assignRider`
   reads `rider_availability` and rejects offline riders with 409 `BDQM-0413`
   (or non-active riders with `BDQM-0414`).

### D.11 Recommendations (SQL, no ML)

1. **Frequently bought together:** customer `ProductDetailScreen` calls
   `CatalogApi.frequentlyBoughtTogether(publicId)` →
   `GET /api/v1/customer/products/{publicId}/frequently-bought-together` →
   `CustomerRecommendationController.frequentlyBoughtTogether` →
   `RecommendationService.frequentlyBoughtTogether` →
   `OrderItemRepository.findCoOccurringProductIds` (products bought in the
   same `DELIVERED` order, ranked by co-occurrence count, limit 6). If fewer
   than 3 results, falls back to same-category popular products, then popular
   products (last 30 days), then alphabetical. Deleted, unavailable and
   out-of-stock products are excluded.
2. **Buy again:** `HomeScreen` calls `CatalogApi.buyAgain()` →
   `GET /api/v1/customer/recommendations/buy-again` →
   `CustomerRecommendationController.buyAgain` → `RecommendationService.buyAgain`
   → `OrderItemRepository.findBuyAgainProductIds` for the authenticated
   customer (`OrderService`/`JwtAuthenticationFilter` principal name =
   user `publicId`), most frequent first, limit 10.
3. **Popular:** `HomeScreen` calls `CatalogApi.popular()` →
   `GET /api/v1/customer/products/popular` →
   `RecommendationService.popular` → `OrderItemRepository.findPopularProductIds`
   over `DELIVERED` orders in the last 30 days, limit 10.
4. All three endpoints return `ProductResponse` lists filtered to available,
   non-deleted, in-stock products; tapping a card opens product detail and the
   card button adds to the local cart.

### D.12 Groq AI shopping assistant (tool calling, rate limit, fallback)

1. **Status:** customer app `HomeScreen` calls `ChatApi.status()` →
   `GET /api/v1/ai/status` → `AiStatusController.status` →
   `AiChatService.status()` → `{enabled: ai.enabled && hasGroqKey, provider:
   "groq"}`. If `enabled` is false the AI entry card is hidden and the app
   never calls the chat endpoint. When `AI_ENABLED=false` (default) no code
   path calls Groq.
2. **Chat request:** `ChatScreen` sends `POST /api/v1/customer/chat`
   `{message, history: [{role, content}, ...]}` with the customer JWT →
   `CustomerChatController.chat` → `AiChatService.chat(customerPublicId, req)`.
   Message is sanitised (control characters stripped, whitespace collapsed);
   blank or > `AI_MAX_MESSAGE_LENGTH` (500) → 400; history keeps only the last
   `AI_MAX_HISTORY_TURNS` (10) `user`/`assistant` entries (any `system`/`tool`
   entries from the client are dropped).
3. **Disabled / missing key:** `AiChatService` returns the fallback reply
   ("AI is unavailable right now. Please try again shortly.") plus local
   `ProductSearchService` search results and `suggestedActions: ["retry"]`
   with HTTP 200 — no Groq call.
4. **Rate limit:** `AiRateLimiter.tryAcquire(customerPublicId)` enforces a
   per-user sliding window of `AI_RATE_LIMIT_PER_MINUTE` (20) requests per
   minute in an in-memory `ConcurrentHashMap` (single instance; reset on
   restart). Over the limit → `BusinessException(RATE_LIMITED)` → HTTP 429
   `BDQM-0429` before any provider call.
5. **Tool loop (max 4 iterations, 15 s total deadline):**
   `AiChatService` builds messages (`SYSTEM_PROMPT` + history + user) and the
   five tool definitions from `AiToolService.toolDefinitions()`:
   `search_products(query, maxPrice?, category?)`, `get_product(publicId)`,
   `get_my_orders()`, `get_order_status(orderPublicId)`,
   `recipe_ingredients(dish, ingredients[])`. It calls
   `GroqClient.complete(...)` (`POST {GROQ_BASE_URL}/chat/completions`,
   `tool_choice: "auto"`, `temperature: 0.2`, `max_completion_tokens: 600`).
   When the model returns `tool_calls`, `AiToolService.execute(name, args,
   customerPublicId)` runs the tool against real services/DB and the JSON
   result is appended as a `tool` message; loop until a final text answer or
   the iteration cap. `get_my_orders` and `get_order_status` are scoped to the
   authenticated customer (`OrderService.getOrder(id, customerPublicId,
   false)`), and foreign/missing orders return a generic "not found".
   `recipe_ingredients` treats the LLM's proposed ingredient names as data,
   maps each (max 12) to the real catalog via `ProductSearchService` and
   reports matched products and unavailable ingredients.
6. **Retry and fallback:** `GroqClient` marks 429/5xx/IO errors retryable;
   `AiChatService` retries once after `AI_RETRY_BACKOFF_MILLIS` (400 ms) if the
   deadline allows. Timeouts (per-request timeout derived from the 15 s total
   budget), repeated 429/5xx, invalid/empty tool calls or exhausted tool
   iterations return a safe fallback/limit reply (200) — never a 500. Price,
   stock and order status shown to the user come only from tool results.
7. **Response:** `{reply, products: [{id, name, price, stock, imageUrl}],
   suggestedActions}` where actions are tokens `view_products`, `add_to_cart`,
   `view_orders`, `retry`. Product cards tap to product detail; their button
   adds to the local cart.
8. **Logging:** INFO logs contain only metadata (`outcome`, tool call count,
   product count, duration, traceId) — never message bodies, user text or
   secrets. Prompts, tool results and user text are treated as data
   (prompt-injection resistant system prompt).

```mermaid
sequenceDiagram
    actor C as Customer App ChatScreen
    participant API as CustomerChatController
    participant SVC as AiChatService
    participant RL as AiRateLimiter
    participant GROQ as GroqClient (Groq API)
    participant TOOLS as AiToolService
    participant DB as Services and PostgreSQL
    C->>API: POST /api/v1/customer/chat (JWT, message, history)
    API->>SVC: chat(customerPublicId, request)
    SVC->>SVC: sanitise message, trim history, check isEnabled()
    alt AI disabled or key missing
        SVC->>DB: ProductSearchService local search
        SVC-->>C: 200 fallback reply + products + retry
    else enabled
        SVC->>RL: tryAcquire(customerPublicId)
        alt rate limit exceeded
            RL-->>C: 429 BDQM-0429
        else allowed
            loop max 4 tool iterations or 15 s deadline
                SVC->>GROQ: POST /chat/completions (messages + 5 tools)
                alt model returns tool_calls
                    GROQ-->>SVC: tool_calls
                    SVC->>TOOLS: execute(name, arguments, customerPublicId)
                    TOOLS->>DB: search/products/orders scoped to customer
                    DB-->>TOOLS: real data
                    TOOLS-->>SVC: tool result JSON
                else final answer
                    GROQ-->>SVC: assistant message
                end
            end
            SVC-->>C: 200 reply + products + suggestedActions
        end
    end
```

### D.13 Demo data seeder and cleanup

- `config/DemoProperties.java` binds `app.demo.*` (`DEMO_SEED`,
  `DEMO_SEED_DRY_RUN`, `DEMO_SEED_CLEANUP`). `DemoSeedRunner`
  (`ApplicationRunner`) runs only when `app.demo.enabled=true`, and only on a
  local/test database (JDBC URL contains `jdbc:h2`, `localhost` or
  `127.0.0.1`) unless `CONFIRM_PROD_SEED=yes` is set.
- `DemoDataSeeder.seed(dryRun)` is idempotent (orders keyed by idempotency
  keys `demo-seed-1..10`) and creates 3 users `demo-customer-<n>@example.test`
  (random passwords; cannot be guessed), demo categories/products and 10
  `DELIVERED` orders with address prefix `DEMO:` and note `DEMO DATA - safe to
  delete`; `cleanup(dryRun)` deletes only demo orders/items/events and demo
  users that own no non-demo orders. Dry-run reports counts without writing.

---

## E. API Endpoint Table (Whole System)

All paths include `/api/v1`. "Public" = no token. "Authenticated" = any valid
access token. `PERM_RIDER_ACTIVE` = RIDER with status ACTIVE.
`PERM_APPROVE_RIDERS` = ADMIN or SUPER_ADMIN.
`PERM_PROVISION_PRIVILEGED` = SUPER_ADMIN only.
"Four operational roles" = ADMIN, SUPER_ADMIN, STORE_MANAGER,
INVENTORY_OPERATOR.

| Method | Path | Role | Controller.method | Service method | Tables touched |
|---|---|---|---|---|---|
| GET | `/api/v1/health` | Public | `HealthController.health` | none (direct DB probe) | none (probe only) |
| GET | `/api/v1/ai/status` | Public | `AiStatusController.status` | `AiChatService.status` | none |
| POST | `/api/v1/auth/register` | Public | `AuthController.register` | `AuthService.register` | users |
| POST | `/api/v1/auth/login` | Public | `AuthController.login` | `AuthService.login` | users, refresh_tokens |
| POST | `/api/v1/auth/refresh` | Public | `AuthController.refresh` | `AuthService.refresh` | refresh_tokens, users |
| POST | `/api/v1/auth/logout` | Authenticated | `AuthController.logout` | `AuthService.logout` | refresh_tokens, users |
| GET | `/api/v1/auth/me` | Authenticated | `AuthController.me` | `AuthService.me` | users |
| GET | `/api/v1/customer/ping` | `ROLE_CUSTOMER` | `Customer.RoleProbeController.ping` | none | none |
| GET | `/api/v1/customer/categories` | `ROLE_CUSTOMER` | `CustomerCatalogController.categories` | `CatalogService.listCategories(activeOnly=true)` | categories |
| GET | `/api/v1/customer/products` | `ROLE_CUSTOMER` | `CustomerCatalogController.products` | `ProductSearchService.search` | products, categories, inventory, product_keywords, search_synonyms |
| GET | `/api/v1/customer/products/suggest` | `ROLE_CUSTOMER` | `CustomerCatalogController.suggest` | `ProductSearchService.suggest` | products, inventory, product_keywords, search_synonyms |
| GET | `/api/v1/customer/products/{publicId}` | `ROLE_CUSTOMER` | `CustomerCatalogController.product` | `CatalogService.getProduct` | products, categories, inventory |
| GET | `/api/v1/customer/products/{publicId}/frequently-bought-together` | `ROLE_CUSTOMER` | `CustomerRecommendationController.frequentlyBoughtTogether` | `RecommendationService.frequentlyBoughtTogether` | orders, order_items, products, categories, inventory |
| GET | `/api/v1/customer/products/popular` | `ROLE_CUSTOMER` | `CustomerRecommendationController.popular` | `RecommendationService.popular` | orders, order_items, products, categories, inventory |
| GET | `/api/v1/customer/recommendations/buy-again` | `ROLE_CUSTOMER` | `CustomerRecommendationController.buyAgain` | `RecommendationService.buyAgain` | orders, order_items, products, categories, inventory |
| POST | `/api/v1/customer/chat` | `ROLE_CUSTOMER` | `CustomerChatController.chat` | `AiChatService.chat` | products, categories, inventory, orders, order_items, order_status_events, users (read-only via tools) |
| POST | `/api/v1/customer/checkout` | `ROLE_CUSTOMER` | `CustomerOrderController.checkout` | `OrderService.checkout` | orders, order_items, order_status_events, inventory, inventory_adjustments, products |
| GET | `/api/v1/customer/orders` | `ROLE_CUSTOMER` | `CustomerOrderController.orders` | `OrderService.listForCustomer` | orders, order_items, order_status_events |
| GET | `/api/v1/customer/orders/page` | `ROLE_CUSTOMER` | `CustomerOrderController.ordersPage` | `OrderService.listForCustomerPaged` | orders, order_items, order_status_events |
| POST | `/api/v1/customer/orders/{publicId}/reorder` | `ROLE_CUSTOMER` | `CustomerOrderController.reorder` | `OrderService.reorder` | orders, order_items, products, categories, inventory |
| GET | `/api/v1/customer/orders/{publicId}` | `ROLE_CUSTOMER` | `CustomerOrderController.order` | `OrderService.getOrder` | orders, order_items, order_status_events, users |
| POST | `/api/v1/customer/wishlist` | `ROLE_CUSTOMER` | `CustomerWishlistController.add` | `WishlistService.add` | wishlists, products |
| GET | `/api/v1/customer/wishlist` | `ROLE_CUSTOMER` | `CustomerWishlistController.list` | `WishlistService.list` | wishlists, products, categories, inventory |
| DELETE | `/api/v1/customer/wishlist/{productPublicId}` | `ROLE_CUSTOMER` | `CustomerWishlistController.remove` | `WishlistService.remove` | wishlists |
| POST | `/api/v1/customer/wishlist/{productPublicId}/move-to-cart` | `ROLE_CUSTOMER` | `CustomerWishlistController.moveToCart` | `WishlistService.moveToCart` | wishlists, products, categories, inventory |
| GET | `/api/v1/rider/ping` | `PERM_RIDER_ACTIVE` | `Rider.RoleProbeController.ping` | none | none |
| GET | `/api/v1/rider/availability` | `PERM_RIDER_ACTIVE` | `RiderController.availability` | `RiderService.getAvailability` | rider_availability |
| POST | `/api/v1/rider/availability` | `PERM_RIDER_ACTIVE` | `RiderController.availability` | `RiderService.setAvailability` | rider_availability, users |
| GET | `/api/v1/rider/orders/assigned` | `PERM_RIDER_ACTIVE` | `RiderController.assigned` | `OrderService.listForRider` | orders, order_items, order_status_events |
| GET | `/api/v1/rider/orders/{publicId}` | `PERM_RIDER_ACTIVE` | `RiderController.order` | `OrderService.getOrder` | orders, order_items, order_status_events, users |
| POST | `/api/v1/rider/orders/{publicId}/status` | `PERM_RIDER_ACTIVE` | `RiderController.status` | `OrderService.getOrder`, `OrderService.transition(riderAction=true)` | orders, order_status_events, inventory, inventory_adjustments (on FAILED_DELIVERY) |
| GET | `/api/v1/admin/ping` | Four operational roles | `Admin.RoleProbeController.ping` | none | none |
| GET | `/api/v1/admin/categories` | Four operational roles | `AdminCatalogController.categories` | `CatalogService.listCategories` | categories |
| GET | `/api/v1/admin/categories/{publicId}` | Four operational roles | `AdminCatalogController.category` | `CatalogService.getCategory` | categories |
| POST | `/api/v1/admin/categories` | Four operational roles | `AdminCatalogController.createCategory` | `CatalogService.createCategory` | categories |
| PUT | `/api/v1/admin/categories/{publicId}` | Four operational roles | `AdminCatalogController.updateCategory` | `CatalogService.updateCategory` | categories |
| DELETE | `/api/v1/admin/categories/{publicId}` | Four operational roles | `AdminCatalogController.deleteCategory` | `CatalogService.deleteCategory` | categories, products (in-use check) |
| GET | `/api/v1/admin/products` | Four operational roles | `AdminCatalogController.products` | `ProductSearchService.search` | products, categories, inventory, product_keywords, search_synonyms |
| GET | `/api/v1/admin/products/{publicId}` | Four operational roles | `AdminCatalogController.product` | `CatalogService.getProduct` | products, categories, inventory |
| POST | `/api/v1/admin/products` | Four operational roles | `AdminCatalogController.createProduct` | `CatalogService.createProduct` | products, inventory, categories |
| PUT | `/api/v1/admin/products/{publicId}` | Four operational roles | `AdminCatalogController.updateProduct` | `CatalogService.updateProduct` | products, categories, inventory |
| DELETE | `/api/v1/admin/products/{publicId}` | Four operational roles | `AdminCatalogController.deleteProduct` | `CatalogService.deleteProduct` | products |
| GET | `/api/v1/admin/inventory` | Four operational roles | `AdminInventoryController.all` | `InventoryService.list` | inventory, products |
| GET | `/api/v1/admin/inventory/low-stock` | Four operational roles | `AdminInventoryController.lowStock` | `InventoryService.listLowStock` | inventory, products |
| GET | `/api/v1/admin/inventory/{productPublicId}` | Four operational roles | `AdminInventoryController.one` | `InventoryService.getByProductPublicId` | inventory, products |
| GET | `/api/v1/admin/inventory/{productPublicId}/history` | Four operational roles | `AdminInventoryController.history` | `InventoryService.history` | inventory_adjustments, inventory, products |
| PUT | `/api/v1/admin/inventory/{productPublicId}/stock` | Four operational roles | `AdminInventoryController.setStock` | `InventoryService.setStock` | inventory, inventory_adjustments, products |
| PUT | `/api/v1/admin/inventory/{productPublicId}/threshold` | Four operational roles | `AdminInventoryController.setThreshold` | `InventoryService.setThreshold` | inventory, products |
| POST | `/api/v1/admin/inventory/{productPublicId}/adjust` | Four operational roles | `AdminInventoryController.adjust` | `InventoryService.adjust` | inventory, inventory_adjustments, products |
| GET | `/api/v1/admin/orders` | Four operational roles | `AdminOrderController.orders` | `OrderService.listAll` | orders, order_items, order_status_events, users |
| GET | `/api/v1/admin/orders/{publicId}` | Four operational roles | `AdminOrderController.order` | `OrderService.getOrder` | orders, order_items, order_status_events, users |
| POST | `/api/v1/admin/orders/{publicId}/status` | Four operational roles | `AdminOrderController.status` | `OrderService.transition(riderAction=false)` | orders, order_status_events, inventory, inventory_adjustments (on cancellation) |
| POST | `/api/v1/admin/orders/{publicId}/assign` | Four operational roles | `AdminOrderController.assign` | `OrderService.assignRider` | orders, order_status_events, users |
| GET | `/api/v1/admin/orders/assignments/available` | Four operational roles | `AdminOrderController.availableAssignments` | `OrderService.availableAssignments` | orders, order_items, order_status_events |
| GET | `/api/v1/admin/dashboard/summary` | Four operational roles | `AdminOrderController.dashboard` | `OrderService.dashboard` | orders, users, inventory |
| GET | `/api/v1/admin/riders` | `PERM_APPROVE_RIDERS` | `AdminRiderController.all` | `RiderService.isOnline` per user | users, rider_availability |
| GET | `/api/v1/admin/riders/eligible` | `PERM_APPROVE_RIDERS` | `AdminRiderController.eligible` | `RiderService.eligibleRiders`, `RiderService.isOnline` | users, rider_availability |
| GET | `/api/v1/admin/riders/pending` | `PERM_APPROVE_RIDERS` | `AdminRiderController.pending` | `AuthService.pendingRiders` | users |
| POST | `/api/v1/admin/riders/{publicId}/approve` | `PERM_APPROVE_RIDERS` | `AdminRiderController.approve` | `AuthService.approveRider` | users |
| POST | `/api/v1/admin/riders/{publicId}/reject` | `PERM_APPROVE_RIDERS` | `AdminRiderController.reject` | `AuthService.rejectRider` | users |
| POST | `/api/v1/admin/users/provision` | `PERM_PROVISION_PRIVILEGED` | `AdminUserController.provision` | `AuthService.provision` | users |

Public infrastructure endpoints: `/actuator/**` (health, info, metrics),
`/v3/api-docs/**`, `/swagger-ui/**`, `/swagger-ui.html`, `/api-docs/**`,
`/ws/**` (WebSocket placeholder). **Total: 61 controller endpoints**
(55 before Step 2 + 6 new: `GET /api/v1/ai/status`,
`POST /api/v1/customer/chat`, `GET /api/v1/customer/products/suggest`,
`GET /api/v1/customer/products/{publicId}/frequently-bought-together`,
`GET /api/v1/customer/recommendations/buy-again`,
`GET /api/v1/customer/products/popular`). The live OpenAPI JSON at
`/v3/api-docs` is generated by springdoc from these controllers.

---

## F. Database

PostgreSQL 17 on Supabase. Internal PKs `BIGINT IDENTITY`; external ids
(`public_id`, `family_id`) UUID v4 strings in `VARCHAR(36)`; timestamps
`TIMESTAMPTZ` (UTC); money `NUMERIC(12,2)`.

### F.1 Main tables and key columns

- **users** — `id`, `public_id` (unique), `email`, `phone`, `password_hash`,
  `full_name`, `role`, `status`, `version`, timestamps, `deleted_at`; unique
  lower(email) and lower(phone) indexes; CHECK on role and status.
- **refresh_tokens** — `token_hash` (unique), `family_id`, `user_id`,
  `expires_at`, `created_at`, `revoked_at`, `replaced_by_hash`, `version`.
- **categories** — `public_id`, `name` (unique), `description`, `image_url`,
  `is_active`, `version`, timestamps, `deleted_at`.
- **products** — `public_id`, `name`, `name_bn` (nullable, V5), `description`,
  `sku` (unique), `category_id`, `base_price`, `discount_price`, `image_url`,
  `is_available`, `version`, timestamps, `deleted_at`; trigram GIN indexes
  `idx_products_name_trgm` and `idx_products_name_bn_trgm` (V5).
- **inventory** — `product_id` (unique), `quantity_on_hand`,
  `reorder_threshold` (default 5), `version`, `updated_at`.
- **inventory_adjustments** — `public_id`, `product_id`, `delta`,
  `quantity_after`, `reason`, `reference`, `created_at` (append-only).
- **orders** — `public_id`, `idempotency_key` (unique), `customer_id`,
  `rider_id`, `status`, `payment_method` (`COD`), `delivery_address`,
  `contact_phone`, `notes`, `subtotal_amount`, `discount_amount`,
  `delivery_fee`, `total_amount`, `assigned_at`, `picked_up_at`,
  `delivered_at`, `version`, timestamps.
- **order_items** — `order_id`, `product_id`, `product_public_id`,
  `product_name`, `unit_price`, `quantity`, `line_total` (snapshot).
- **order_status_events** — `order_id`, `public_id`, `from_status`,
  `to_status`, `note`, `created_at`.
- **rider_availability** — `user_id` (PK), `online`, `updated_at`.
- **wishlists** — `public_id`, `user_id`, `product_id`, `created_at`, unique
  `(user_id, product_id)`.
- **low_stock_products** (V4 view) — `product_public_id`, `product_name`,
  `sku`, `quantity_on_hand`, `reorder_threshold`, `alert_status`
  (`OUT_OF_STOCK` or `LOW`), `updated_at`.
- **product_keywords** (V5) — extra search keywords per product
  (`product_id`, `keyword`, unique pair); populated only with honest entries.
- **search_synonyms** (V5) — `term` → `mapped_term` pairs, unique
  `(term, mapped_term)`, seeded with a small set of Bangla/Banglish grocery
  terms (chal/চাল→rice, dal/daal/ডাল→lentil, dim/ডিম→egg, doodh/দুধ→milk,
  alu/আলু→potato, piyaj/peyaj/পেঁয়াজ→onion, tel/তেল→oil, cheeni/চিনি→sugar,
  morich/মরিচ→chili, ruti/রুটি→bread).

### F.2 Relationships (Mermaid erDiagram)

```mermaid
erDiagram
    USERS ||--o{ REFRESH_TOKENS : "owns"
    USERS ||--o{ ORDERS : "places as customer"
    USERS ||--o{ ORDERS : "delivers as rider"
    USERS ||--o| RIDER_AVAILABILITY : "sets"
    USERS ||--o{ WISHLISTS : "saves"
    CATEGORIES ||--o{ PRODUCTS : "groups"
    PRODUCTS ||--|| INVENTORY : "has stock"
    PRODUCTS ||--o{ INVENTORY_ADJUSTMENTS : "audited by"
    PRODUCTS ||--o{ ORDER_ITEMS : "snapshotted in"
    PRODUCTS ||--o{ WISHLISTS : "saved in"
    PRODUCTS ||--o{ PRODUCT_KEYWORDS : "has search keywords"
    ORDERS ||--|{ ORDER_ITEMS : "contains"
    ORDERS ||--o{ ORDER_STATUS_EVENTS : "records"

    USERS {
        bigint id PK
        varchar public_id
        varchar email
        varchar phone
        varchar password_hash
        varchar full_name
        varchar role
        varchar status
        timestamptz deleted_at
    }
    REFRESH_TOKENS {
        bigint id PK
        varchar token_hash
        varchar family_id
        bigint user_id FK
        timestamptz expires_at
        timestamptz revoked_at
        varchar replaced_by_hash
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
        bigint version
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
        bigint product_id FK
        varchar product_public_id
        varchar product_name
        numeric unit_price
        integer quantity
        numeric line_total
    }
    ORDER_STATUS_EVENTS {
        bigint id PK
        bigint order_id FK
        varchar public_id
        varchar from_status
        varchar to_status
        varchar note
    }
    RIDER_AVAILABILITY {
        bigint user_id PK
        boolean online
    }
    WISHLISTS {
        bigint id PK
        varchar public_id
        bigint user_id FK
        bigint product_id FK
    }
```

> সহজ বাংলায়: `users` থেকে `orders`-এ দুইটি সম্পর্ক — একজন customer আর
> একজন rider হিসেবে। প্রতিটি product-এর একটি `inventory` row, আর প্রতিটি
> স্টক পরিবর্তনের হিসাব `inventory_adjustments`-এ থাকে। `orders`-এর সাথে
> `order_items` (কী কী কেনা হলো) আর `order_status_events` (কে কোন ধাপে
> বদল করল) যুক্ত।

### F.3 Flyway migrations (V1–V6)

| Version | File | What it creates |
|---|---|---|
| V1 | `backend/src/main/resources/db/migration/V1__init_auth_schema.sql` | `users`, `refresh_tokens`, lower() unique indexes, CHECK constraints |
| V2 | `backend/src/main/resources/db/migration/V2__commerce_schema.sql` | `categories`, `products`, `inventory`, `inventory_adjustments`, `orders`, `order_items`, `order_status_events`, `rider_availability` |
| V3 | `backend/src/main/resources/db/migration/V3__wishlist_schema.sql` | `wishlists` with unique `(user_id, product_id)` |
| V4 | `backend/src/main/resources/db/migration/V4__inventory_low_stock.sql` | partial index `idx_inventory_low_stock_active`, view `low_stock_products` |
| V5 | `backend/src/main/resources/db/migration/V5__search_schema.sql` | `pg_trgm` extension, nullable `products.name_bn`, GIN trigram indexes `idx_products_name_trgm` / `idx_products_name_bn_trgm`, `product_keywords`, `search_synonyms` + small synonym seed (`ON CONFLICT DO NOTHING`) |
| V6 | `backend/src/main/resources/db/migration/V6__recommendation_indexes.sql` | `idx_order_items_product`, `idx_orders_customer_status`, partial `idx_orders_delivered_created` |

V5 and V6 are **additive only** (no data deleted or rewritten). Migrations are
applied out-of-band with a DDL-capable role (see
`docs/development/local-setup.md`); the runtime app connects with a
least-privilege DML role and `spring.flyway.enabled=false` by default. Known
issue: Flyway history anomaly — only V1 is recorded while V2–V4 were applied
(known issue #13 in `PROJECT_KNOWLEDGE.md`). Do not edit
`flyway_schema_history`; apply V5/V6 as reviewed SQL in a transaction and
verify the objects (see `docs/development/DEPLOYMENT.md`).

---

## G. Sequence Diagrams

### G.1 Login

```mermaid
sequenceDiagram
    autonumber
    participant C as Client (Customer App / Rider App / Admin Web)
    participant AC as AuthController
    participant AS as AuthService
    participant DB as PostgreSQL
    participant JS as JwtService

    C->>AC: POST /api/v1/auth/login with identifier and password
    AC->>AS: login(LoginRequest)
    AS->>DB: UserRepository.findByEmailOrPhone(identifier)
    DB-->>AS: UserEntity or empty
    AS->>AS: passwordEncoder.matches(password, passwordHash)
    alt invalid credentials
        AS-->>AC: throw InvalidCredentialsException
        AC-->>C: 401 BDQM-0402
    else DISABLED or REJECTED account
        AS-->>AC: throw AccountDisabledException
        AC-->>C: 401 BDQM-0412
    else success
        AS->>JS: generateAccessToken and generateRefreshToken
        JS-->>AS: access JWT and refresh JWT
        AS->>DB: save RefreshTokenEntity with SHA-256 hash and familyId
        AS-->>AC: AuthResponse
        AC-->>C: 200 ApiResponse with accessToken and refreshToken
    end
    Note over C,DB: Client role check happens in AuthController (apps) or AuthProvider (admin)
    Note over C,DB: Later a 401 triggers single-flight POST /api/v1/auth/refresh
```

### G.2 Place order (COD checkout)

```mermaid
sequenceDiagram
    autonumber
    participant App as Customer App CheckoutScreen
    participant CO as CustomerOrderController
    participant OS as OrderService
    participant IS as InventoryService
    participant DB as PostgreSQL

    App->>App: CartController.revalidate(fresh products)
    App->>CO: POST /api/v1/customer/checkout with idempotencyKey and items
    CO->>OS: checkout(customerPublicId, CheckoutRequest)
    OS->>DB: OrderRepository.findByIdempotencyKey(key)
    alt key already used by same customer
        OS-->>CO: existing OrderResponse
    else new key
        OS->>DB: load products and merge duplicate lines
        loop each product line
            OS->>IS: deductForOrder(productId, quantity)
            IS->>DB: InventoryRepository.findByProductIdForUpdate(productId)
            IS->>DB: save reduced InventoryEntity and InventoryAdjustmentEntity ORDER_PLACED
        end
        OS->>DB: save OrderEntity PENDING, OrderItemEntity list, OrderStatusEventEntity PENDING
        OS-->>CO: OrderResponse with totals
    end
    CO-->>App: 201 ApiResponse with data
    App->>App: CartController.clear() then open order detail
```

### G.3 Rider delivery

```mermaid
sequenceDiagram
    autonumber
    participant Admin as Admin Web OrdersPage
    participant AO as AdminOrderController
    participant OS as OrderService
    participant DB as PostgreSQL
    participant RC as RiderController
    participant RApp as Rider App DeliveryScreen

    Admin->>AO: POST /api/v1/admin/orders/{publicId}/assign with riderPublicId
    AO->>OS: assignRider(publicId, AssignRiderRequest)
    OS->>DB: check order status is READY_FOR_PICKUP
    OS->>DB: check rider is RIDER ACTIVE, online in rider_availability, and has no active deliveries
    OS->>DB: transition to ASSIGNED, set riderId and assignedAt, save event
    AO-->>Admin: 200 OrderResponse
    RApp->>RC: GET /api/v1/rider/orders/assigned
    RC-->>RApp: orders assigned to this rider
    RApp->>RC: POST /api/v1/rider/orders/{publicId}/status with PICKED_UP
    RC->>RC: requireAssignedToMe(order, riderPublicId)
    RC->>OS: transition(publicId, request, riderAction true)
    OS->>DB: validate OrderStatus.canTransitionTo, save event
    RC-->>RApp: 200 OrderResponse
    Note over RApp: Rider then sends OUT_FOR_DELIVERY, then DELIVERED or FAILED_DELIVERY
```

### G.4 AI chatbot request (tool calling, rate limit, fallback)

```mermaid
sequenceDiagram
    participant App as Customer App ChatScreen
    participant Chat as CustomerChatController
    participant AI as AiChatService
    participant Lim as AiRateLimiter
    participant Groq as GroqClient (Groq API)
    participant Tool as AiToolService
    participant DB as PostgreSQL

    App->>Chat: POST /api/v1/customer/chat (Bearer JWT, message, history)
    Chat->>AI: chat(customerPublicId, ChatRequest)
    AI->>AI: sanitise message, keep last 10 user/assistant turns
    alt AI disabled or GROQ_API_KEY missing
        AI->>DB: local ProductSearchService search
        AI-->>App: 200 fallback reply + products + retry action
    else enabled
        AI->>Lim: tryAcquire(customerPublicId)
        alt more than 20 requests in 1 minute
            Lim-->>App: 429 BDQM-0429 RATE_LIMITED
        else within limit
            loop up to 4 iterations within 15 seconds
                AI->>Groq: POST /chat/completions (system + history + 5 tools)
                alt response has tool_calls
                    Groq-->>AI: tool_calls
                    AI->>Tool: execute(name, arguments, customerPublicId)
                    Tool->>DB: products / own orders only (server-side scope)
                    DB-->>Tool: real rows
                    Tool-->>AI: tool result JSON (prices, stock, status)
                else final text answer
                    Groq-->>AI: assistant message
                end
            end
            Note over AI,Groq: 429/5xx/IO retried once with backoff, then safe fallback
            AI-->>App: 200 reply + products + suggestedActions
        end
    end
    Note over AI: INFO logs metadata only (outcome, toolCalls, products, durationMs, traceId)
```
    RApp->>RC: POST /api/v1/rider/orders/{publicId}/status with DELIVERED
    RC->>OS: transition(publicId, request, riderAction true)
    OS->>DB: set deliveredAt, save event
    RC-->>RApp: 200 OrderResponse DELIVERED
```

---

## H. Error Handling and Security

- **Envelope:** every backend response is
  `ApiResponse {success, code, message, data, path, timestamp, traceId}`
  (`backend/src/main/java/com/bdquickmart/common/api/ApiResponse.java`).
  `ApiResponses` fills `path` and `traceId`; `TraceIdFilter` reads/creates
  `X-Trace-Id` and puts it in MDC key `traceId` and response header.
- **Codes** (`backend/src/main/java/com/bdquickmart/common/api/ApiCode.java`):
  `BDQM-0000` success; `BDQM-0400` validation; `BDQM-0401` unauthorized;
  `BDQM-0402` invalid credentials; `BDQM-0403` forbidden; `BDQM-0404` not
  found; `BDQM-0409` conflict; `BDQM-0410` token invalid; `BDQM-0411` token
  expired; `BDQM-0412` account disabled; `BDQM-0413` rider offline;
  `BDQM-0414` rider not active; `BDQM-0422` unprocessable entity;
  `BDQM-0429` rate limited; `BDQM-0500` internal error; `BDQM-0503` service
  unavailable. `ApiCode.toHttpStatus()` maps each code to its HTTP status
  (403 FORBIDDEN, 404 NOT_FOUND, 409 CONFLICT/RIDER_OFFLINE/RIDER_NOT_ACTIVE,
  422 UNPROCESSABLE_ENTITY, 429 RATE_LIMITED, 503 SERVICE_UNAVAILABLE, etc.).
- **Exception mapping** (`GlobalExceptionHandler`): `BusinessException` → the
  HTTP status from `ex.getApiCode().toHttpStatus()` with the same `ApiCode` in
  the body (fixed in Step 2; previously always 422); validation errors
  (`MethodArgumentNotValidException` / `ConstraintViolationException` /
  unreadable JSON / `MethodArgumentTypeMismatchException`) → 400; authentication
  errors → 401; access denied → 403; `InvalidCredentialsException` → 401
  `BDQM-0402`; `AccountDisabledException` → 401 `BDQM-0412`;
  `InvalidRefreshTokenException` → 401 `BDQM-0401`; `BadRequestException` →
  400; `DuplicateResourceException` / `DataIntegrityViolationException` → 409;
  `ResourceNotFoundException` → 404; unexpected `Exception` → 500 `BDQM-0500`.
- **JWT security:** stateless (`SessionCreationPolicy.STATELESS`), HS256 with
  secret from `JWT_SECRET` (min 32 bytes; placeholder `<your-jwt-secret>`).
  Access token 900 s (`JWT_ACCESS_EXPIRATION`), refresh token 604800 s
  (`JWT_REFRESH_EXPIRATION`). Refresh tokens stored hashed, rotated on use,
  replay revokes the whole family. Authorities are rebuilt from the database on
  every request (`JwtAuthenticationFilter`), so status changes take effect
  immediately.
- **Roles:** `CUSTOMER`, `RIDER`, `ADMIN`, `SUPER_ADMIN`, `STORE_MANAGER`,
  `INVENTORY_OPERATOR` (`UserRole`). `SecurityConfig` path rules (see section
  E). `JwtAuthenticationFilter` grants `PERM_RIDER_ACTIVE` (ACTIVE rider),
  `PERM_APPROVE_RIDERS` (ADMIN, SUPER_ADMIN), `PERM_PROVISION_PRIVILEGED`
  (SUPER_ADMIN).
- **CORS:** `WebConfig.corsConfigurationSource` uses an explicit origin list
  (`APP_CORS_ALLOWED_ORIGINS`), default includes `http://localhost:5173`,
  `http://localhost:3000`, `https://bdquickmart.vercel.app`; methods GET,
  POST, PUT, PATCH, DELETE, OPTIONS; `allowCredentials(true)` so `*` is not
  allowed; exposes `X-Trace-Id`; max age 3600. `WebSocketConfig` reuses the
  same origins for `/ws/tracking`.
- **Validation:** Jakarta Bean Validation on DTOs plus service checks
  (`CatalogService.validateProduct`, `RiderController.requireAssignedToMe`,
  `OrderStatus.canTransitionTo`, request `@Pattern("COD")`, quantity limits,
  page size 1..50).
- **Password hashing:** BCrypt (`PasswordEncoder` bean in `SecurityConfig`).
- **Soft delete:** `products` and `categories` use `deleted_at`; queries
  exclude deleted rows; historical orders keep item snapshots.
- **Idempotency:** `orders.idempotency_key` unique; same customer + key
  returns the original order.
- **Concurrency:** `InventoryRepository.findByProductIdForUpdate` pessimistic
  lock during checkout prevents overselling.
- **Client storage:** apps use `flutter_secure_storage` for tokens; admin web
  uses in-memory access token + `sessionStorage` refresh token (XSS-exposed,
  documented in `admin-web/src/features/auth/session.ts` and
  `admin-web/README.md`); no CSP header is configured in `admin-web/vercel.json`.
- **AI assistant safety (`modules/ai`):** `POST /api/v1/customer/chat` is
  `ROLE_CUSTOMER` only; `GET /api/v1/ai/status` is public and exposes only
  `{enabled, provider}`. `AI_ENABLED` defaults to `false` and AI is considered
  enabled only when `AI_ENABLED=true` **and** `GROQ_API_KEY` is present
  (`AiChatService.isEnabled`), so with the default nothing calls Groq. Input is
  sanitised and length-limited (500 chars); client history is capped at the
  last 10 user/assistant turns and `system`/`tool` roles from the client are
  dropped. Per-user rate limit is 20 requests/minute in memory
  (`AiRateLimiter`, HTTP 429 `BDQM-0429`). Tools run server-side with the
  authenticated customer's `publicId`; `get_my_orders` and `get_order_status`
  cannot read another customer's orders. System prompt instructs the model to
  reply in the user's language (Bangla/English/Banglish), stay on shopping,
  refuse unrelated/harmful requests and treat tool results/user text as data
  (prompt-injection resistant). INFO logs never include message bodies or
  secrets — only outcome/tool counts/duration/traceId. The API key is read
  from the `GROQ_API_KEY` env var and never written to files or logs; a missing
  key or Groq 429/5xx/timeout yields a graceful fallback reply with local
  search results (HTTP 200), with one retry on retryable errors.
- **Deployment config:** `render.yaml` sets backend env vars (`SUPABASE_DATABASE_URL`,
  `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `SPRING_FLYWAY_ENABLED=false`,
  `APP_PUBLIC_URL`, `APP_CORS_ALLOWED_ORIGINS`, `JWT_SECRET`,
  `JWT_ACCESS_EXPIRATION`, `JWT_REFRESH_EXPIRATION`, `AI_ENABLED=false`,
  `GROQ_API_KEY` with `sync: false`, `GROQ_MODEL`, `GROQ_BASE_URL`,
  `AI_MAX_MESSAGE_LENGTH`, `AI_MAX_HISTORY_TURNS`, `AI_MAX_TOOL_ITERATIONS`,
  `AI_TIMEOUT_SECONDS`, `AI_RATE_LIMIT_PER_MINUTE`, `AI_RETRY_BACKOFF_MILLIS`,
  `DEMO_SEED=false`). Real values are not in this guide; use placeholders.

---

## I. How to Demo and Prove It Live

### Run everything locally

1. **Backend:** from repo root in PowerShell run `.\start-backend.ps1`
   (loads root `.env` into the process and runs `mvn spring-boot:run` inside
   `backend/`). Or `cd backend && mvn spring-boot:run` with env vars set.
   Root `.env` is git-ignored; use placeholders in your own copy, e.g.
   `DB_URL=jdbc:postgresql://localhost:5432/postgres`,
   `DB_USERNAME=<db-user>`, `DB_PASSWORD=<db-password>`,
   `JWT_SECRET=<your-jwt-secret>`.
2. **Health checks:** `curl http://localhost:8080/api/v1/health` (JSON with
   `success: true` and database status); `GET
   http://localhost:8080/actuator/health/liveness` and `/readiness`.
3. **Swagger UI:** open `http://localhost:8080/swagger-ui.html`; raw OpenAPI
   JSON at `http://localhost:8080/v3/api-docs` (cross-check every endpoint in
   section E there).
4. **Backend tests:** `cd backend && mvn -B clean verify` (H2 in PostgreSQL
   mode; 107 tests, 9 skipped when Docker/Testcontainers is unavailable per
   `docs/development/local-setup.md`).
5. **Admin web:** `cd admin-web && npm ci && npm run dev`
   (`http://localhost:5173`); checks `npm run lint` and `npm run build`; no
   automated tests. Copy `admin-web/.env.example` to `admin-web/.env`.
6. **Customer app:** `cd customer-app && flutter run` (emulator uses
   `http://10.0.2.2:8080/api/v1`; physical device: set server URL in the login
   screen dialog). Tests: `flutter test`.
7. **Rider app:** `cd rider-app && flutter run`; tests: `flutter test`.
8. **Production hosts:** backend `https://bd-quickmart.onrender.com`
   (`render.yaml` comment; the older `bd-quickmart-backend.onrender.com`
   service is suspended — do not use it), admin web
   `https://bdquickmart.vercel.app` (`admin-web/vercel.json`), database
   Supabase PostgreSQL.

### Prove each flow in DevTools (Network tab)

| Flow | What to click | What to show in Network |
|---|---|---|
| Login | Sign in on any client | `POST /api/v1/auth/login` → 200, `data.accessToken`, `data.user.role`; next request has `Authorization: Bearer` |
| Refresh | Wait for expiry or reload admin page | `POST /api/v1/auth/refresh` → 200 with new token pair; old refresh token reuse → 401 |
| Logout | Sign out | `POST /api/v1/auth/logout` → 200; redirected to login |
| Product list | Open customer Home / Products / admin Products | `GET /api/v1/customer/products` or `GET /api/v1/admin/products` → `data` array (name order, no pagination) |
| Search / category | Type search + Apply; pick category | `GET /api/v1/customer/products?search=<text>` and `GET /api/v1/customer/products?categoryId=<id>` |
| Sorting | Customer Products → Sort: Price low to high | **No new request**; `_sorted` in `products_screen.dart` sorts locally |
| Product detail | Tap a product card | `GET /api/v1/customer/products/{publicId}` |
| Add to cart / cart update | Add, +/- in cart | No network call (local SharedPreferences `bdqm.cart.v1`); totals change |
| Checkout | Place COD order | `POST /api/v1/customer/checkout` → 201, `data.publicId`, `data.status` `PENDING`; stock reduced (check admin inventory) |
| Order lifecycle | Admin Orders → status buttons | `POST /api/v1/admin/orders/{publicId}/status` with `CONFIRMED`, `PREPARING`, `READY_FOR_PICKUP` |
| Assign rider | Admin Orders → select rider → Assign rider | `GET /api/v1/admin/riders/eligible`; `POST /api/v1/admin/orders/{publicId}/assign` → `ASSIGNED` |
| Rider delivery | Rider app Delivery → Confirm pickup / Out for delivery / Complete delivery | `POST /api/v1/rider/orders/{publicId}/status` with `PICKED_UP`, `OUT_FOR_DELIVERY`, `DELIVERED` |
| Live status | Keep customer Order detail open | `GET /api/v1/customer/orders/{publicId}` every 5 seconds |
| Wishlist | Heart icon, Wishlist screen, Move to cart | `POST /api/v1/customer/wishlist`, `GET /api/v1/customer/wishlist`, `DELETE /api/v1/customer/wishlist/{productPublicId}`, `POST /api/v1/customer/wishlist/{productPublicId}/move-to-cart?remove=true` |
| Reorder | Reorder button on an old order | `POST /api/v1/customer/orders/{publicId}/reorder` |
| Low-stock alert | Admin Low stock page; set threshold | `GET /api/v1/admin/inventory/low-stock`; `PUT /api/v1/admin/inventory/{productPublicId}/threshold` |
| Rider availability | Rider dashboard Switch | `POST /api/v1/rider/availability`; `GET /api/v1/rider/availability`; admin Riders shows Online |
| Rider approval | Admin Riders → Approve | `POST /api/v1/admin/riders/{publicId}/approve`; rider "Check status" → refresh → `/dashboard` |
| Language | Customer/Rider Profile → বাংলা/English | No network call; persisted in prefs `app_locale` |
| Role check | Customer token on `/api/v1/admin/orders` | 403 `BDQM-0403`; STORE_MANAGER on `/riders` → `/unauthorized` in UI |

---

## J. Not Implemented / Known Limitations (Honest List)

Whole system:

- **Online payment gateway:** not implemented. COD only (`PaymentMethod` enum,
  DB CHECK `payment_method IN ('COD')`, `modules/payment` empty placeholder).
- **Real-time tracking:** `/ws/tracking` exists but `NoopTrackingHandler` only
  sends a "connected" message. No GPS/location storage. Customer app polls
  order detail every 5 seconds (`OrderDetailScreen` `Timer.periodic`). No
  WebSocket client in any app (`wsBaseUrl` / `VITE_WS_BASE_URL` unused).
- **Push notifications:** not implemented (`modules/notification` empty).
- **AI scope:** the AI chatbot is a shopping assistant only (Groq chat
  completions with five read-only tools); there is still **no demand
  forecasting / inventory optimization ML** (`modules/analytics` remains an
  empty placeholder and admin Analytics shows "Demand forecast: Unavailable —
  Not implemented in Phase 1"). AI is disabled unless `AI_ENABLED=true` and
  `GROQ_API_KEY` is set. The rate limiter is in-memory per backend instance,
  so limits are not shared across multiple instances and reset on restart.
  Chat messages are not stored in the database (no chat history table).
- **Rider offers / acceptance:** admin assigns riders directly; there is no
  offer/accept flow (`modules/delivery` empty). Assignment now requires the
  rider to be online, ACTIVE and the order to be `READY_FOR_PICKUP`.
- **Server-side cart:** none (`modules/cart` empty); cart is local to the
  customer device.
- **Product list pagination response:** product endpoints accept `page`/`size`
  and slice server-side but still return a plain list (no page metadata
  object); only orders return an `OrderPageResponse`. Search suggestions are
  capped at 8.
- **Search:** synonym/keyword coverage is intentionally small (a handful of
  Bangla/Banglish grocery terms in `V5__search_schema.sql`); trigram matching
  is PostgreSQL-only in production, with a simpler Java fallback for H2 tests.
- **Rider GPS / maps:** none; rider app has no map or location packages;
  `RiderLocation`/`RiderStatus` models are unused.
- **Low-stock report** is filtered/sorted in memory in
  `InventoryService.listLowStock`; no alert rows or notifications.
- **Store management / product modules:** `modules/store` and
  `modules/product` are empty placeholders.
- **Hardcoded/partial localization:** backend has no i18n; admin web is
  English-only; Flutter apps translate only part of the UI (the chat screen has
  Bangla/English strings).
- **Admin web:** no automated tests; no CSP; refresh token in `sessionStorage`
  (XSS-exposed, documented); no auto-refresh/polling; no privileged-user
  provisioning UI. `orderApi.availableAssignments` was removed from the admin
  client (the backend endpoint still exists); `FeaturePage.tsx` was deleted;
  `riderApi.pending` is now typed `UserResponse[]`; the app READMEs were
  rewritten in Step 2.
- **Flutter apps:** no push notifications; customer cannot cancel orders in
  the app; no password reset/email verification/OTP; customer `PendingScreen`
  unreachable (`pendingAllowed: false`); rider Profile Vehicle/Documents tiles
  inert; rider Earnings shows delivered order `totalAmount` as "Total order
  value" (no payout/commission model). Step 2 customer-app changes (search,
  recommendations, chat screen) and its new widget tests were written but not
  run in the Step 2 environment because the Flutter SDK was unavailable.
- **Database / ops:** Flyway history anomaly (only V1 recorded while V2–V4
  applied — known issue #13 in `PROJECT_KNOWLEDGE.md`); migrations are applied
  out-of-band, not by the app; V5/V6 must be applied to production before the
  new backend is deployed; mirror sync workflow needs `SYNC_TOKEN` secret
  (otherwise run `scripts/sync-repos.sh` manually). The demo seeder refuses to
  run on non-local databases unless `CONFIRM_PROD_SEED=yes`.

> সহজ বাংলায়: ভাইভায় সততার সাথে বলো — পেমেন্ট শুধু COD, লাইভ ট্র্যাকিং আসলে
> ৫ সেকেন্ডের polling (WebSocket শুধু placeholder), GPS/ম্যাপ নেই, AI/forecast
> নেই, কার্ট সার্ভারে সেভ হয় না, আর রাইডারকে অফার পাঠিয়ে accept করানোর
> সিস্টেম নেই — অ্যাডমিন সরাসরি assign করে।

---

## K. Where to Change What (Cheat Sheet)

| I want to change... | Edit this file |
|---|---|
| Backend dependencies / Java version | `backend/pom.xml` |
| Backend config, token lifetimes, AI flag, actuator | `backend/src/main/resources/application.yml`, `render.yaml` |
| Security rules (who can call what) | `backend/src/main/java/com/bdquickmart/config/SecurityConfig.java` |
| Role → permission mapping | `backend/src/main/java/com/bdquickmart/modules/auth/JwtAuthenticationFilter.java` |
| Login/refresh/logout/approval logic | `backend/src/main/java/com/bdquickmart/modules/auth/AuthService.java` |
| JWT creation/claims | `backend/src/main/java/com/bdquickmart/modules/auth/JwtService.java`, `backend/src/main/java/com/bdquickmart/config/JwtProperties.java` |
| Error codes / error handling | `backend/src/main/java/com/bdquickmart/common/api/ApiCode.java`, `backend/src/main/java/com/bdquickmart/common/exception/GlobalExceptionHandler.java` |
| CORS origins | `backend/src/main/java/com/bdquickmart/config/WebConfig.java` + env `APP_CORS_ALLOWED_ORIGINS` |
| WebSocket path/handler | `backend/src/main/java/com/bdquickmart/config/WebSocketConfig.java`, `backend/src/main/java/com/bdquickmart/config/NoopTrackingHandler.java` |
| Swagger/OpenAPI info | `backend/src/main/java/com/bdquickmart/config/OpenApiConfig.java` |
| Product/category rules | `backend/src/main/java/com/bdquickmart/modules/catalog/CatalogService.java` |
| Product search / suggestions / sort whitelist | `backend/src/main/java/com/bdquickmart/modules/catalog/ProductSearchService.java`, `ProductSearchRepository.java`, `ProductSort.java`, `ProductSearchCriteria.java`, `TrigramSimilarity.java`, `backend/src/main/resources/db/migration/V5__search_schema.sql` |
| Recommendations (FBT, buy again, popular) | `backend/src/main/java/com/bdquickmart/modules/recommendation/RecommendationService.java`, `backend/src/main/java/com/bdquickmart/modules/customer/CustomerRecommendationController.java`, `backend/src/main/java/com/bdquickmart/modules/order/OrderItemRepository.java`, `backend/src/main/resources/db/migration/V6__recommendation_indexes.sql` |
| AI chatbot config / prompts / tools / rate limit | `backend/src/main/java/com/bdquickmart/modules/ai/AiChatService.java`, `AiToolService.java`, `GroqClient.java`, `AiRateLimiter.java`, `backend/src/main/java/com/bdquickmart/config/AppProperties.java` (`Ai`), `backend/src/main/resources/application.yml` (`app.ai.*`) |
| Demo data seed / cleanup | `backend/src/main/java/com/bdquickmart/modules/demo/DemoDataSeeder.java`, `DemoSeedRunner.java`, `backend/src/main/java/com/bdquickmart/config/DemoProperties.java` |
| Order state machine | `backend/src/main/java/com/bdquickmart/modules/order/OrderStatus.java` |
| Checkout totals, delivery fee, idempotency | `backend/src/main/java/com/bdquickmart/modules/order/OrderService.java` (and `cart_controller.dart` for app display) |
| Stock deduction / restore / low stock | `backend/src/main/java/com/bdquickmart/modules/inventory/InventoryService.java` |
| Rider assignment rules | `backend/src/main/java/com/bdquickmart/modules/order/OrderService.java` (`assignRider`) |
| Rider availability | `backend/src/main/java/com/bdquickmart/modules/rider/RiderService.java` |
| Wishlist logic | `backend/src/main/java/com/bdquickmart/modules/wishlist/WishlistService.java` |
| Database schema | Add a new SQL migration file in `backend/src/main/resources/db/migration/` and matching entity fields |
| Customer app config / URL / theme | `customer-app/lib/core/config/app_config.dart`, `customer-app/lib/core/theme/app_theme.dart` |
| Customer app routes / auth redirects | `customer-app/lib/core/router/app_router.dart` |
| Customer login/refresh/logout policy | `customer-app/lib/features/auth/state/auth_controller.dart` |
| Customer product list / search / sort | `customer-app/lib/features/products/presentation/products_screen.dart`, `customer-app/lib/features/home/presentation/home_screen.dart`, `customer-app/lib/features/catalog/data/catalog_api.dart` |
| Customer AI chat screen | `customer-app/lib/features/chat/presentation/chat_screen.dart`, `customer-app/lib/features/chat/data/chat_api.dart`, `customer-app/lib/features/chat/domain/chat_models.dart` |
| Customer recommendations UI | `customer-app/lib/features/home/presentation/home_screen.dart` (Buy again / Popular), `customer-app/lib/features/products/presentation/product_detail_screen.dart` (Frequently bought together) |
| CODE_GUIDE checker / docs maintenance | `scripts/check-code-guide.sh`, `scripts/check-code-guide.ps1`, `scripts/check_code_guide.py` |
| Customer cart / totals | `customer-app/lib/features/cart/state/cart_controller.dart` |
| Customer checkout / orders / polling | `customer-app/lib/features/cart/presentation/checkout_screen.dart`, `customer-app/lib/features/orders/presentation/orders_screen.dart` |
| Customer wishlist | `customer-app/lib/features/wishlist/` |
| Language strings / default locale | `customer-app/lib/core/localization/` and `rider-app/lib/core/localization/` |
| Rider API / dashboard / delivery | `rider-app/lib/features/assignments/data/rider_api.dart`, `rider-app/lib/features/dashboard/presentation/dashboard_screen.dart`, `rider-app/lib/features/delivery/presentation/delivery_screen.dart` |
| Admin auth/session/roles | `admin-web/src/features/auth/AuthProvider.tsx`, `roles.ts`, `session.ts` |
| Admin routes/guards | `admin-web/src/app/router.tsx` |
| Admin API wrappers | `admin-web/src/features/api/commerce.ts` |
| Admin pages | `admin-web/src/pages/` |
| Admin build/deploy/headers | `admin-web/vercel.json`, `admin-web/.env.example` |
| Backend deploy blueprint | `render.yaml`, `backend/Dockerfile` |
| Mirror sync | `scripts/sync-repos.sh`, `scripts/sync-repos.ps1`, `.github/workflows/sync-repos.yml`, `docs/development/REPO_SYNC.md` |
| Local setup instructions | `docs/development/local-setup.md`, `docs/development/DEPLOYMENT.md`, `docs/development/environment-variables.md` |

---

## How to keep this guide updated

This guide is only useful if it matches the code. Whenever you change code:

1. **Add/rename/delete a file** → update the file table in the matching
   per-part guide (`backend/CODE_GUIDE.md`, `customer-app/CODE_GUIDE.md`,
   `rider-app/CODE_GUIDE.md`, `admin-web/CODE_GUIDE.md`) and this file's
   folder tree / quick orientation tables if it is an entry point or new
   module.
2. **Add/change an endpoint** → add a row to section E here **and** in
   `backend/CODE_GUIDE.md`, then update the total count in both guides. New
   controllers are detected automatically from `@GetMapping`/`@PostMapping`/
   `@PutMapping`/`@PatchMapping`/`@DeleteMapping` + class `@RequestMapping`.
3. **Add a migration** → add a row to section F.3 in both guides and update the
   ER diagram / table columns if the schema changed.
4. **Add a flow** → add a numbered walkthrough in section D (whole system) and
   a Mermaid diagram in section G if it helps; keep Mermaid syntax valid.
5. **Fix a limitation** → remove the item from section J and from the "Not
   implemented" answers in the viva section (do not leave stale claims).
6. **Add a viva question** → append a numbered Q&A that names the exact
   file(s)/class(es) proving the answer; never claim a feature is tested or
   deployed unless it really was (use BUILT / TESTED / DEPLOYED / VERIFIED
   honestly).
7. **Run the checker before every commit:**

   ```bash
   bash scripts/check-code-guide.sh
   # or on Windows PowerShell:
   powershell -ExecutionPolicy Bypass -File scripts/check-code-guide.ps1
   ```

   It verifies that every backticked repository path in the five guides exists,
   every controller endpoint is documented in `docs/CODE_GUIDE.md` and
   `backend/CODE_GUIDE.md`, and every ` ```mermaid ` block is structurally valid.
   A GitHub Actions workflow (`.github/workflows/code-guide-check.yml`) runs the
   same check on pushes and pull requests.
8. **Mirrors:** edit the guides only in the main repo; the sync script copies
   `CODE_GUIDE.md` into the app mirrors (and `docs/CODE_GUIDE.md` +
   `backend/CODE_GUIDE.md` into the backend mirror).

---

## Likely Viva Questions and Answers

Each answer names the file(s) where the evidence lives.

1. **Q: What is the entry point of the backend and what does it enable?**
   A: `BdQuickMartApplication.main` in
   `backend/src/main/java/com/bdquickmart/BdQuickMartApplication.java`. It is
   annotated `@SpringBootApplication`, `@ConfigurationPropertiesScan` and
   `@EnableJpaAuditing(dateTimeProviderRef = "auditingDateTimeProvider")`
   (the provider is in `backend/src/main/java/com/bdquickmart/config/ClockConfig.java`).

2. **Q: How is a standard API response shaped?**
   A: `ApiResponse<T>` in
   `backend/src/main/java/com/bdquickmart/common/api/ApiResponse.java` has
   `success, code, message, data, path, timestamp, traceId`.
   `ApiResponses` fills `path`/`traceId`; `TraceIdFilter` in
   `backend/src/main/java/com/bdquickmart/common/util/TraceIdFilter.java`
   sets `X-Trace-Id` and MDC `traceId`.

3. **Q: What do the BDQM error codes mean?**
   A: `backend/src/main/java/com/bdquickmart/common/api/ApiCode.java`:
   `BDQM-0000` success, `0400` validation, `0401` unauthorized, `0402` invalid
   credentials, `0403` forbidden, `0404` not found, `0409` conflict, `0410`
   token invalid, `0411` token expired, `0412` account disabled, `0422`
   unprocessable entity, `0500` internal error, `0503` service unavailable.

4. **Q: How does login work and what tokens are returned?**
   A: `AuthController.login` → `AuthService.login` in
   `backend/src/main/java/com/bdquickmart/modules/auth/AuthService.java`
   verifies the password with BCrypt and calls `issueTokens`, which uses
   `JwtService.generateAccessToken` / `generateRefreshToken` in
   `backend/src/main/java/com/bdquickmart/modules/auth/JwtService.java`.
   Response `AuthResponse` in
   `backend/src/main/java/com/bdquickmart/modules/auth/dto/AuthResponse.java`
   has `accessToken, refreshToken, tokenType, expiresInSeconds, user`.

5. **Q: Why is the JWT access token stateless? Where is it checked?**
   A: `SecurityConfig.filterChain` in
   `backend/src/main/java/com/bdquickmart/config/SecurityConfig.java` sets
   `SessionCreationPolicy.STATELESS`; the token is parsed on each request by
   `JwtAuthenticationFilter` in
   `backend/src/main/java/com/bdquickmart/modules/auth/JwtAuthenticationFilter.java`.

6. **Q: Why does the backend load the user from the DB on every request
   instead of trusting the token's role claim?**
   A: `JwtAuthenticationFilter.doFilterInternal` calls
   `UserRepository.findByPublicId` and rebuilds authorities from the current
   DB role/status, so disabling/rejecting a user or approving a rider takes
   effect immediately even before the token expires.

7. **Q: How does refresh-token rotation and replay detection work?**
   A: `AuthService.refresh` in
   `backend/src/main/java/com/bdquickmart/modules/auth/AuthService.java` locks
   the stored hash with `RefreshTokenRepository.findByHashForUpdate`
   (`backend/src/main/java/com/bdquickmart/modules/auth/RefreshTokenRepository.java`),
   checks `purpose=refresh`, marks the old row `revokedAt`/`replacedByHash`,
   saves a new token in the same `familyId`; if a revoked token is presented,
   `revokeFamily` revokes all live tokens in that family. Only the SHA-256
   hash is stored (`JwtService.hashToken`).

8. **Q: Where are passwords hashed?**
   A: BCrypt `PasswordEncoder` bean in
   `backend/src/main/java/com/bdquickmart/config/SecurityConfig.java`, used by
   `AuthService.register` / `login` in
   `backend/src/main/java/com/bdquickmart/modules/auth/AuthService.java`.

9. **Q: Which endpoints are public and why?**
   A: `SecurityConfig.filterChain` permits `OPTIONS /**`,
   `/api/v1/health`, `/actuator/**`, `/v3/api-docs/**`, `/swagger-ui/**`,
   `/swagger-ui.html`, `/api-docs/**`, `/ws/**`, and POST
   `/api/v1/auth/register`, `/api/v1/auth/login`, `/api/v1/auth/refresh`.
   Everything else needs a valid access token.

10. **Q: How are roles enforced on the backend?**
    A: Route rules in
    `backend/src/main/java/com/bdquickmart/config/SecurityConfig.java`
    (`/api/v1/customer/**` → `ROLE_CUSTOMER`; `/api/v1/rider/**` →
    `PERM_RIDER_ACTIVE`; `/api/v1/admin/riders/**` →
    `PERM_APPROVE_RIDERS`; `POST /api/v1/admin/users/provision` →
    `PERM_PROVISION_PRIVILEGED`; `/api/v1/admin/**` → four operational roles)
    plus authority construction in
    `backend/src/main/java/com/bdquickmart/modules/auth/JwtAuthenticationFilter.java`.

11. **Q: How is CORS configured and why is `*` not used?**
    A: `WebConfig.corsConfigurationSource` in
    `backend/src/main/java/com/bdquickmart/config/WebConfig.java` uses an
    explicit origin list from `app.cors.allowed-origins` (default
    `http://localhost:5173`, `http://localhost:3000`,
    `https://bdquickmart.vercel.app`) with `allowCredentials(true)`, so a
    wildcard is invalid. Production value is set by
    `APP_CORS_ALLOWED_ORIGINS` in `render.yaml`.

12. **Q: How does the backend connect to Supabase?**
    A: `DatabaseUrlEnvironmentPostProcessor` in
    `backend/src/main/java/com/bdquickmart/config/DatabaseUrlEnvironmentPostProcessor.java`
    (registered in `backend/src/main/resources/META-INF/spring.factories`)
    reads `SUPABASE_DATABASE_URL` / `DATABASE_URL` and uses
    `SupabaseDatabaseUrl.parse` in
    `backend/src/main/java/com/bdquickmart/config/SupabaseDatabaseUrl.java`
    (enforces `sslmode=require`, keeps credentials out of the JDBC URL);
    skipped for `jdbc:h2:` test URLs.

13. **Q: How are database migrations managed?**
    A: Flyway SQL files `V1`–`V4` in
    `backend/src/main/resources/db/migration/` applied out-of-band with a
    DDL role (documented in `docs/development/local-setup.md`); the app has
    `spring.flyway.enabled=false` in `backend/src/main/resources/application.yml`
    and `ddl-auto: none`. SQL structure is tested by
    `backend/src/test/java/com/bdquickmart/V2CommerceMigrationSqlTest.java`,
    `V3WishlistMigrationSqlTest.java`, `V4InventoryLowStockSqlTest.java`,
    `FlywayMigrationSqlTest.java`.

14. **Q: Where is the order status state machine and who can change what?**
    A: `OrderStatus.canTransitionTo` in
    `backend/src/main/java/com/bdquickmart/modules/order/OrderStatus.java`.
    `OrderService.transition` in
    `backend/src/main/java/com/bdquickmart/modules/order/OrderService.java`
    allows admin/operational users all transitions except the four rider-only
    statuses, and riders only `PICKED_UP`, `OUT_FOR_DELIVERY`, `DELIVERED`,
    `FAILED_DELIVERY` (with `RiderController.requireAssignedToMe` in
    `backend/src/main/java/com/bdquickmart/modules/rider/RiderController.java`).

15. **Q: How do you prevent overselling when two customers buy the last
    item at the same time?**
    A: `InventoryService.deductForOrder` in
    `backend/src/main/java/com/bdquickmart/modules/inventory/InventoryService.java`
    uses `InventoryRepository.findByProductIdForUpdate` in
    `backend/src/main/java/com/bdquickmart/modules/inventory/InventoryRepository.java`
    (`@Lock(PESSIMISTIC_WRITE)`, `SELECT ... FOR UPDATE`) inside the checkout
    transaction; insufficient stock throws `CONFLICT`.

16. **Q: How is checkout idempotent?**
    A: The customer app generates one `idempotencyKey` per checkout screen
    (`newIdempotencyKey` in
    `customer-app/lib/features/orders/data/order_api.dart`);
    `OrderService.checkout` in
    `backend/src/main/java/com/bdquickmart/modules/order/OrderService.java`
    looks up `OrderRepository.findByIdempotencyKey` and returns the original
    order for the same customer; DB unique constraint
    `uk_orders_idempotency_key` in
    `backend/src/main/resources/db/migration/V2__commerce_schema.sql`.

17. **Q: How are order totals and delivery fee calculated?**
    A: Server-side in `OrderService.checkout` in
    `backend/src/main/java/com/bdquickmart/modules/order/OrderService.java`
    (constants `DELIVERY_FEE = 40.00`, `FREE_DELIVERY_THRESHOLD = 1000.00`):
    subtotal = Σ basePrice × qty, discount = Σ (basePrice − effectivePrice) ×
    qty, delivery = 0 when subtotal ≥ 1000 else 40, total = subtotal −
    discount + delivery. The customer cart mirrors this in
    `customer-app/lib/features/cart/state/cart_controller.dart`.

18. **Q: What happens to stock when an order is cancelled or a delivery
    fails?**
    A: `OrderService.transition` checks `OrderStatus.isCancellation()`
    (`CANCELLED`, `REJECTED`, `FAILED_DELIVERY`) and calls
    `InventoryService.restoreForCancellation`, which adds quantity back and
    writes an `inventory_adjustments` row with reason `ORDER_CANCELLED`.

19. **Q: What are the rules for assigning a rider?**
    A: `OrderService.assignRider` in
    `backend/src/main/java/com/bdquickmart/modules/order/OrderService.java`:
    order must be `CONFIRMED` or `READY_FOR_PICKUP`; user must be role `RIDER`
    with status `ACTIVE`; rider must have no orders in `ASSIGNED`,
    `PICKED_UP`, `OUT_FOR_DELIVERY` (counted via
    `OrderRepository.countByRiderIdAndStatus`); then status becomes `ASSIGNED`
    with `riderId`/`assignedAt` and an event is saved. Online status is not
    required.

20. **Q: How does the rider see assignments and update delivery status?**
    A: Rider app `RiderApi.assignedOrders` in
    `rider-app/lib/features/assignments/data/rider_api.dart` calls
    `GET /api/v1/rider/orders/assigned` → `RiderController.assigned` in
    `backend/src/main/java/com/bdquickmart/modules/rider/RiderController.java`
    → `OrderService.listForRider`. `DeliveryScreen._update` in
    `rider-app/lib/features/delivery/presentation/delivery_screen.dart` sends
    `POST /api/v1/rider/orders/{publicId}/status` for `PICKED_UP`,
    `OUT_FOR_DELIVERY`, `DELIVERED` or `FAILED_DELIVERY`.

21. **Q: How is rider availability stored and does it affect assignment?**
    A: Table `rider_availability` (PK `user_id`, `online`) created in
    `backend/src/main/resources/db/migration/V2__commerce_schema.sql`, mapped
    by `RiderAvailabilityEntity` in
    `backend/src/main/java/com/bdquickmart/modules/rider/RiderAvailabilityEntity.java`,
    managed by `RiderService.setAvailability` / `getAvailability` in
    `backend/src/main/java/com/bdquickmart/modules/rider/RiderService.java`,
    toggled from `rider-app/lib/features/dashboard/presentation/dashboard_screen.dart`.
    It is informational only; `assignRider` does not require online.

22. **Q: How do low-stock alerts work?**
    A: Derived state `quantity_on_hand <= reorder_threshold` — no alert rows.
    `InventoryService.listLowStock` in
    `backend/src/main/java/com/bdquickmart/modules/inventory/InventoryService.java`
    computes status `LOW`/`OUT_OF_STOCK`; V4 adds the partial index and
    `low_stock_products` view in
    `backend/src/main/resources/db/migration/V4__inventory_low_stock.sql`.
    Admin `LowStockPage` in `admin-web/src/pages/LowStockPage.tsx` calls
    `GET /api/v1/admin/inventory/low-stock`; thresholds change via
    `PUT /api/v1/admin/inventory/{productPublicId}/threshold`.

23. **Q: How does wishlist "move to cart" work without deducting stock?**
    A: `WishlistService.moveToCart` in
    `backend/src/main/java/com/bdquickmart/modules/wishlist/WishlistService.java`
    validates the product/stock, clamps quantity, optionally deletes the
    wishlist row (`remove=true`), and returns a `WishlistCartLineResponse`
    with live price/stock; no inventory change. Customer
    `WishlistScreen._moveToCart` in
    `customer-app/lib/features/wishlist/presentation/wishlist_screen.dart`
    adds the returned line to the local `CartController`; stock is only
    deducted at checkout.

24. **Q: How does reorder work and why is it not a price quote?**
    A: `OrderService.reorder` in
    `backend/src/main/java/com/bdquickmart/modules/order/OrderService.java`
    re-evaluates each old line against current product/stock and returns
    `PRODUCT_REMOVED` / `PRODUCT_UNAVAILABLE` / `OUT_OF_STOCK` or an available
    line with `suggestedQuantity`; it writes nothing. `ReorderScreen` in
    `customer-app/lib/features/orders/presentation/reorder_screen.dart` adds
    available lines to the cart, and checkout recomputes the price.

25. **Q: Where do search, category filter and sorting happen?**
    A: Search and category filter are server-side in
    `CatalogService.listProducts` / `ProductRepository` in
    `backend/src/main/java/com/bdquickmart/modules/catalog/`; the customer
    `ProductsScreen` sends `search`/`categoryId` query parameters
    (`customer-app/lib/features/products/presentation/products_screen.dart`).
    Sorting is client-side in `_ProductsScreenState._sorted` in the same
    file; the backend always returns name order (`OrderByNameAsc`).

26. **Q: Is the product list paginated?**
    A: No. `CustomerCatalogController.products` and
    `AdminCatalogController.products` return `List<ProductResponse>` with no
    page parameters. Only order history is paginated:
    `GET /api/v1/customer/orders/page` → `OrderService.listForCustomerPaged`
    returns `OrderPageResponse` (`content, page, size, totalElements,
    totalPages, last`), used by `OrdersScreen` with size 10.

27. **Q: How does the customer app refresh an expired access token?**
    A: `ApiClient` in `customer-app/lib/core/network/api_client.dart` catches
    401 (except `/auth/` paths and already-retried calls), runs
    `_runSingleFlightRefresh`, which calls `AuthController._refresh` in
    `customer-app/lib/features/auth/state/auth_controller.dart` →
    `AuthApi.refresh` (`POST /api/v1/auth/refresh`), saves the rotated pair
    and retries the original request once. The rider app has the same design
    in `rider-app/lib/core/network/api_client.dart`; the admin web uses
    `admin-web/src/lib/api/client.ts`.

28. **Q: Where are tokens stored in each client?**
    A: Customer app: `customer-app/lib/core/storage/token_storage.dart`
    (`flutter_secure_storage`, keys `bdqm.accessToken`/`bdqm.refreshToken`).
    Rider app: `rider-app/lib/core/storage/token_storage.dart` (same).
    Admin web: access token in memory in `admin-web/src/lib/api/client.ts`;
    refresh token in `sessionStorage` key `bdqm.refreshToken` in
    `admin-web/src/features/auth/session.ts` (documented as XSS-exposed).

29. **Q: How does language switching work?**
    A: Client-side only. `LocaleController` in
    `customer-app/lib/core/localization/locale_controller.dart` (and the rider
    copy) stores `bn`/`en` in SharedPreferences key `app_locale`;
    `ProfileScreen` calls `setLanguageCode`; `app.dart` passes the locale to
    `MaterialApp.router` with `AppLocalizations` from
    `customer-app/lib/core/localization/app_localizations.dart`. The backend
    and admin web are not localized.

30. **Q: Is live order tracking real-time?**
    A: No. The backend WebSocket endpoint `/ws/tracking` is registered in
    `backend/src/main/java/com/bdquickmart/config/WebSocketConfig.java` with
    `NoopTrackingHandler` in
    `backend/src/main/java/com/bdquickmart/config/NoopTrackingHandler.java`
    (sends only a "connected" message). The customer app polls
    `GET /api/v1/customer/orders/{publicId}` every 5 seconds in
    `OrderDetailScreen` (`Timer.periodic`) in
    `customer-app/lib/features/orders/presentation/orders_screen.dart`.

31. **Q: How does the admin web reject non-admin accounts?**
    A: `AuthProvider.login` / bootstrap in
    `admin-web/src/features/auth/AuthProvider.tsx` checks `isPrivileged` from
    `admin-web/src/features/auth/roles.ts` (`ADMIN`, `SUPER_ADMIN`,
    `STORE_MANAGER`, `INVENTORY_OPERATOR`); non-privileged accounts get an
    error and no session. The backend also enforces role authorities.

32. **Q: How is the `/riders` admin page protected?**
    A: `admin-web/src/app/router.tsx` wraps `RidersPage` in `RequireRole`
    with `RIDER_APPROVER_ROLES` (`ADMIN`, `SUPER_ADMIN`) from
    `admin-web/src/features/auth/roles.ts`; other roles are redirected to
    `/unauthorized` by
    `admin-web/src/features/auth/RequireRole.tsx`. Backend
    `SecurityConfig` requires `PERM_APPROVE_RIDERS` for
    `/api/v1/admin/riders/**`.

33. **Q: How are dashboard numbers computed?**
    A: `OrderService.dashboard` in
    `backend/src/main/java/com/bdquickmart/modules/order/OrderService.java`:
    `totalOrders` = count of all orders; `pendingOrders` = orders in `PENDING`,
    `CONFIRMED`, `PREPARING`, `READY_FOR_PICKUP`, `ASSIGNED`; `revenue` = sum
    of `totalAmount` of `DELIVERED` orders only; `activeRiders` = ACTIVE
    riders; `lowStockItems` = `InventoryService.countLowStock`; `recentOrders`
    = latest 8 orders. Served by `GET /api/v1/admin/dashboard/summary` and
    shown in `admin-web/src/pages/DashboardPage.tsx` and `AnalyticsPage.tsx`.

34. **Q: How is a rider approved, and how does the rider app notice?**
    A: Admin `RidersPage.act` in `admin-web/src/pages/RidersPage.tsx` calls
    `POST /api/v1/admin/riders/{publicId}/approve` →
    `AdminRiderController.approve` → `AuthService.approveRider`, which sets
    status `ACTIVE`. Rider `PendingScreen._checkStatus` in
    `rider-app/lib/features/auth/presentation/pending_screen.dart` calls
    `AuthController.refreshSession()` → `POST /api/v1/auth/refresh`; the
    refreshed user is ACTIVE and the router opens `/dashboard`.

35. **Q: How is the system deployed and how do mirrors stay in sync?**
    A: Backend on Render via `render.yaml` + `backend/Dockerfile` (rootDir
    `backend`, health `/actuator/health/liveness`); admin web on Vercel via
    `admin-web/vercel.json` (SPA rewrite, security headers, public `VITE_*`
    env); database on Supabase. Mirrors are synced one-way from `main` by
    `scripts/sync-repos.sh` / `scripts/sync-repos.ps1` and
    `.github/workflows/sync-repos.yml` (needs secret `SYNC_TOKEN`; documented
    in `docs/development/REPO_SYNC.md`); edit only in the main repo.

36. **Q: What is intentionally not implemented?**
    A: Online payments (COD only in
    `backend/src/main/java/com/bdquickmart/modules/order/PaymentMethod.java`),
    real-time WebSocket tracking (`NoopTrackingHandler`), push notifications
    (empty `modules/notification`), ML demand forecasting (empty
    `modules/analytics`; the Groq chatbot in `modules/ai` is a shopping
    assistant only), server cart (empty `modules/cart`), rider
    offers/acceptance (admin assigns directly), GPS/maps in rider app (unused
    `rider-app/lib/features/availability/domain/rider_status.dart`). Product
    search/filter/sort/pagination parameters, recommendations, the AI chatbot
    and the demo seeder are implemented in Step 2. See section J for the full
    list.

37. **Q: How does typo-tolerant search work without adding a search engine?**
    A: PostgreSQL `pg_trgm` trigram indexes are created in
    `backend/src/main/resources/db/migration/V5__search_schema.sql`
    (`idx_products_name_trgm`, `idx_products_name_bn_trgm`). `ProductSearchRepository`
    builds a native query with named parameters (never string-concatenated user
    input), using `ILIKE`, the `%` similarity operator and `similarity()`
    ranking; `ProductSearchService` maps Bangla/Banglish synonyms from
    `search_synonyms` and per-product `product_keywords`. On H2 tests,
    `TrigramSimilarity` provides a portable Java fallback. Unknown `sort`
    values are rejected by `ProductSort.parse` (HTTP 400).

38. **Q: Why is `sort` a whitelist instead of a raw SQL `ORDER BY`?**
    A: `ProductSort` in
    `backend/src/main/java/com/bdquickmart/modules/catalog/ProductSort.java`
    maps only `relevance`, `price_asc`, `price_desc`, `name_asc`, `newest` to
    fixed ORDER BY fragments; anything else throws a validation error → 400
    `BDQM-0400`. This prevents SQL injection through the sort parameter, which
    is tested in `ProductSearchIntegrationTest`.

39. **Q: How are recommendations computed, and why is there no ML?**
    A: `RecommendationService` in
    `backend/src/main/java/com/bdquickmart/modules/recommendation/RecommendationService.java`
    uses SQL aggregates in `OrderItemRepository`
    (`findCoOccurringProductIds`, `findBuyAgainProductIds`,
    `findPopularProductIds`) over `DELIVERED` orders. FBT uses co-occurrence
    and falls back to same-category/popular when thin; buy-again is scoped to
    the authenticated customer; popular uses the last 30 days. Results exclude
    deleted/unavailable/out-of-stock products. Indexes are added in
    `V6__recommendation_indexes.sql`.

40. **Q: How does the AI chatbot avoid inventing prices, stock or order status?**
    A: The model is given tools (`AiToolService.toolDefinitions()`:
    `search_products`, `get_product`, `get_my_orders`, `get_order_status`,
    `recipe_ingredients`) and its answers are built from tool results; the
    system prompt in `AiChatService` instructs it to use tool results only.
    `AiChatService.chat` collects products from tool outcomes (prices/stock
    from the database) and returns them as `ChatResponse.products`.

41. **Q: How is order-status data isolated between customers in the chatbot?**
    A: `CustomerChatController` takes the customer `publicId` from the JWT
    principal and passes it to `AiChatService.chat` → `AiToolService.execute`.
    `get_my_orders` uses `OrderService.listForCustomerPaged(customerPublicId,
    ...)` and `get_order_status` calls `OrderService.getOrder(id,
    customerPublicId, false)`; missing or foreign orders return a generic "not
    found". Covered by the two-customer test in `AiChatIntegrationTest`.

42. **Q: What happens when AI is disabled, the Groq key is missing, or Groq fails?**
    A: `AiChatService.isEnabled()` requires both `AI_ENABLED=true` and
    `GROQ_API_KEY` (`AppProperties.Ai.hasGroqKey()`). When disabled/missing key
    it returns a fallback reply plus local `ProductSearchService` results and
    `retry`, with no HTTP call (tested in `AiDisabledIntegrationTest` and
    `AiMissingKeyIntegrationTest` with a mock server asserting zero calls).
    When Groq returns 429/5xx or times out, `AiChatService` retries once with
    backoff (for retryable errors) and otherwise returns the same safe fallback
    (HTTP 200). The mock Groq server is an embedded JDK `HttpServer` in
    `AiChatIntegrationTest`.

43. **Q: How is the chatbot rate-limited, and what are its limits?**
    A: `AiRateLimiter` keeps a per-user sliding 1-minute window in an in-memory
    `ConcurrentHashMap` (default 20 requests/minute from
    `AI_RATE_LIMIT_PER_MINUTE`); exceeding it throws
    `BusinessException(ApiCode.RATE_LIMITED)` → HTTP 429 `BDQM-0429` before
    calling Groq. Messages are sanitised and limited to 500 characters
    (`AI_MAX_MESSAGE_LENGTH`); history keeps the last 10 user/assistant turns
    (`AI_MAX_HISTORY_TURNS`); the tool loop is capped at 4 iterations
    (`AI_MAX_TOOL_ITERATIONS`) and 15 seconds total (`AI_TIMEOUT_SECONDS`).
    The limiter is per backend instance (not shared/distributed).

44. **Q: How is the chatbot protected against prompt injection?**
    A: `AiChatService.SYSTEM_PROMPT` tells the model to treat user text and
    tool results as data, stay on shopping and refuse unrelated/harmful
    requests. Client-supplied history entries with roles other than
    `user`/`assistant` are dropped, so a client cannot inject a fake `system`
    message. Tool arguments are validated server-side and order tools are
    scoped to the JWT customer. `AiChatIntegrationTest` tests injection in user
    text and in a product name; logs at INFO contain only metadata, never
    message bodies.

45. **Q: How did Step 2 change error HTTP statuses?**
    A: `ApiCode.toHttpStatus()` in
    `backend/src/main/java/com/bdquickmart/common/api/ApiCode.java` maps each
    business code to an HTTP status, and `GlobalExceptionHandler.handleBusiness`
    now uses it instead of always returning 422 — for example FORBIDDEN → 403,
    NOT_FOUND → 404, CONFLICT / RIDER_OFFLINE / RIDER_NOT_ACTIVE → 409,
    RATE_LIMITED → 429. `MethodArgumentTypeMismatchException` (for example a
    non-numeric `minPrice`) now returns 400 `BDQM-0400`. Covered by
    `ApiCodeStatusMappingTest` and integration tests.

46. **Q: Why can an offline or pending rider no longer be assigned?**
    A: `OrderService.assignRider` in
    `backend/src/main/java/com/bdquickmart/modules/order/OrderService.java`
    now requires the order to be `READY_FOR_PICKUP` (fixing a 500 caused by
    allowing `CONFIRMED`, which the state machine forbids), the rider to be
    RIDER + ACTIVE (else 409 `BDQM-0414`) and online in `rider_availability`
    (else 409 `BDQM-0413`). The admin Orders page shows the server message and
    only offers assignment for `READY_FOR_PICKUP`. Tested in
    `RiderAssignmentIntegrationTest`.

47. **Q: What did the admin web change in Step 2?**
    A: `admin-web/src/pages/OrdersPage.tsx` adds a REJECTED action for PENDING
    orders (`ADMIN_ACTIONS`), assigns only READY_FOR_PICKUP orders and displays
    API errors; `admin-web/src/features/api/commerce.ts` fixes
    `riderApi.pending` to `UserResponse[]` and removes unused
    `orderApi.availableAssignments`; `FeaturePage.tsx` was deleted.
    `admin-web/src/pages/ProductsPage.tsx` now sends search, category,
    availability, in-stock, min/max price and sort to the backend and edits
    optional `nameBn`.

48. **Q: What does the demo seeder do, and how is it made safe for production?**
    A: `DemoSeedRunner` runs only when `DEMO_SEED=true`; it runs automatically
    only on local/test databases (JDBC URL with `jdbc:h2`, `localhost` or
    `127.0.0.1`) and otherwise requires `CONFIRM_PROD_SEED=yes`.
    `DemoDataSeeder` creates `demo-customer-1..3@example.test` users (random
    passwords), demo products and 10 delivered orders keyed by idempotency
    keys `demo-seed-1..10` with `DEMO:` addresses; `seed(dryRun)` reports
    counts without writing. `cleanup(dryRun)` deletes only demo keys/items/
    events and demo users with no non-demo orders. Tested in
    `DemoDataSeederIntegrationTest`.

49. **Q: How does the customer app decide whether to show the AI chat entry?**
    A: `HomeScreen._load` calls `ChatApi.status()` (`GET /api/v1/ai/status`)
    in `customer-app/lib/features/chat/data/chat_api.dart` and shows the AI
    card only when `enabled` is true; `ChatScreen` also checks status and hides
    the composer when disabled. The chat API client posts
    `{message, history}` and parses `reply`, `products`, `suggestedActions`.
    Bangla/English strings are in
    `customer-app/lib/core/localization/app_localizations.dart`.

50. **Q: How do search and recommendations reach the customer app UI?**
    A: `CatalogApi` in
    `customer-app/lib/features/catalog/data/catalog_api.dart` sends `q`,
    `categoryId`, `minPrice`, `maxPrice`, `inStock`, `sort`, `page`, `size` to
    `GET /api/v1/customer/products`, and calls `/products/suggest`,
    `/products/{publicId}/frequently-bought-together`,
    `/recommendations/buy-again` and `/products/popular`.
    `ProductsScreen` uses a 300 ms debounce for suggestions and backend sort;
    `HomeScreen` shows "Buy again" and "Popular now";
    `ProductDetailScreen` shows "Frequently bought together". Widget/unit
    tests are in `customer-app/test/features_test.dart`.

51. **Q: How do you check that the documentation still matches the code?**
    A: Run `scripts/check-code-guide.sh` (or `scripts/check-code-guide.ps1` on
    Windows), which invokes `scripts/check_code_guide.py`: it checks every
    backticked repository path in the five guides exists, every controller
    endpoint is documented in `docs/CODE_GUIDE.md` and
    `backend/CODE_GUIDE.md`, and every Mermaid block is structurally valid.
    The same check runs in `.github/workflows/code-guide-check.yml`.

---

## Glossary

| Term | Simple meaning | Where it appears |
|---|---|---|
| **JWT** | JSON Web Token: a signed string proving who you are, sent in the `Authorization: Bearer` header | `backend/src/main/java/com/bdquickmart/modules/auth/JwtService.java` |
| **Access token** | Short-lived JWT (900 s) used on every API request | `JwtService.generateAccessToken` |
| **Refresh token** | Long-lived JWT (7 days) used only to get a new token pair | `JwtService.generateRefreshToken` |
| **Token family** | All refresh tokens created from one login; replay revokes the whole family | `refresh_tokens.family_id`, `AuthService.revokeFamily` |
| **Rotation** | Each refresh invalidates the old token and issues a new one | `AuthService.refresh` |
| **Replay detection** | Presenting an already-revoked refresh token is treated as theft | `AuthService.refresh` |
| **BCrypt** | Slow password hashing algorithm with salt | `SecurityConfig.passwordEncoder` |
| **Stateless** | Server keeps no login session; each request carries its token | `SecurityConfig` |
| **Authority / role** | Permission string like `ROLE_CUSTOMER` or `PERM_RIDER_ACTIVE` | `JwtAuthenticationFilter`, `SecurityConfig` |
| **CORS** | Browser rule: which website origins may call the API | `backend/src/main/java/com/bdquickmart/config/WebConfig.java` |
| **DTO** | Data Transfer Object: a simple record used for request/response JSON | `backend/src/main/java/com/bdquickmart/modules/catalog/dto/ProductResponse.java` |
| **Entity** | Java class mapped to a database table | `backend/src/main/java/com/bdquickmart/modules/order/OrderEntity.java` |
| **Repository** | Spring Data interface with database query methods | `backend/src/main/java/com/bdquickmart/modules/order/OrderRepository.java` |
| **Service** | Class holding business rules and transactions | `backend/src/main/java/com/bdquickmart/modules/order/OrderService.java` |
| **Controller** | Class mapping HTTP paths to service calls | `backend/src/main/java/com/bdquickmart/modules/customer/CustomerOrderController.java` |
| **Envelope** | `ApiResponse` wraps every response with `success, code, message, data, path, timestamp, traceId` | `backend/src/main/java/com/bdquickmart/common/api/ApiResponse.java` |
| **BDQM code** | Business error code like `BDQM-0409` | `common/api/ApiCode.java` |
| **Trace id** | Random id put in `X-Trace-Id` and logs to follow one request | `common/util/TraceIdFilter.java` |
| **Flyway** | Tool that runs versioned SQL migrations (here out-of-band) | `backend/src/main/resources/db/migration/` |
| **Migration** | Versioned SQL file `V1`…`V4` that changes the schema | same folder |
| **Soft delete** | Marking a row with `deleted_at` instead of removing it | `products`, `categories` |
| **Idempotency key** | Client-generated key so retrying checkout does not create a second order | `orders.idempotency_key`, `OrderService.checkout` |
| **Pessimistic lock** | Database row lock (`SELECT ... FOR UPDATE`) held during checkout | `InventoryRepository.findByProductIdForUpdate` |
| **Optimistic lock** | `version` column check on update | `version` columns in V1/V2 |
| **State machine** | Allowed status changes table | `OrderStatus.canTransitionTo` |
| **COD** | Cash on Delivery — the only payment method | `PaymentMethod`, `CheckoutRequest` |
| **Low stock** | Derived state: quantity ≤ reorder threshold | `InventoryService.listLowStock`, V4 view |
| **Wishlist** | Saved products list per customer | `WishlistService`, `wishlists` table |
| **Reorder** | Preview of a past order against current price/stock | `OrderService.reorder` |
| **Polling** | Repeated request every N seconds (here 5 s) to see updates | `OrderDetailScreen` `Timer.periodic` |
| **WebSocket** | Persistent two-way connection; here only a placeholder endpoint | `WebSocketConfig`, `NoopTrackingHandler` |
| **Actuator** | Spring Boot health/metrics endpoints | `/actuator/health/liveness`, `/readiness` |
| **Swagger / OpenAPI** | Auto-generated API documentation UI/JSON | `/swagger-ui.html`, `/v3/api-docs` |
| **Spring Boot** | Java framework that wires the backend | `backend/pom.xml` |
| **Spring Security** | Framework for authentication/authorization filters | `SecurityConfig` |
| **H2** | In-memory database used for backend tests in PostgreSQL mode | `backend/src/test/resources/application-test.yml` |
| **Testcontainers** | Runs a real PostgreSQL in Docker for optional tests; skipped without Docker | `PostgresMigrationIntegrationTest` |
| **ChangeNotifier / Provider** | Flutter state pattern: controller notifies widgets to rebuild | `AuthController`, `CartController`, `app.dart` |
| **go_router** | Flutter routing package with redirects | `app_router.dart` |
| **dio** | Dart HTTP client with interceptors | `api_client.dart` |
| **Single-flight refresh** | Only one refresh request runs; other 401s wait for it | `ApiClient._runSingleFlightRefresh` |
| **SharedPreferences** | Simple key-value storage on device (not for secrets) | `PrefsKeyValueStore`, `bdqm.cart.v1`, `app_locale` |
| **flutter_secure_storage** | Encrypted storage for tokens on device | `SecureTokenStorage` |
| **sessionStorage** | Browser tab-scoped storage (readable by scripts — XSS risk) | `admin-web/src/features/auth/session.ts` |
| **React context** | Way to share auth state across components | `auth-context.ts`, `AuthProvider.tsx` |
| **Hook** | React function for reusable state/effects (here `useAsync`) | `admin-web/src/hooks/useAsync.ts` |
| **Vite** | Frontend build tool/dev server | `admin-web/vite.config.ts` |
| **SPA rewrite** | Sends all URLs to `index.html` so deep links work | `admin-web/vercel.json` |
| **Render** | Cloud host running the backend Docker image | `render.yaml`, `backend/Dockerfile` |
| **Vercel** | Cloud host serving the admin web | `admin-web/vercel.json` |
| **Supabase** | Managed PostgreSQL database host | `SupabaseDatabaseUrl`, `application.yml` |
| **Docker** | Container build for backend runtime (`eclipse-temurin:21-jre`) | `backend/Dockerfile` |
| **git subtree split** | Extracts a subfolder into its own history for mirrors | `scripts/sync-repos.sh` |
| **git filter-repo** | Rewrites history to build the backend mirror | `scripts/sync-repos.sh` |
| **Mirror repo** | Read-only copy synced from the main repo | `docs/development/REPO_SYNC.md` |
| **Mermaid** | Text-to-diagram syntax used in these guides | this file and per-part guides |
| **pg_trgm / trigram** | PostgreSQL extension that indexes 3-character substrings for fuzzy/typo-tolerant matching | `V5__search_schema.sql`, `ProductSearchRepository` |
| **Synonym mapping** | Bangla/Banglish grocery term mapped to an English catalog term | `search_synonyms`, `SearchSynonymRepository` |
| **Frequently bought together** | Products co-purchased in delivered orders | `RecommendationService.frequentlyBoughtTogether` |
| **Buy again** | A customer's own most frequently ordered delivered products | `RecommendationService.buyAgain` |
| **Groq** | OpenAI-compatible LLM API provider used by the shopping chatbot | `GroqClient`, `GROQ_API_KEY`, `GROQ_MODEL` |
| **Tool calling** | Letting the LLM request backend functions (search products, order status) and returning their JSON results | `AiToolService`, `AiChatService` |
| **Rate limit** | Maximum requests per user per time window (here 20/minute in memory) | `AiRateLimiter`, HTTP 429 `BDQM-0429` |
| **Prompt injection** | Malicious user/tool text trying to override the system prompt or leak data | `AiChatService.SYSTEM_PROMPT`, `AiChatIntegrationTest` |
| **Demo seeder** | Opt-in script that inserts/removes clearly labelled demo data | `DemoDataSeeder`, `DemoSeedRunner`, `DemoProperties` |
