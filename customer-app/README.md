> Mirror of `customer-app` in Shri7ul/BD-Quickmart-. Do not edit here; changes are synced from the main repo.

# BD QuickMart — Customer App

Flutter Android/iOS app for BD QuickMart customers: browse and search the
catalog, order groceries with Cash on Delivery, track orders, and chat with the
AI shopping assistant.

- Main repository (source of truth): <https://github.com/Shri7ul/BD-Quickmart->
- Installer APKs / releases: <https://github.com/Shri7ul/BD-Quickmart-/releases/tag/v0.2.0>
- Detailed code guide: [`CODE_GUIDE.md`](CODE_GUIDE.md)
- Whole-system guide: <https://github.com/Shri7ul/BD-Quickmart-/blob/main/docs/CODE_GUIDE.md>

> **This repository is a read-only mirror.** Edit code only in the main
> monorepo (`customer-app/`); changes are synced here automatically.

## Features

- Register / sign in (JWT with silent token refresh), session restore, sign out.
- Home screen with categories, product grid, **Buy again** and **Popular now**
  recommendation strips.
- Product search with **debounced suggestions**, typo tolerance and
  Bangla/Banglish keyword matching (for example `chal`, `dal`, `dim`, `doodh`).
- Filters: category, min/max price, in-stock only; sorting: relevance, price
  low→high, price high→low, name A→Z, newest.
- Product detail with **Frequently bought together** recommendations.
- Local cart (persisted on device), quantity controls, Cash-on-Delivery
  checkout, paged order history, order detail/status polling, reorder preview.
- Wishlist (server-backed): heart toggle, wishlist tab, move to cart.
- **AI shopping assistant** chat screen (shown only when the backend reports
  AI enabled): product cards, add-to-cart, order-status answers, recipe
  ingredient suggestions, Bangla/English/Banglish replies, rate-limit and
  fallback error states.
- Bangla / English language switch (persisted).
- Profile screen with account details, language and runtime server URL override
  for physical-device testing.

## Tech stack

- Flutter / Dart 3 (`pubspec.yaml`, app version `0.2.0+3`)
- `go_router` for routing, `provider` for state (`ChangeNotifier`)
- `dio` with a single-flight token-refresh `ApiClient`
- `flutter_secure_storage` for tokens, `shared_preferences` for cart, locale and
  server URL override
- Hand-written `AppLocalizations` (`bn`, `en`)
- Android application id `com.bdquickmart.customer_app`

## Run locally

Requirements: Flutter SDK (stable), Android SDK/emulator or a physical device,
and a running backend (see the main repo `docs/development/local-setup.md`).

```bash
cd customer-app
flutter pub get
flutter run --dart-define=API_BASE_URL=http://10.0.2.2:8080/api/v1 \
  --dart-define=WS_BASE_URL=ws://10.0.2.2:8080/ws/tracking \
  --dart-define=IS_DEVELOPMENT=true
```

`customer-app/.env.example` documents the same values for reference (Flutter
reads `--dart-define`, not `.env` automatically). On a physical device use your
machine's LAN IP or the sign-in screen's **Change server URL** dialog.

### Production build

```bash
flutter build apk --release \
  --dart-define-from-file=dart-defines/production.json.example
```

`dart-defines/production.json.example` points at the production API host:

| Setting | Value |
|---|---|
| API base URL | `https://bd-quickmart.onrender.com/api/v1` |
| WebSocket URL | `wss://bd-quickmart.onrender.com/ws/tracking` |
| `IS_DEVELOPMENT` | `false` |

Release signing uses `android/key.properties` (git-ignored; see
`android/key.properties.example`) and the keystore outside the repository. The
keystore and passwords are never committed. Installable APKs are published on
the [GitHub Releases page](https://github.com/Shri7ul/BD-Quickmart-/releases/tag/v0.2.0),
not committed to Git.

## Tests and analysis

```bash
flutter analyze
flutter test
```

## Project layout

```
lib/
├── main.dart                 composition root
├── app/app.dart              MultiProvider + MaterialApp.router
├── core/                     config, localization, network, router, storage, theme, widgets
└── features/
    ├── auth/                 login, register, pending, splash, AuthController
    ├── catalog/              CatalogApi, ProductModel/CategoryModel
    ├── chat/                 AI chat API, models and ChatScreen
    ├── home/                 HomeScreen, ProductCard, recommendation strips
    ├── products/             ProductsScreen (search/filter/sort/suggestions), ProductDetailScreen
    ├── cart/                 local CartController, CartScreen, CheckoutScreen
    ├── orders/               OrderApi, OrdersScreen, OrderDetailScreen, ReorderScreen
    ├── wishlist/             WishlistApi, WishlistController, WishlistScreen
    └── profile/              ProfileScreen
test/                         widget and unit tests
```

## Notes and limitations

- Payment is Cash on Delivery only; there is no online payment gateway.
- The cart is stored locally on the device (no server-side cart).
- Live tracking is 5-second polling of order detail; the WebSocket URL is
  configured but unused.
- No push notifications, password reset, email verification or OTP.
- Customers cannot cancel orders from the app.
- The AI assistant depends on the backend (`POST /api/v1/customer/chat`);
  when the backend reports AI disabled, the chat entry point is hidden.
