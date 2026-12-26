# BD QuickMart v0.2.0 — Release Notes

Release tag: `v0.2.0` · Title: **BD QuickMart v0.2.0**

> **Status:** prepared in the Step 2 branch. The two release APKs still have to
> be built with Flutter on a machine that has the Flutter SDK, then attached to
> the GitHub Release (see "Publishing this release" below). The files in
> `installers/` remain the Step 1 `v0.1.0` builds until then.

## Highlights

### Smart search, filters and sorting (backend-driven)

- `GET /api/v1/customer/products` accepts `q` (typo-tolerant, ranked),
  `categoryId`, `minPrice`, `maxPrice`, `inStock`, `sort`, `page`, `size`.
  `sort` is whitelisted: `relevance`, `price_asc`, `price_desc`, `name_asc`,
  `newest`. The legacy `search` parameter is still accepted.
- `GET /api/v1/customer/products/suggest?q=` returns up to 8 suggestions.
- Bangla/Banglish keywords and synonyms (for example `chal`, `dal`, `dim`,
  `doodh`, `alu`, `piyaj`) map to catalog products via `search_synonyms` and
  `product_keywords`. Products gained an optional Bangla name (`name_bn`).
- Admin product list supports the same filters and sorting.

### Recommendations (SQL, no ML)

- `GET /api/v1/customer/products/{publicId}/frequently-bought-together`
  (co-occurrence from delivered orders; falls back to same category/popular).
- `GET /api/v1/customer/recommendations/buy-again` (authenticated customer's
  own delivered items, most frequent first).
- `GET /api/v1/customer/products/popular` (last 30 days, delivered orders).
- Out-of-stock, unavailable and deleted products are excluded.

### Groq AI shopping assistant

- `POST /api/v1/customer/chat` (authenticated `CUSTOMER`): body
  `{message, history[]}` (message ≤ 500 chars, last 10 history turns), response
  `{reply, products[], suggestedActions[]}`.
- `GET /api/v1/ai/status` → `{enabled, provider: "groq"}`.
- Tool calling (max 4 iterations, 15 s timeout): `search_products`,
  `get_product`, `get_my_orders`, `get_order_status` (own orders only),
  `recipe_ingredients`.
- Safety: per-user in-memory rate limit (20 requests/minute, HTTP 429
  `BDQM-0429`), input sanitisation, no message bodies in INFO logs, one retry
  with backoff for Groq 429/5xx, graceful fallback reply with normal search
  results when AI is disabled, key is missing, or Groq fails/times out.
- Off by default: nothing calls Groq unless `AI_ENABLED=true` **and**
  `GROQ_API_KEY` is set on the server.

### Fixes and cleanup

- Business error codes now map to matching HTTP status codes (403, 404, 409,
  422, 429); invalid query parameter types return 400.
- Rider assignment rejects offline riders (`BDQM-0413`) and non-active riders
  (`BDQM-0414`) with 409, and only accepts `READY_FOR_PICKUP` orders (fixes a
  500 on assigning `CONFIRMED` orders).
- Admin Orders page offers **Reject** for `PENDING` orders, shows assignment
  errors, and assigns riders only for `READY_FOR_PICKUP` orders.
- `riderApi.pending` typed as `UserResponse[]`; unused `FeaturePage` and
  `orderApi.availableAssignments` removed from admin web.
- Real READMEs for `customer-app`, `rider-app`, `admin-web`.
- Demo data seeder (`demo-*@example.test`) with scoped cleanup, dry-run and
  production guard.

### Customer app

- Sort dropdown, min/max price filter, in-stock toggle, debounced search
  suggestions.
- Home: "Buy again" and "Popular now" strips; product detail: "Frequently
  bought together".
- AI assistant chat screen with product cards, add-to-cart, action chips,
  Bangla/English strings, hidden when AI is disabled, rate-limit/error states.
- Version bumped to `0.2.0+3` (customer and rider apps).

### Database migrations (additive only)

- `V5__search_schema.sql`: `pg_trgm` extension, trigram GIN indexes on product
  name, nullable `name_bn`, `product_keywords` and `search_synonyms` tables
  (small honest synonym seed).
- `V6__recommendation_indexes.sql`: indexes supporting recommendation queries.

## Installing

1. Download `BD-QuickMart-Customer-v0.2.0.apk` and
   `BD-QuickMart-Rider-v0.2.0.apk` from this release.
2. Verify `SHA256SUMS.txt` (`sha256sum -c SHA256SUMS.txt`).
3. Allow install from unknown apps and open the APK. If a `v0.1.0` build is
   installed, it can be updated in place (same release signing key).
4. Run the checks in `docs/development/PHONE_E2E_CHECKLIST.md`.

## Publishing this release (manual steps)

Run these in the main repository after merging the Step 2 branch to `main`
with Flutter installed and the release keystore at `D:/keys/bdquickmart-release.jks`
(`android/key.properties` present in both apps, never committed):

```bash
# Customer app
cd customer-app
flutter pub get
flutter analyze
flutter test
flutter build apk --release \
  --dart-define-from-file=dart-defines/production.json.example
cd ..

# Rider app
cd rider-app
flutter pub get
flutter analyze
flutter test
flutter build apk --release \
  --dart-define-from-file=dart-defines/production.json.example
cd ..

# Replace installer artifacts (do NOT commit *.apk)
rm -f installers/BD-Quick-Mart-Customer-v0.1.0.apk installers/BD-Quick-Mart-Rider-v0.1.0.apk
cp customer-app/build/app/outputs/flutter-apk/app-release.apk installers/BD-QuickMart-Customer-v0.2.0.apk
cp rider-app/build/app/outputs/flutter-apk/app-release.apk installers/BD-QuickMart-Rider-v0.2.0.apk

# Verify package id, version and signature
apksigner verify --print-certs installers/BD-QuickMart-Customer-v0.2.0.apk
apksigner verify --print-certs installers/BD-QuickMart-Rider-v0.2.0.apk
# Expected cert SHA-256: fec0790276857db746d95bd5543f29cb4a493982927ca0cd97b6b3114186b0b2
aapt dump badging installers/BD-QuickMart-Customer-v0.2.0.apk | grep -E "^package:|application-label:"
aapt dump badging installers/BD-QuickMart-Rider-v0.2.0.apk | grep -E "^package:|application-label:"
# Expect versionName 0.2.0, versionCode 3; package com.bdquickmart.customer_app / com.bdquickmart.rider_app

# Recompute checksums and update installers/SHA256SUMS.txt (two lines, *filename)
cd installers
sha256sum BD-QuickMart-Customer-v0.2.0.apk BD-QuickMart-Rider-v0.2.0.apk > SHA256SUMS.txt
ls -l BD-QuickMart-*-v0.2.0.apk
```

Then update `installers/README.md` with the new sizes/hashes/commit and publish
the release (web UI or `gh`):

```bash
git tag v0.2.0
git push origin v0.2.0
gh release create v0.2.0 \
  installers/BD-QuickMart-Customer-v0.2.0.apk \
  installers/BD-QuickMart-Rider-v0.2.0.apk \
  installers/SHA256SUMS.txt \
  --title "BD QuickMart v0.2.0" \
  --notes-file installers/RELEASE_NOTES_v0.2.0.md
```

Or on GitHub: **Releases → Draft a new release**, choose tag `v0.2.0`, title
`BD QuickMart v0.2.0`, paste these notes, and attach the two APKs plus
`SHA256SUMS.txt`. Never commit `*.apk`, keystores, `key.properties` or any
secret.

## Known limitations

- Online payment is not implemented (Cash on Delivery only).
- AI assistant requires `AI_ENABLED=true` and `GROQ_API_KEY` on the backend;
  otherwise the app hides the entry point.
- The rate limiter is in-memory per backend instance (not shared across
  instances).
- Production migrations V5/V6 must be applied out-of-band with DDL credentials
  before deploying the new backend build.
