# BD QuickMart — Customer App Code Guide (Viva Reference)

This guide explains the Flutter customer app (`customer-app/`) from the real
source code. Every path is relative to the repository root (`BD-Quickmart-`).
No secrets are shown; use placeholders like `<your-api-base-url>`.

> সহজ বাংলায়: এটি Flutter-এ লেখা কাস্টমার অ্যাপ। অ্যাপ শুধু API কল করে;
> ব্যবসার নিয়ম (দাম, স্টক, অর্ডার) ব্যাকএন্ডে থাকে। কার্ট ফোনেই সংরক্ষিত
> থাকে (SharedPreferences), আর চেকআউটের সময় সার্ভার সব যাচাই করে।

---

## A. Purpose and Tech Stack

Purpose: customers browse products, search/filter/sort, manage a local cart,
place Cash-on-Delivery orders, track order status, reorder, keep a wishlist,
switch Bangla/English, and sign in/out.

| Item | Value (from `customer-app/pubspec.yaml`) |
|---|---|
| Framework | Flutter (Dart 3), app version `0.2.0+3` |
| Routing | `go_router` ^14.6.2 (`createAppRouter`, redirects by auth status) |
| State | `provider` ^6.1.5 with `ChangeNotifier` controllers |
| HTTP | `dio` ^5.7.0 with a custom `ApiClient` (single-flight token refresh) |
| Token storage | `flutter_secure_storage` ^9.2.2 (`SecureTokenStorage`) |
| Local key-value | `shared_preferences` ^2.5.5 (`PrefsKeyValueStore`) for cart, server URL, locale |
| Logging | `logger` ^2.5.0 (`AppLogger`) |
| Localization | `flutter_localizations` + hand-written `AppLocalizations` (`bn`, `en`) |
| Android id | `com.bdquickmart.customer_app` (`customer-app/android/app/build.gradle.kts`) |
| Build config | `customer-app/dart-defines/production.json.example` sets `API_BASE_URL`, `WS_BASE_URL`, `IS_DEVELOPMENT` (placeholders/values only, no secrets) |

---

## B. Folder Tree (2–3 levels)

```
customer-app/
├── pubspec.yaml                 Dependencies and app version
├── dart-defines/
│   └── production.json.example  Build-time config keys for production
├── android/                     Android project (release signing via key.properties, INTERNET permission)
├── ios/                         iOS project shell
├── assets/                      App assets
├── lib/
│   ├── main.dart                Composition root: storage, config, API, controllers, runApp
│   ├── app/
│   │   └── app.dart             CustomerApp: MultiProvider + MaterialApp.router
│   ├── core/
│   │   ├── config/              AppConfig, AppLogger, ServerConfig (runtime base URL override)
│   │   ├── localization/        AppLocalizations strings, LocaleController (bn/en persistence)
│   │   ├── network/             ApiClient (dio + refresh), ApiException
│   │   ├── router/              AppRoutes and createAppRouter (auth redirects)
│   │   ├── storage/             KeyValueStore, PrefsKeyValueStore, TokenStorage
│   │   ├── theme/               AppTheme colors and ThemeData
│   │   └── widgets/             AppScaffold, EmptyState, ErrorState, CustomerNav, LoadingIndicator
│   └── features/
│       ├── auth/                AuthApi, models, AuthController, login/register/pending/splash screens
│       ├── catalog/             CatalogApi (products, suggest, recommendations), CategoryModel, ProductModel
│       ├── chat/                ChatApi, chat models, ChatScreen (AI assistant)
│       ├── home/                HomeScreen + ProductCard + Buy again / Popular strips + AI entry
│       ├── products/            ProductsScreen (search/suggest/filters/backend sort), ProductDetailScreen (FBT)
│       ├── cart/                CartController (local), CartScreen, CheckoutScreen
│       ├── orders/              OrderApi, order models, OrdersScreen, OrderDetailScreen, ReorderScreen
│       ├── wishlist/            WishlistApi, models, WishlistController, WishlistScreen
│       └── profile/             ProfileScreen (account, language, sign out)
└── test/                        Widget/unit tests: app, auth, catalog, order, wishlist, features (Step 2)
```

---

## C. File-by-File Table

### C.1 Entry, app shell and `core/`

| File | What it does | Key classes/functions | Talks to |
|---|---|---|---|
| `customer-app/lib/main.dart` | Creates storage, config, `ApiClient`, `AuthApi`, `AuthController(allowedRole: 'CUSTOMER')`, attaches refresh handlers, restores cart and wishlist, runs the app | `main` | `ApiClient`, `AuthController`, `CartController`, `WishlistController` |
| `customer-app/lib/app/app.dart` | `CustomerApp` `StatefulWidget`; `MultiProvider` with `AuthController`, `ServerConfig`, `ApiClient`, `CartController`, `WishlistController`, `LocaleController`; rebuilds `MaterialApp.router` when locale changes | `CustomerApp`, `_CustomerAppState.build` | Router, theme, localizations |
| `customer-app/lib/core/config/app_config.dart` | Compile-time config from `--dart-define`: `apiBaseUrl` (dev default `http://10.0.2.2:8080/api/v1`), `wsBaseUrl`, timeout 30 s, supported locales `bn`/`en`, default `bn` | `AppConfig` | `ApiClient`, `main.dart` |
| `customer-app/lib/core/config/env.dart` | Static logging wrapper around `logger` | `AppLogger.d/i/w/e` | All screens/controllers |
| `customer-app/lib/core/config/server_config.dart` | Runtime base-URL override saved in prefs key `bdqm.server.baseUrl`; used by the login screen dialog for physical devices | `ServerConfig.load`, `setBaseUrl`, `isOverridden`, `baseUrl` | `ApiClient`, `LoginScreen` |
| `customer-app/lib/core/localization/app_localizations.dart` | Hand-written strings + `LocalizationsDelegate`; `isBangla` helper; nav/common labels (app title, nav items, cart, orders, errors, language) | `AppLocalizations`, `of(context)`, delegate | `app.dart`, `ProfileScreen` |
| `customer-app/lib/core/localization/locale_controller.dart` | Saves/loads language code in prefs key `app_locale` (default `bn`); notifies UI | `LocaleController.load`, `setLanguageCode`, `locale` | `ProfileScreen`, `app.dart` |
| `customer-app/lib/core/network/api_client.dart` | Dio wrapper: on request sets `baseUrl` from `ServerConfig` and adds `Authorization: Bearer`; on 401 runs single-flight refresh (`_runSingleFlightRefresh`) and retries once with `_retryDio`; skips refresh for `/auth/` paths; `_unwrap` returns `body['data']` when it is a Map; `get/post/put/patch/delete` | `ApiClient.setAuthToken`, `clearAuthToken`, `setRefreshHandler`, `setOnAuthFailure`, `_runSingleFlightRefresh`, `_unwrap` | All API classes |
| `customer-app/lib/core/network/api_exception.dart` | Error wrapper with message/status/code; converts Dio errors into readable messages | `ApiException`, `apiExceptionFromDio` | Screens, controllers |
| `customer-app/lib/core/router/app_router.dart` | Route constants and `GoRouter`; `refreshListenable: auth`; redirect: unknown→splash, unauthenticated→login, pending→pending, authenticated→home; nested routes for products, cart, wishlist, checkout, orders (detail, reorder), profile | `AppRoutes`, `createAppRouter` | All screens, `AuthController` |
| `customer-app/lib/core/storage/key_value_store.dart` | Abstract key-value interface plus in-memory implementation for tests | `KeyValueStore`, `InMemoryKeyValueStore` | `CartController`, `PrefsKeyValueStore` |
| `customer-app/lib/core/storage/prefs_store.dart` | `SharedPreferences` implementation of `KeyValueStore` | `PrefsKeyValueStore.create` | `CartController` |
| `customer-app/lib/core/storage/token_storage.dart` | Persists access+refresh tokens in secure storage keys `bdqm.accessToken` / `bdqm.refreshToken`; in-memory fake for tests | `StoredTokens`, `TokenStorage`, `SecureTokenStorage`, `InMemoryTokenStorage` | `AuthController` |
| `customer-app/lib/core/theme/app_theme.dart` | Colors (green primary `0xFF00A650`), radius 12, spacing 8, light `ThemeData` | `AppTheme.light`, constants | All screens |
| `customer-app/lib/core/widgets/app_scaffold.dart` | Common scaffold with title/actions/body; `EmptyState` and `ErrorState` helpers | `AppScaffold`, `EmptyState`, `ErrorState` | All screens |
| `customer-app/lib/core/widgets/customer_nav.dart` | Bottom navigation with 6 destinations: Home, Products, Cart, Wishlist, Orders, Profile | `CustomerNav` | Main screens |
| `customer-app/lib/core/widgets/loading_indicator.dart` | Small centered loading spinner widget | `LoadingIndicator` | Screens |

### C.2 `features/auth/`

| File | What it does | Key classes/functions | Talks to |
|---|---|---|---|
| `customer-app/lib/features/auth/auth_exception.dart` | User-facing auth rejection error | `AuthException` | `LoginScreen`, `RegisterScreen` |
| `customer-app/lib/features/auth/data/auth_api.dart` | Auth HTTP calls on a bare Dio (no refresh loop): register, login, refresh, me | `AuthApi.register` (POST `/auth/register`), `login` (POST `/auth/login`), `refresh` (POST `/auth/refresh`), `me` (GET `/auth/me`) | Backend `/api/v1/auth/*` |
| `customer-app/lib/features/auth/models/auth_user.dart` | User model: publicId, fullName, email, phone, role, status | `AuthUser.fromJson` | `AuthController` |
| `customer-app/lib/features/auth/models/auth_result.dart` | Login/refresh response model: accessToken, refreshToken, tokenType, expiresInSeconds, user | `AuthResult.fromJson` | `AuthApi`, `AuthController` |
| `customer-app/lib/features/auth/state/auth_controller.dart` | Session state machine `AuthStatus` (unknown/authenticated/pending/unauthenticated); `allowedRole = 'CUSTOMER'`, `pendingAllowed = false`; attaches refresh handler; bootstrap restores session by rotating refresh token; login/register (register then login); logout calls `POST /auth/logout` best-effort then clears local tokens; rejects wrong role/status with messages | `AuthController.attach`, `bootstrap`, `login`, `register`, `logout`, `refreshSession`, `_refresh`, `_commit`, `_applyTokens`, `_clearLocalSession`, `_resolveStatus`, `_rejectionFor` | `AuthApi`, `ApiClient`, `TokenStorage` |
| `customer-app/lib/features/auth/presentation/login_screen.dart` | Login form (identifier + password), error display, server URL dialog; on success the router redirects to `/home` | `LoginScreen`, `_LoginScreenState._submit`, `_openServerSettings`, `_errorMessage` | `AuthController`, `ServerConfig` |
| `customer-app/lib/features/auth/presentation/register_screen.dart` | Registration form for customers; validators: name non-empty, email contains `@`, phone regexp, password 8..72 chars, confirm password matches; calls `AuthController.register` | `RegisterScreen`, `_RegisterScreenState._submit` | `AuthController` |
| `customer-app/lib/features/auth/presentation/pending_screen.dart` | Pending-approval screen (used when status is PENDING and `pendingAllowed` is true; customer app sets `pendingAllowed=false`, so a pending rider is rejected at login instead) | `PendingScreen`, `_checkStatus` → `refreshSession()` | `AuthController` |
| `customer-app/lib/features/auth/presentation/splash_screen.dart` | Startup spinner shown while status is `unknown` (secure storage being read) | `SplashScreen` | Router |

### C.3 `features/catalog/`, `home/`, `products/`

| File | What it does | Key classes/functions | Talks to |
|---|---|---|---|
| `customer-app/lib/features/catalog/data/catalog_api.dart` | Customer catalog calls: categories, products (`q`, `categoryId`, `minPrice`, `maxPrice`, `inStock`, `sort`, `page`, `size`), suggestions (`suggest`), product detail, recommendations (`frequentlyBoughtTogether`, `buyAgain`, `popular`) | `CatalogApi.categories`, `products`, `suggest`, `product`, `frequentlyBoughtTogether`, `buyAgain`, `popular` | Backend customer catalog/recommendations |
| `customer-app/lib/features/catalog/domain/catalog_models.dart` | Models mirroring backend `CategoryResponse` / `ProductResponse` (prices, `available`, `stockQuantity`, `inStock`, optional `nameBn`) | `CategoryModel.fromJson`, `ProductModel.fromJson` | `CatalogApi`, cart, wishlist |
| `customer-app/lib/features/chat/data/chat_api.dart` | AI chat calls: `status()` GET `/ai/status`; `send(message, history)` POST `/customer/chat` | `ChatApi.status`, `ChatApi.send` | Backend AI |
| `customer-app/lib/features/chat/domain/chat_models.dart` | Models: `ChatProduct`, `ChatReply` (`reply`, `products`, `suggestedActions`), `ChatTurn`, `AiStatus` | `fromJson` factories | `ChatScreen` |
| `customer-app/lib/features/chat/presentation/chat_screen.dart` | AI assistant chat: status check (disabled → unavailable message, no composer), message bubbles, typing indicator, product cards (tap → detail, Add to cart), action chips (`view_products`, `view_orders`, `retry`), rate-limit/generic error states, 500-char limit | `ChatScreen`, `_send`, `_retry` | `ChatApi`, `CartController` |
| `customer-app/lib/features/home/presentation/home_screen.dart` | Home: loads categories + products once, best-effort **Buy again** / **Popular now** strips, AI entry card only when `/ai/status` enabled; local search/category filter (`_filtered`); first 6 products in a grid; reusable `ProductCard` with Add button and wishlist heart; badge with cart item count; pull-to-refresh | `HomeScreen`, `_HomeScreenState._load`, `_filtered`, `_RecommendationStrip`, `ProductCard` | `CatalogApi`, `ChatApi`, `CartController`, `WishlistController` |
| `customer-app/lib/features/products/presentation/products_screen.dart` | Full catalogue: search box with 300 ms debounced **server suggestions** (`CatalogApi.suggest`), category dropdown, sort dropdown (server-side `relevance`/`name_asc`/`price_asc`/`price_desc`/`newest`), min/max price fields, in-stock chip, Apply filters; grid of `ProductCard` | `ProductsScreen`, `_ProductsScreenState._load`, `_onSearchChanged`, `_applySuggestion` | `CatalogApi`, `CartController` |
| `customer-app/lib/features/products/presentation/product_detail_screen.dart` | Product detail: image, category, effective/base price, description, live stock text, Add to cart, Save to wishlist, Go to cart, **Frequently bought together** strip (tap → detail, button → add to cart) | `ProductDetailScreen`, `_ProductDetailScreenState._load` | `CatalogApi`, `CartController`, `WishlistController` |

### C.4 `features/cart/`

| File | What it does | Key classes/functions | Talks to |
|---|---|---|---|
| `customer-app/lib/features/cart/state/cart_controller.dart` | Local persistent cart: lines stored as JSON in prefs key `bdqm.cart.v1`; clamps quantity to stock; computes subtotal/discount/delivery/total; `revalidate` checks fresh catalogue before checkout; `checkoutItems()` builds request lines | `CartLine`, `CartController.add`, `setQuantity`, `remove`, `clear`, `restore`, `revalidate`, `checkoutItems`, getters `subtotal`, `discount`, `delivery`, `total`, `itemCount` | `KeyValueStore`, `ProductModel` |
| `customer-app/lib/features/cart/presentation/cart_screen.dart` | Cart list with +/- quantity buttons, line prices and stock, summary rows (Subtotal, Discount, Delivery, Total), "Proceed to checkout" | `CartScreen`, `_SummaryRow` | `CartController` |
| `customer-app/lib/features/cart/presentation/checkout_screen.dart` | Checkout form (address ≥ 5 chars, phone ≥ 8 chars, optional notes), order summary, COD label; generates one idempotency key per screen; revalidates cart with fresh products; calls checkout; clears cart; opens order detail | `CheckoutScreen`, `_CheckoutScreenState._placeOrder`, `newIdempotencyKey` | `CatalogApi`, `CartController`, `OrderApi`, `AuthController` |

### C.5 `features/orders/`

| File | What it does | Key classes/functions | Talks to |
|---|---|---|---|
| `customer-app/lib/features/orders/data/order_api.dart` | Order HTTP calls: checkout (POST `/customer/checkout` with `paymentMethod: 'COD'`), list orders, paged orders, reorder preview, order detail; `newIdempotencyKey()` generates UUID-v4-style key | `OrderApi.checkout`, `orders`, `ordersPage`, `reorder`, `order`; `newIdempotencyKey` | Backend customer orders |
| `customer-app/lib/features/orders/domain/order_models.dart` | Models: `OrderModel` (status, amounts, items, events, formattedCreatedAt), `OrderItemModel`, `OrderEventModel`, `OrderPageModel`, `ReorderModel`, `ReorderItemModel` (reasonLabel) | `fromJson` factories | `OrderApi`, screens |
| `customer-app/lib/features/orders/presentation/orders_screen.dart` | `OrdersScreen`: paged order history (size 10, "Load more" using `page.last`), status/amount per card, Reorder shortcut. `OrderDetailScreen`: shows status, items, totals, address, progress events; **polls `GET /customer/orders/{publicId}` every 5 seconds** with `Timer.periodic` (WebSocket handler is a placeholder) | `OrdersScreen`, `_OrdersScreenState._load`, `_loadMore`; `OrderDetailScreen`, `_poll` | `OrderApi` |
| `customer-app/lib/features/orders/presentation/reorder_screen.dart` | Shows reorder preview from server (current prices/stock), unavailable reasons, "Add N item(s) to cart" adds only available lines with suggested quantity, then opens cart | `ReorderScreen`, `_ReorderScreenState._load`, `_addAvailableToCart`, `_buildItem` | `OrderApi`, `CartController` |

### C.6 `features/wishlist/` and `features/profile/`

| File | What it does | Key classes/functions | Talks to |
|---|---|---|---|
| `customer-app/lib/features/wishlist/data/wishlist_api.dart` | Wishlist calls: list (GET `/customer/wishlist`), add (POST `/customer/wishlist`), remove (DELETE `/customer/wishlist/{productPublicId}`), moveToCart (POST `/customer/wishlist/{productPublicId}/move-to-cart?remove=true`) | `WishlistApi.list`, `add`, `remove`, `moveToCart` | Backend wishlist |
| `customer-app/lib/features/wishlist/domain/wishlist_models.dart` | Models: `WishlistModel` (items, totalItems, availableItems), `WishlistItemModel` (live status AVAILABLE/OUT_OF_STOCK/UNAVAILABLE/DELETED, `statusLabel`), `WishlistCartLineModel` | `fromJson` factories | `WishlistApi`, screens |
| `customer-app/lib/features/wishlist/state/wishlist_controller.dart` | Lightweight mirror of saved product ids for heart icons; `load()` refreshes from server, `toggle(publicId)` adds/removes and returns new state; keeps old ids on error | `WishlistController.load`, `toggle`, `has`, `count` | `WishlistApi` |
| `customer-app/lib/features/wishlist/presentation/wishlist_screen.dart` | Wishlist list with live status, price, saved date, "Move to cart" (only when status AVAILABLE) and delete; reloads list + `WishlistController` after actions | `WishlistScreen`, `_WishlistScreenState._load`, `_moveToCart`, `_remove`, `_buildItem` | `WishlistApi`, `CartController`, `WishlistController` |
| `customer-app/lib/features/profile/presentation/profile_screen.dart` | Shows signed-in user and account role/status; Bangla/English radio group → `LocaleController.setLanguageCode`; Sign out → `AuthController.logout` | `ProfileScreen` | `AuthController`, `LocaleController` |

### C.7 Tests

| File | What it does | Key classes/functions | Talks to |
|---|---|---|---|
| `customer-app/test/app_test.dart` | App-level widget tests | — | `CustomerApp` |
| `customer-app/test/auth_test.dart` | Auth controller/API tests | — | Auth feature |
| `customer-app/test/catalog_test.dart` | Catalog model/API tests | — | Catalog feature |
| `customer-app/test/order_test.dart` | Order model/API tests | — | Orders feature |
| `customer-app/test/wishlist_test.dart` | Wishlist tests | — | Wishlist feature |
| `customer-app/test/features_test.dart` | Step 2 tests: `CatalogApi` query/sort/suggest parsing, `ChatApi` payload/reply parsing; widget tests for chat send + product card + add to cart, 429 rate-limit state, disabled state hiding composer, home recommendation strips + AI entry visibility, debounced suggestions + apply (not run in the Step 2 environment because Flutter was unavailable) | — | Search, recommendations, chat |

---

## D. Flow Walkthroughs (Customer App)

### D.1 Login, token refresh, logout, role check

1. `main.dart` creates `AuthController(allowedRole: 'CUSTOMER')`, calls
   `attach()` (registers refresh + auth-failure callbacks on `ApiClient`) and
   `bootstrap()`. `bootstrap` reads tokens from `SecureTokenStorage`; if found
   it calls `AuthApi.refresh` (`POST /api/v1/auth/refresh` `{refreshToken}`),
   then `_commit` checks the user is role `CUSTOMER` and status `ACTIVE`.
2. `LoginScreen._submit` validates the form and calls
   `AuthController.login(identifier, password)` → `AuthApi.login` →
   `POST /api/v1/auth/login` `{identifier, password}`. Response `data` is
   `{accessToken, refreshToken, tokenType, expiresInSeconds, user}`.
3. `_commit` → `_rejectionFor(user)`: wrong role → "This is not a CUSTOMER
   account...", REJECTED/DISABLED/PENDING → specific message and
   `AuthException` is shown on the login screen. On success `_applyTokens`
   stores tokens in memory (`ApiClient.setAuthToken`) and in secure storage
   (`TokenStorage.write`); status becomes `authenticated`; `go_router`
   (`refreshListenable: auth`) redirects to `/home`.
4. **Refresh on 401:** any request returning 401 (except `/auth/` paths and
   already-retried requests) triggers `ApiClient._runSingleFlightRefresh`:
   one `AuthController._refresh()` calls `POST /api/v1/auth/refresh`, saves the
   rotated pair, and retries the original request once with the new access
   token. Failure clears the session and redirects to `/login`.
5. **Logout:** `ProfileScreen` → `AuthController.logout` →
   `POST /api/v1/auth/logout` (best effort) → clear tokens + memory → status
   `unauthenticated` → router goes to `/login`.
6. **Role check:** `AuthController._rejectionFor` enforces role `CUSTOMER`
   on login/refresh/bootstrap. Server-side, every customer call needs
   `ROLE_CUSTOMER`.

> সহজ বাংলায়: লগইন সফল হলে টোকেন দুটি secure storage-এ থাকে। ১৫ মিনিট পর
> access token মেয়াদ শেষ হলে অ্যাপ নিজেই refresh token দিয়ে নতুন টোকেন
> এনে অনুরোধ আবার পাঠায়। লগআউট করলে সার্ভারে refresh token বাতিল হয়।

### D.2 Product listing

- `HomeScreen._load` calls `CatalogApi.categories()` →
  `GET /api/v1/customer/categories` and `CatalogApi.products()` →
  `GET /api/v1/customer/products`. Data source: backend `products` table
  (available, not deleted) with live inventory stock.
- `ProductsScreen._load` does the same but passes the current `search` and
  `categoryId` query parameters.
- Response `data` is a JSON list of `ProductResponse`:
  `{publicId, name, description, sku, categoryId, categoryName, basePrice,
  discountPrice, effectivePrice, imageUrl, available, stockQuantity, inStock}`.
- **Pagination:** none. The customer product endpoint returns the full list;
  the app loads all products at once. Only order history is paged
  (`OrderApi.ordersPage`, size 10).
- Home shows at most 6 products; `ProductsScreen` shows all.

### D.3 Search, category filter, and sorting

- **Home screen:** `_HomeScreenState._filtered` filters the already-loaded
  list in memory by category chip (`categoryId`) and case-insensitive name
  contains (`_search`). No new request while typing. It also loads **Buy
  again** and **Popular now** via `CatalogApi.buyAgain()` / `CatalogApi.popular()`
  (best-effort, hidden when empty).
- **Products screen — search:** typing updates `_search`; after 300 ms the
  app calls `CatalogApi.suggest(query)` → `GET /api/v1/customer/products/suggest?q=`
  and shows up to 8 suggestions; tapping one fills the field and reloads.
  Pressing Enter or **Apply filters** calls `_load()` →
  `CatalogApi.products(q:, categoryId:, minPrice:, maxPrice:, inStock:, sort:)`
  → `GET /api/v1/customer/products` — typo-tolerant, Bangla/Banglish synonyms
  and all filters/sorting happen on the **backend**.
- **Products screen — category/price/stock:** category dropdown, min/max price
  fields and in-stock chip are sent as query parameters on Apply.
- **Products screen — sorting:** the sort dropdown sends `sort` to the backend
  (`''` → relevance default, `name_asc`, `price_asc`, `price_desc`, `newest`);
  no client-side sorting remains. Unknown sort values are rejected by the
  backend with HTTP 400.
- **Product detail:** also loads **Frequently bought together** via
  `CatalogApi.frequentlyBoughtTogether(publicId)`; tapping opens detail, the
  button adds to the local cart.
- **Bangla line:** খোঁজা, সাজানো, দাম/স্টক ফিল্টার ও সাজেশন সবই এখন সার্ভারে
  হয়; অ্যাপ শুধু ফলাফল দেখায়।

### D.4 Product detail, add to cart, cart update

1. Tapping a `ProductCard` goes to `/home/products/:publicId`;
   `ProductDetailScreen._load` calls `CatalogApi.product(publicId)` →
   `GET /api/v1/customer/products/{publicId}` → `ProductResponse` with live
   stock and price.
2. **Add to cart:** `CartController.add(product)` — if `inStock` is false it
   does nothing; otherwise it adds/increments the line, clamps quantity to
   `stockQuantity`, writes JSON to prefs key `bdqm.cart.v1`, notifies
   listeners. No server call.
3. **Cart update:** `CartScreen` +/- call
   `CartController.setQuantity(publicId, quantity)`; quantity ≤ 0 removes the
   line. `CartController` computes `subtotal` (Σ `effectivePrice × qty`),
   `discount` (Σ (`basePrice − effectivePrice`) × qty), `delivery` (0 if cart
   empty or subtotal ≥ 1000, else 40), `total = subtotal − discount + delivery`.
4. **Before checkout:** `CheckoutScreen._placeOrder` fetches fresh products
   (`CatalogApi.products()`) and calls `CartController.revalidate(fresh)`.
   Problems block the order: product missing/out of stock, price changed, or
   cart quantity above current stock.

### D.5 Checkout / place order (COD), stock reduction, idempotency

1. Opening `CheckoutScreen` creates `_idempotencyKey = newIdempotencyKey()`
   (`customer-app/lib/features/orders/data/order_api.dart`). It stays fixed
   for retries on that screen.
2. `_placeOrder` validates the form (address ≥ 5 chars, phone ≥ 8 chars),
   revalidates the cart (step above), then calls `OrderApi.checkout(...)` →
   `POST /api/v1/customer/checkout` with
   `{idempotencyKey, items: [{productPublicId, quantity}], deliveryAddress,
   contactPhone, notes, paymentMethod: 'COD'}`.
3. Backend `OrderService.checkout` checks the idempotency key (same key +
   same customer returns the same order), locks and deducts stock per product
   (`InventoryService.deductForOrder` with pessimistic lock), computes totals
   server-side (subtotal, discount, delivery 40 unless subtotal ≥ 1000, total)
   and saves the order as `PENDING`. Response `201` with `OrderResponse`.
4. On success the app calls `CartController.clear()` (removes `bdqm.cart.v1`)
   and navigates to `/home/orders/{order.publicId}`.
5. On error the error text is shown and the cart is kept; pressing "Place COD
   order" again reuses the same idempotency key, so no duplicate order is
   created.

### D.6 Order status lifecycle (what the customer sees)

- The customer cannot change status. Statuses shown are the backend values:
  `PENDING → CONFIRMED → PREPARING → READY_FOR_PICKUP → ASSIGNED → PICKED_UP
  → OUT_FOR_DELIVERY → DELIVERED`, plus terminal `CANCELLED`, `REJECTED`,
  `FAILED_DELIVERY` (state machine in backend
  `backend/src/main/java/com/bdquickmart/modules/order/OrderStatus.java`).
- `OrderDetailScreen` shows the status card (with rider name when assigned),
  items, totals, address, and the `events` progress list from
  `OrderStatusEventResponse` (`status`, `at`, `note`).
- **Live updates are polling:** `OrderDetailScreen` starts
  `Timer.periodic(Duration(seconds: 5), (_) => _poll())` and calls
  `OrderApi.order(publicId)` → `GET /api/v1/customer/orders/{publicId}`. The
  timer is cancelled in `dispose`. Pull-to-refresh also calls `_poll`.
- `OrdersScreen` uses the paged endpoint
  `GET /api/v1/customer/orders/page?page=0&size=10` and "Load more"
  increments `page` while `last` is false.

### D.7 Rider delivery (customer's point of view)

The customer app does not assign riders or mark deliveries; it only observes:

1. Admin assigns a rider → backend sets status `ASSIGNED` and rider name.
2. Rider updates status in the rider app (`PICKED_UP`, `OUT_FOR_DELIVERY`,
   `DELIVERED` or `FAILED_DELIVERY`).
3. `OrderDetailScreen` polling fetches the updated order within 5 seconds and
   shows the new status and the new progress event; `riderName` appears on the
   status card once assigned. On `DELIVERED` the status card shows
   `DELIVERED`; on `FAILED_DELIVERY` or `CANCELLED` stock is restored by the
   backend.

### D.8 Wishlist and reorder

- **Wishlist:**
  - Heart icon on `ProductCard` or "Save to wishlist" on
    `ProductDetailScreen` calls `WishlistController.toggle(publicId)` →
    `POST /api/v1/customer/wishlist` `{productPublicId}` or
    `DELETE /api/v1/customer/wishlist/{productPublicId}`; a SnackBar confirms.
  - `WishlistScreen._load` calls `WishlistApi.list()` →
    `GET /api/v1/customer/wishlist`; response `data` has `items`,
    `totalItems`, `availableItems`. Each item has live `status`
    (`AVAILABLE`, `OUT_OF_STOCK`, `UNAVAILABLE`, `DELETED`) and current
    `effectivePrice`.
  - "Move to cart" calls `WishlistApi.moveToCart(productPublicId)` →
    `POST /api/v1/customer/wishlist/{productPublicId}/move-to-cart?remove=true`
    with `{quantity: 1}`; the server returns a validated
    `WishlistCartLineResponse`; the app adds `line.product` with `line.quantity`
    to `CartController`, reloads the wishlist, and shows a SnackBar. The
    server removes the wishlist row (default `remove=true`).
- **Reorder:**
  - `OrdersScreen` "Reorder" or `OrderDetailScreen` replay icon opens
    `/home/orders/{publicId}/reorder`.
  - `ReorderScreen._load` calls `OrderApi.reorder(publicId)` →
    `POST /api/v1/customer/orders/{publicId}/reorder` → `ReorderResponse`
    `{sourceOrderPublicId, totalItems, reorderableItems, items}`.
  - Each `ReorderItemModel` has `available`, `reason`
    (`PRODUCT_REMOVED` → "No longer available", `PRODUCT_UNAVAILABLE` →
    "Currently unavailable", `OUT_OF_STOCK` → "Out of stock"),
    `requestedQuantity`, `suggestedQuantity`, and live `product`.
  - `_addAvailableToCart` adds every available line via
    `CartController.add(item.product!, quantity: item.suggestedQuantity)`,
    shows how many were added/skipped, and goes to `/home/cart`. Checkout
    recalculates prices.

### D.9 Language switching (Bangla / English)

- `LocaleController` stores the code under prefs key `app_locale`, default
  `bn`. `ProfileScreen` shows a `RadioGroup<String>` with `বাংলা` (`bn`) and
  `English` (`en`); selecting calls `LocaleController.setLanguageCode`.
- `CustomerApp` watches `LocaleController` and passes
  `locale: localeController.locale` to `MaterialApp.router` with
  `AppLocalizations.delegate` and supported locales `['bn', 'en']`.
- `AppLocalizations.of(context)` provides localized nav/common strings and
  `isBangla`; many screen labels (product cards, cart, checkout, etc.) are
  still hardcoded English strings, so translation coverage is partial.
- Storage is local only; the backend is not told about the chosen language.

### D.10 Rider availability

Not applicable to the customer app. Customers do not see or change rider
online/offline state. (Rider availability lives in the rider app and backend
`/api/v1/rider/availability`; admin sees it on the Riders page.)

### D.11 Recommendations in the app (Step 2)

- **Home:** `HomeScreen._load` calls `CatalogApi.buyAgain()` →
  `GET /api/v1/customer/recommendations/buy-again` and `CatalogApi.popular()`
  → `GET /api/v1/customer/products/popular` (best-effort; failures are
  ignored). Non-empty results render horizontal `_RecommendationStrip`
  sections "Buy again" and "Popular now"; tapping a card opens
  `/home/products/{publicId}`, the card button adds to `CartController`.
- **Product detail:** `ProductDetailScreen._load` calls
  `CatalogApi.frequentlyBoughtTogether(publicId)` →
  `GET /api/v1/customer/products/{publicId}/frequently-bought-together` and
  shows a horizontal strip; tapping opens detail, the add button calls
  `CartController.add` and shows a SnackBar. The body is scrollable so the
  strip fits below the product info.
- Strings live in `customer-app/lib/core/localization/app_localizations.dart`
  (`buyAgain`, `popularNow`, `frequentlyBoughtTogether`, `addToCart`).

### D.12 AI chat screen (Step 2)

1. **Entry visibility:** `HomeScreen._load` calls `ChatApi.status()` →
   `GET /api/v1/ai/status`; the "AI assistant" card is shown only when
   `enabled == true` and navigates to `/home/chat` (`AppRoutes.chat`,
   `customer-app/lib/core/router/app_router.dart`).
2. **Status check in chat:** `ChatScreen` also loads status; if disabled it
   shows `chatUnavailable` and hides the composer.
3. **Send:** `ChatScreen._send` appends the user bubble, shows a typing
   indicator, and calls `ChatApi.send(message, history)` →
   `POST /api/v1/customer/chat` with `{message, history}` (history keeps prior
   user/assistant turns). Message length is limited to 500 chars in the
   `TextField`.
4. **Render reply:** assistant bubble + product cards (`ChatProduct`):
   tapping a card goes to `${AppRoutes.products}/${id}`; the button adds a
   `ProductModel` to `CartController` or shows "Out of stock". Suggested action
   chips: `view_products` → products screen, `view_orders` → orders screen,
   `retry` → resend last message, `add_to_cart` is handled by the card button.
5. **Errors:** HTTP 429 shows the rate-limit message (`chatRateLimited`);
   other errors show `chatError` with a "Try again" button. All strings exist
   in Bangla and English in `app_localizations.dart`.
6. **Tests:** `customer-app/test/features_test.dart` covers send + product
   card + add to cart, 429 message, and disabled state (written but not run in
   the Step 2 environment).

---

## E. API Endpoints Used by the Customer App

Base URL: `AppConfig.apiBaseUrl` (default dev `http://10.0.2.2:8080/api/v1`,
overridable in the login screen via `ServerConfig`). All calls except
register/login/refresh send `Authorization: Bearer <accessToken>`.

| Method | Path | Role | Backend Controller.method | Backend Service method | Tables touched |
|---|---|---|---|---|---|
| POST | `/api/v1/auth/register` | Public | `AuthController.register` | `AuthService.register` | users |
| POST | `/api/v1/auth/login` | Public | `AuthController.login` | `AuthService.login` | users, refresh_tokens |
| POST | `/api/v1/auth/refresh` | Public | `AuthController.refresh` | `AuthService.refresh` | refresh_tokens, users |
| POST | `/api/v1/auth/logout` | Authenticated | `AuthController.logout` | `AuthService.logout` | refresh_tokens, users |
| GET | `/api/v1/auth/me` | Authenticated | `AuthController.me` | `AuthService.me` | users |
| GET | `/api/v1/customer/categories` | `ROLE_CUSTOMER` | `CustomerCatalogController.categories` | `CatalogService.listCategories(activeOnly=true)` | categories |
| GET | `/api/v1/customer/products` | `ROLE_CUSTOMER` | `CustomerCatalogController.products` | `ProductSearchService.search` | products, categories, inventory, product_keywords, search_synonyms |
| GET | `/api/v1/customer/products/suggest` | `ROLE_CUSTOMER` | `CustomerCatalogController.suggest` | `ProductSearchService.suggest` | products, inventory, product_keywords, search_synonyms |
| GET | `/api/v1/customer/products/{publicId}` | `ROLE_CUSTOMER` | `CustomerCatalogController.product` | `CatalogService.getProduct` | products, categories, inventory |
| GET | `/api/v1/customer/products/{publicId}/frequently-bought-together` | `ROLE_CUSTOMER` | `CustomerRecommendationController.frequentlyBoughtTogether` | `RecommendationService.frequentlyBoughtTogether` | orders, order_items, products, categories, inventory |
| GET | `/api/v1/customer/products/popular` | `ROLE_CUSTOMER` | `CustomerRecommendationController.popular` | `RecommendationService.popular` | orders, order_items, products, categories, inventory |
| GET | `/api/v1/customer/recommendations/buy-again` | `ROLE_CUSTOMER` | `CustomerRecommendationController.buyAgain` | `RecommendationService.buyAgain` | orders, order_items, products, categories, inventory |
| GET | `/api/v1/ai/status` | Public | `AiStatusController.status` | `AiChatService.status` | none |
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

All responses use the envelope `{success, code, message, data, path,
timestamp, traceId}`; the app reads `data`.

---

## F. Database (Customer-Relevant View)

The customer app never talks to the database directly; it only sees API DTOs.
These are the tables behind its screens (full schema in
`backend/CODE_GUIDE.md`):

- **users** — `id`, `public_id`, `email`, `phone`, `password_hash`,
  `full_name`, `role`, `status`, timestamps, `deleted_at`.
- **refresh_tokens** — `token_hash`, `family_id`, `user_id`, `expires_at`,
  `revoked_at`, `replaced_by_hash`.
- **categories** — `public_id`, `name`, `description`, `image_url`,
  `is_active`, `deleted_at`.
- **products** — `public_id`, `name`, `description`, `sku`, `category_id`,
  `base_price`, `discount_price`, `image_url`, `is_available`, `deleted_at`.
- **inventory** — `product_id`, `quantity_on_hand`, `reorder_threshold`.
- **orders** — `public_id`, `idempotency_key`, `customer_id`, `rider_id`,
  `status`, `payment_method` (`COD`), `delivery_address`, `contact_phone`,
  `notes`, `subtotal_amount`, `discount_amount`, `delivery_fee`,
  `total_amount`, `assigned_at`, `picked_up_at`, `delivered_at`.
- **order_items** — `order_id`, `product_id`, `product_public_id`,
  `product_name`, `unit_price`, `quantity`, `line_total` (snapshot).
- **order_status_events** — `order_id`, `from_status`, `to_status`, `note`,
  `created_at`.
- **wishlists** — `user_id`, `product_id`, `created_at`, unique
  `(user_id, product_id)`.

```mermaid
erDiagram
    USERS ||--o{ REFRESH_TOKENS : "owns"
    USERS ||--o{ ORDERS : "places"
    USERS ||--o{ WISHLISTS : "saves"
    CATEGORIES ||--o{ PRODUCTS : "groups"
    PRODUCTS ||--|| INVENTORY : "has stock"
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
    }
    PRODUCTS {
        bigint id PK
        varchar public_id
        varchar name
        varchar name_bn
        bigint category_id FK
        numeric base_price
        numeric discount_price
        boolean is_available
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
    ORDERS {
        bigint id PK
        varchar public_id
        varchar idempotency_key
        bigint customer_id FK
        bigint rider_id FK
        varchar status
        varchar payment_method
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
    WISHLISTS {
        bigint id PK
        varchar public_id
        bigint user_id FK
        bigint product_id FK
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

### G.1 Login and token refresh (customer app)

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
    AC->>AC: _rejectionFor(user) checks role CUSTOMER and status
    alt rejected
        AC-->>UI: AuthException message shown
    else accepted
        AC->>ST: write accessToken and refreshToken
        AC->>AC: status authenticated, notifyListeners
        UI->>UI: go_router redirects to /home
    end
    Note over AC,BE: Later a request gets 401
    AC->>API: refresh(refreshToken)
    API->>BE: POST /api/v1/auth/refresh
    BE-->>API: new accessToken and refreshToken
    AC->>ST: write rotated tokens
```

### G.2 Place order (COD checkout)

```mermaid
sequenceDiagram
    autonumber
    participant CS as CheckoutScreen
    participant CC as CartController
    participant CA as CatalogApi
    participant OA as OrderApi
    participant BE as Backend customer endpoints

    CS->>CA: products()
    CA->>BE: GET /api/v1/customer/products
    BE-->>CA: current ProductResponse list
    CS->>CC: revalidate(fresh)
    alt problem found
        CC-->>CS: problem message, stop
    else valid
        CS->>OA: checkout(idempotencyKey, items, address, phone, notes)
        OA->>BE: POST /api/v1/customer/checkout
        BE-->>OA: 201 ApiResponse data OrderResponse
        OA-->>CS: OrderModel
        CS->>CC: clear()
        CS->>CS: go to /home/orders/{publicId}
    end
```

### G.3 Rider delivery seen by the customer

```mermaid
sequenceDiagram
    autonumber
    participant ODS as OrderDetailScreen
    participant OA as OrderApi
    participant BE as Backend
    participant RA as Rider App
    participant AW as Admin Web

    AW->>BE: POST /api/v1/admin/orders/{publicId}/assign
    BE-->>BE: status ASSIGNED, riderId set, event saved
    RA->>BE: POST /api/v1/rider/orders/{publicId}/status PICKED_UP
    RA->>BE: POST /api/v1/rider/orders/{publicId}/status OUT_FOR_DELIVERY
    loop every 5 seconds while screen is open
        ODS->>OA: order(publicId)
        OA->>BE: GET /api/v1/customer/orders/{publicId}
        BE-->>OA: OrderResponse with status and events
        ODS->>ODS: setState shows new status and riderName
    end
    RA->>BE: POST /api/v1/rider/orders/{publicId}/status DELIVERED
    ODS->>BE: next poll shows DELIVERED
```

---

## H. Error Handling and Security

- **Response envelope:** the app expects `{success, code, message, data, ...}`.
  `ApiClient._unwrap` returns `body['data']` when it is a Map; list endpoints
  read `body['data']` as a list. Errors become `ApiException` with the backend
  message (e.g. `BDQM-0409` conflict, `BDQM-0411` expired token).
- **401 handling:** `ApiClient` intercepts 401, skips `/auth/` paths, already
  retried requests, and cases without a refresh handler; otherwise runs a
  single-flight refresh and retries once. If refresh fails, the auth-failure
  callback sets the session to `unauthenticated` and the router shows login.
- **Tokens:** access token kept in memory in `ApiClient`; both tokens stored
  with `flutter_secure_storage` (`SecureTokenStorage`). Tokens are never put
  in `SharedPreferences`.
- **Local data:** cart (`bdqm.cart.v1`), server URL override
  (`bdqm.server.baseUrl`) and language (`app_locale`) are in
  `SharedPreferences` — none are secrets.
- **Role enforcement:** `AuthController._rejectionFor` blocks non-CUSTOMER
  accounts at login/bootstrap; backend `SecurityConfig` requires
  `ROLE_CUSTOMER` for all `/api/v1/customer/**` routes.
- **Validation:** forms validate address length, phone length, email format,
  password length (8..72); cart quantities are clamped to stock; checkout
  revalidates prices/stock before sending.
- **Idempotency:** one `idempotencyKey` per checkout screen prevents duplicate
  orders on retry.
- **Cleartext HTTP:** the Android manifest allows INTERNET; local dev uses
  `http://10.0.2.2:8080`, production dart-defines use `https://`/`wss://`
  (`customer-app/dart-defines/production.json.example`).

---

## I. How to Demo and Prove It Live

### Run locally

1. Start the backend first: `.\start-backend.ps1` from repo root, or
   `cd backend && mvn spring-boot:run` with env vars set. Check
   `http://localhost:8080/api/v1/health`.
2. Emulator: backend URL defaults to `http://10.0.2.2:8080/api/v1`
   (`AppConfig.apiBaseUrl`). iOS simulator uses `http://localhost:8080/api/v1`.
   Physical device: open the login screen's server settings dialog and enter
   `http://<your-computer-lan-ip>:8080/api/v1`.
3. Run: `cd customer-app && flutter run`. Build release APK:
   `flutter build apk --release --dart-define-from-file=dart-defines/production.json.example`
   (release signing reads `customer-app/android/key.properties`, which is not
   committed; keep your own keystore out of the repo).
4. Tests: `cd customer-app && flutter test`.

### Prove in the browser / DevTools (if run on web) or Flutter logs

- **Login:** `POST /api/v1/auth/login` returns 200 with
  `data.accessToken`; subsequent calls include `Authorization: Bearer ...`.
- **Product list:** `GET /api/v1/customer/products` returns the product array;
  the Home screen shows categories from `GET /api/v1/customer/categories`.
- **Search / filter / sort:** type a search and press Apply →
  `GET /api/v1/customer/products?search=...`; pick a category →
  `GET /api/v1/customer/products?categoryId=...`; change Sort dropdown →
  **no network request** (client-side `_sorted`).
- **Add to cart / cart update:** no network call; totals change in the app
  (subtotal, discount, delivery 40 or free above 1000).
- **Checkout:** Place COD order → `POST /api/v1/customer/checkout` returns 201
  with `data.publicId` and `data.status: "PENDING"`; cart badge becomes 0;
  order detail opens.
- **Live status:** keep order detail open while admin/rider change status;
  a `GET /api/v1/customer/orders/{publicId}` appears every 5 seconds.
- **Wishlist:** heart icon → `POST /api/v1/customer/wishlist` or
  `DELETE /api/v1/customer/wishlist/{productPublicId}`; Wishlist screen →
  `GET /api/v1/customer/wishlist`; Move to cart →
  `POST /api/v1/customer/wishlist/{productPublicId}/move-to-cart?remove=true`.
- **Reorder:** Reorder → `POST /api/v1/customer/orders/{publicId}/reorder`
  returns `reorderableItems` and per-line `reason`.
- **Language:** Profile → বাংলা/English changes UI immediately; restart the app
  and it remembers (prefs `app_locale`).
- **Logout:** `POST /api/v1/auth/logout` returns 200; app returns to login;
  reopening the app stays logged out (tokens cleared).

---

## J. Not Implemented / Known Limitations (Honest List)

- **No WebSocket client:** `AppConfig.wsBaseUrl` exists but no code connects to
  `/ws/tracking`; live order status uses 5-second polling
  (`OrderDetailScreen`).
- **No online payment:** checkout is COD only (`paymentMethod: 'COD'`).
- **No push notifications.**
- **No rider tracking map / GPS.**
- **No product list paging UI:** the backend accepts `page`/`size`, but the
  customer screens still request one page and show the returned list.
- **No server cart:** cart is local to the device; clearing app data or using
  another device loses it.
- **Partial localization:** many screens have hardcoded English text
  (`HomeScreen`, `ProductsScreen`, `CartScreen`, `CheckoutScreen`, `OrdersScreen`,
  `WishlistScreen`, etc.); `AppLocalizations` covers navigation, some common
  labels and the Step 2 chat/recommendation strings. Login/Register fields are
  mostly English.
- **No order cancellation button** for the customer; cancellation is done by
  the admin/operational side (backend `POST /api/v1/admin/orders/{publicId}/status`).
- **No password reset / email verification / OTP.**
- **`PendingScreen` is present but unreachable in the customer app** because
  `AuthController` is created with `pendingAllowed: false` and the router
  redirects `pending` status only when it occurs.
- **Delivery fee display is duplicated:** the app hardcodes `40` and `1000` in
  `CartController`; if the backend changes these constants, the cart summary
  would be stale until the server order response is shown.
- **Step 2 verification gap:** the Step 2 changes (search suggestions, filters,
  backend sort, recommendation strips, AI chat screen) and the new
  `customer-app/test/features_test.dart` were written in an environment without
  the Flutter SDK, so `flutter analyze`, `flutter test` and the v0.2.0 APK
  build still have to be run manually (see `installers/RELEASE_NOTES_v0.2.0.md`).
- **`customer-app/README.md`** was rewritten in Step 2 with real project
  instructions and is no longer the Flutter template.

---

## K. Where to Change What (Cheat Sheet)

| I want to change... | Edit this file |
|---|---|
| Default backend URL / timeout / locales | `customer-app/lib/core/config/app_config.dart` |
| Runtime server URL override | `customer-app/lib/core/config/server_config.dart` |
| API client headers, 401 refresh, unwrap logic | `customer-app/lib/core/network/api_client.dart` |
| Routes and auth redirects | `customer-app/lib/core/router/app_router.dart` |
| Login/refresh/logout/role policy | `customer-app/lib/features/auth/state/auth_controller.dart` |
| Auth HTTP calls | `customer-app/lib/features/auth/data/auth_api.dart` |
| Login/Register/Pending/Splash UI | `customer-app/lib/features/auth/presentation/` |
| Home screen and product card | `customer-app/lib/features/home/presentation/home_screen.dart` |
| Product search/filter/sort | `customer-app/lib/features/products/presentation/products_screen.dart` |
| Product detail | `customer-app/lib/features/products/presentation/product_detail_screen.dart` |
| AI chat screen / API / models | `customer-app/lib/features/chat/presentation/chat_screen.dart`, `customer-app/lib/features/chat/data/chat_api.dart`, `customer-app/lib/features/chat/domain/chat_models.dart` |
| Recommendations UI | `customer-app/lib/features/home/presentation/home_screen.dart`, `customer-app/lib/features/products/presentation/product_detail_screen.dart` |
| Catalog API calls / models | `customer-app/lib/features/catalog/data/catalog_api.dart`, `customer-app/lib/features/catalog/domain/catalog_models.dart` |
| Cart rules, totals, persistence key | `customer-app/lib/features/cart/state/cart_controller.dart` |
| Cart and checkout UI | `customer-app/lib/features/cart/presentation/cart_screen.dart`, `checkout_screen.dart` |
| Checkout API and idempotency key | `customer-app/lib/features/orders/data/order_api.dart` |
| Order history, polling, reorder UI | `customer-app/lib/features/orders/presentation/orders_screen.dart`, `reorder_screen.dart` |
| Wishlist API / state / screen | `customer-app/lib/features/wishlist/` |
| Language strings / default language | `customer-app/lib/core/localization/app_localizations.dart`, `locale_controller.dart` |
| Colors and theme | `customer-app/lib/core/theme/app_theme.dart` |
| Bottom navigation items | `customer-app/lib/core/widgets/customer_nav.dart` |
| Token storage keys | `customer-app/lib/core/storage/token_storage.dart` |
