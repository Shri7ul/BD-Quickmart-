> Mirror of `rider-app` in Shri7ul/BD-Quickmart-. Do not edit here; changes are synced from the main repo.

# BD QuickMart — Rider App

Flutter Android/iOS app for BD QuickMart delivery riders: register (pending
admin approval), go online/offline, view assigned deliveries and update
delivery status.

- Main repository (source of truth): <https://github.com/Shri7ul/BD-Quickmart->
- Installer APKs / releases: <https://github.com/Shri7ul/BD-Quickmart-/releases/tag/v0.2.0>
- Detailed code guide: [`CODE_GUIDE.md`](CODE_GUIDE.md)
- Whole-system guide: <https://github.com/Shri7ul/BD-Quickmart-/blob/main/docs/CODE_GUIDE.md>

> **This repository is a read-only mirror.** Edit code only in the main
> monorepo (`rider-app/`); changes are synced here automatically.

## Features

- Rider registration and sign-in; new riders see a pending-approval screen
  until an admin approves the account.
- Session restore, silent token refresh, sign out.
- Dashboard with server-restored **online / offline** availability toggle.
- Assigned deliveries list and delivery screen: pickup (`PICKED_UP`) → out for
  delivery (`OUT_FOR_DELIVERY`) → delivered (`DELIVERED`) or failed delivery
  (`FAILED_DELIVERY`).
- Earnings screen derived from delivered orders.
- Bangla / English language switch (persisted).
- Profile screen with account details, language and runtime server URL override
  for physical-device testing.

## Tech stack

- Flutter / Dart 3 (`pubspec.yaml`, app version `0.2.0+3`)
- `go_router`, `provider` (`ChangeNotifier`), `dio` with single-flight token
  refresh
- `flutter_secure_storage` for tokens, `shared_preferences` for locale and
  server URL override
- Hand-written `AppLocalizations` (`bn`, `en`)
- Android application id `com.bdquickmart.rider_app`
- No maps, geolocation or push-notification plugins

## Run locally

Requirements: Flutter SDK (stable), Android SDK/emulator or a physical device,
and a running backend (see the main repo `docs/development/local-setup.md`).

```bash
cd rider-app
flutter pub get
flutter run --dart-define=API_BASE_URL=http://10.0.2.2:8080/api/v1 \
  --dart-define=WS_BASE_URL=ws://10.0.2.2:8080/ws/tracking \
  --dart-define=IS_DEVELOPMENT=true
```

`rider-app/.env.example` documents the same values for reference (Flutter reads
`--dart-define`, not `.env` automatically). On a physical device use your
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
    ├── assignments/          RiderApi, models, AssignmentsScreen
    ├── availability/         online/offline state model
    ├── dashboard/            DashboardScreen (availability toggle, summary)
    ├── delivery/             DeliveryScreen (status transitions)
    ├── earnings/             EarningsScreen
    └── profile/              ProfileScreen
test/                         widget and unit tests
```

## Notes and limitations

- Riders are assigned deliveries by an admin; there is no offer/accept flow.
- No maps, GPS/location tracking or push notifications.
- The WebSocket URL is configured but no WebSocket client is implemented.
- Earnings shows delivered order totals; there is no payout/commission model.
- Profile Vehicle/Documents tiles are inert placeholders.
