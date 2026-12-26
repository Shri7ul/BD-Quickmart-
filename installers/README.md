# BD QuickMart — Android Release APKs (Step 1)

> **Step 2 / v0.2.0 status:** the app versions are bumped to `0.2.0+3` and the
> release notes are in [`RELEASE_NOTES_v0.2.0.md`](RELEASE_NOTES_v0.2.0.md),
> but the v0.2.0 APKs could not be built in the Step 2 environment (Flutter
> SDK unavailable). The files below are the previous `v0.1.0` builds. Follow
> "Publishing this release" in the release notes to build, verify and attach
> `BD-QuickMart-Customer-v0.2.0.apk` and `BD-QuickMart-Rider-v0.2.0.apk`, then
> replace the old files here and regenerate `SHA256SUMS.txt`.
> Release page: <https://github.com/Shri7ul/BD-Quickmart-/releases/tag/v0.2.0>.

Installable **release-signed** Android APKs for the two BD QuickMart mobile apps.
Both are built from commit `6e23d22449ceb431f4e0a8073f1825153b8d41b1` on the
`step1-stabilize` line and point at the live production backend.

| App | APK | Package ID | Version | Size (bytes) |
|---|---|---|---|---|
| Customer | `BD-Quick-Mart-Customer-v0.1.0.apk` | `com.bdquickmart.customer_app` | 0.1.0 (versionCode 2) | 51,606,325 |
| Rider | `BD-Quick-Mart-Rider-v0.1.0.apk` | `com.bdquickmart.rider_app` | 0.1.0 (versionCode 2) | 50,442,521 |

**SHA-256** (also in `SHA256SUMS.txt`):

- `BD-Quick-Mart-Customer-v0.1.0.apk` — `2652fdc8590f4c3211d57e756c3adec5ff9e1a1626db3063372930275cb1566e`
- `BD-Quick-Mart-Rider-v0.1.0.apk` — `13613b1d351f4f44bcc4083d1d6b0a053396465ea1237e781ab7c5f462b17694`

Verify locally before installing:

```bash
cd installers
sha256sum -c SHA256SUMS.txt
```

## Production endpoints baked into both APKs

| Setting | Value |
|---|---|
| API base URL | `https://bd-quickmart.onrender.com/api/v1` |
| WebSocket URL | `wss://bd-quickmart.onrender.com/ws/tracking` |
| `IS_DEVELOPMENT` | `false` |

Built with:

```bash
flutter clean
flutter pub get
flutter build apk --release \
  --dart-define-from-file=dart-defines/production.json.example
```

Run from `customer-app/` and `rider-app/` respectively. The older
`bd-quickmart-backend.onrender.com` host is a suspended service and is **not**
used. Both APKs were string-checked to contain the production host and no
suspended host; the active API base comes from the production dart-defines
(the `10.0.2.2` string that remains in the binary is only the debug-only
default and the "Change server URL" help text).

## Signing

- Both APKs are signed with the **release key** (not the debug key), verified
  with `apksigner verify --print-certs`.
- Certificate DN: `CN=BD QuickMart, OU=Mobile, O=BD QuickMart, L=Dhaka, ST=Dhaka, C=BD`
- Certificate SHA-256: `fec0790276857db746d95bd5543f29cb4a493982927ca0cd97b6b3114186b0b2`
- Keystore location: `D:/keys/bdquickmart-release.jks` (alias `bdquickmart`,
  **outside the repository**; never committed).
- `android/key.properties` in each app is git-ignored; only
  `android/key.properties.example` is committed.

> **Back up the keystore and its passwords now.** Losing
> `D:/keys/bdquickmart-release.jks` or its passwords means future updates
> cannot be signed with the same identity, so existing installs cannot be
> upgraded in place and Play Store updates would be rejected.

## Install on a real Android phone (sideload)

1. Copy the APK to the phone (USB, cloud drive, or email to yourself).
2. On the phone open **Settings → Security → Install unknown apps** and allow
   the file manager/browser you will use to open the APK.
3. Open the APK file and tap **Install**. Because it is release-signed (not
   from Play Store), Android shows the standard "unknown app" confirmation.
4. If an older debug-signed BD QuickMart build is already installed, uninstall
   it first — Android rejects an in-place update signed by a different key.
5. Open the app and follow `docs/development/PHONE_E2E_CHECKLIST.md`.

## Device requirements

- **Minimum Android:** 7.0 (API 24). Target SDK 36.
- Internet access; production endpoints use HTTPS/WSS only (cleartext is not
  enabled in release builds).
- Runtime server override ("Change server URL" on the sign-in screen) is
  available for QA, but the baked-in default is production.

## What is in each app

- **Customer (`customer-app`)**: register/login, catalog with typo-tolerant
  search + suggestions, category/price/stock filters and backend sort, wishlist
  (heart toggle, Wishlist tab, move to cart), local cart, COD checkout, paged
  order history, reorder preview, order detail/status polling, "Buy again" and
  "Popular now" home strips, "Frequently bought together" on product detail,
  AI shopping assistant chat (when enabled on the backend), profile language
  switch (Bangla/English, persisted). See `customer-app/README.md`.
- **Rider (`rider-app`)**: register/login, pending-approval screen, dashboard
  with server-restored online/offline state, assigned deliveries, pickup →
  out-for-delivery → delivered workflow, earnings, profile language switch
  (Bangla/English, persisted). See `rider-app/README.md`.

The v0.2.0 builds add the Step 2 features above on top of the v0.1.0
features listed in `customer-app/README.md` and `rider-app/README.md`.

## Notes

- These APKs are **not** committed to Git (`*.apk` is ignored). Only this
  README and `SHA256SUMS.txt` are tracked.
- The legacy debug APKs previously under `apps/` and the older 2026-11-12
  installers were superseded by these builds; `apps/README.md` now points here.
