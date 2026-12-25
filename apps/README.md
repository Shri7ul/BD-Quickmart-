# BD QuickMart — Mobile APKs

The canonical distributable APKs and their manifest now live in
[`../installers/README.md`](../installers/README.md).

- `installers/BD-Quick-Mart-Customer-v0.1.0.apk` (release-signed, version 0.1.0+2)
- `installers/BD-Quick-Mart-Rider-v0.1.0.apk` (release-signed, version 0.1.0+2)
- Checksums: `installers/SHA256SUMS.txt`

The old debug-signed copies in this `apps/` directory are superseded and kept
only as legacy artifacts. This directory can be removed once the team confirms
nothing links to it; `installers/` is the single source of truth.

## Current verification (2026-12-25, Step 1)

| Component | Command | Result |
|---|---|---|
| Backend | `mvn -B clean verify` | 107 tests, 0 failures, 0 errors, 9 skipped (Testcontainers, Docker unavailable); BUILD SUCCESS |
| Customer app | `flutter analyze` / `flutter test` | No issues / 29 tests passed |
| Rider app | `flutter analyze` / `flutter test` | No issues / 20 tests passed |
| Admin web | `npm run lint` / `npm run build` | 0 warnings, 0 errors / build succeeded (no automated test runner) |
| Both APKs | `apksigner verify --print-certs` | Verified, release certificate SHA-256 `fec07902…86b0b2` |
