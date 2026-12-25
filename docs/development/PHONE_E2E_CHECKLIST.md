# Phone E2E Checklist — Step 1 Release APKs

Manual verification on a **real Android phone** using the release-signed APKs
in `installers/`. Use clearly prefixed test data (for example `QA-TEST-`) so
test records are easy to identify.

- Customer APK: `installers/BD-Quick-Mart-Customer-v0.1.0.apk`
- Rider APK: `installers/BD-Quick-Mart-Rider-v0.1.0.apk`
- Backend: `https://bd-quickmart.onrender.com/api/v1`
- Min Android: 7.0 (API 24)

Record `PASS` / `FAIL` and a screenshot or note for each step. Do not mark
M2.1–M2.3 as `VERIFIED` until this checklist passes on a real device.

## 0. Prerequisites

| # | Step | Expected result |
|---|---|---|
| 0.1 | Uninstall any older debug-signed BD QuickMart app from the phone. | Old app is removed; no signature-conflict error later. |
| 0.2 | Copy both APKs to the phone and verify checksums if possible (`SHA256SUMS.txt`). | Checksums match. |
| 0.3 | Enable **Install unknown apps** for the file manager/browser. | Setting is allowed. |
| 0.4 | Install the Customer APK, then the Rider APK. | Both install successfully; no "app not installed" error. |
| 0.5 | Open each app once. | App opens to the login screen in Bangla; no crash. |
| 0.6 | Prepare accounts (via Admin web or backend): an ACTIVE customer, an ACTIVE approved rider, and an admin account. Use `QA-TEST-` prefix for names/emails/phones. | Accounts exist and credentials are known. |
| 0.7 | Ensure at least one active category and one in-stock product (e.g. `QA-TEST-Product`) exist. | Product is visible in admin and customer catalog. |

## 1. Customer app — login, catalog, search + category

| # | Step | Expected result |
|---|---|---|
| 1.1 | Open Customer app, sign in with the `QA-TEST-` customer account. | Login succeeds; Home/catalog loads from production (no connection error). |
| 1.2 | Browse the catalog. | Products and categories load; out-of-stock items show "Out of stock" and cannot be added. |
| 1.3 | Search for `QA-TEST-` in the search box. | Matching product(s) shown; unrelated products hidden. |
| 1.4 | Select a category filter while a search term is active (search + category together). | Results contain only products in the selected category matching the search term (fix 1 verified). |
| 1.5 | Clear search, select a category. | Only products in that category are shown. |
| 1.6 | If an inactive category exists, check the customer category list. | Inactive and deleted categories are not shown (fix 2 verified). |

## 2. Customer app — wishlist

| # | Step | Expected result |
|---|---|---|
| 2.1 | Tap the heart icon on a product card or product detail. | Heart fills; item is saved to Wishlist. |
| 2.2 | Open the Wishlist tab. | Saved product appears with current price/stock status. |
| 2.3 | Kill and reopen the app, sign in again, open Wishlist. | Saved item persists (server-backed). |
| 2.4 | Tap **Move to cart** on the wishlist item. | Item is added to cart using current price/stock; wishlist entry is removed (or as configured by the screen). |
| 2.5 | Remove another wishlist item. | Item disappears from Wishlist. |

## 3. Customer app — cart, checkout (COD), order tracking

| # | Step | Expected result |
|---|---|---|
| 3.1 | Add an in-stock product to cart and open Cart. | Cart shows correct item, quantity, and total from server prices. |
| 3.2 | Increase/decrease quantity; try exceeding stock. | Quantity updates; cannot exceed available stock. |
| 3.3 | Checkout with **Cash on Delivery**, valid delivery address and phone. | Order is created successfully; confirmation/order detail appears. |
| 3.4 | Open Orders / order detail. | Order appears with status `PENDING` (or current status) and correct totals. |
| 3.5 | Pull to refresh / wait for polling on order detail. | Status refreshes from the server (polling fallback; no crash). |
| 3.6 | Open Orders list and test **Load more** if there are more orders. | Older orders load; Reorder shortcut is visible. |
| 3.7 | Tap **Reorder** on the order. | Preview shows current prices/stock; available items can be added to cart; unavailable items are flagged. |

## 4. Admin + Rider — approval, online state, delivery

| # | Step | Expected result |
|---|---|---|
| 4.1 | As admin (web), confirm the `QA-TEST-` rider is approved (ACTIVE). If testing a new rider, register in the Rider app first and confirm it shows the Pending screen. | Pending rider sees Pending screen; after approval it can access dashboard. |
| 4.2 | In Rider app, sign in as the approved rider. | Dashboard opens; **Offline** is shown initially if the rider has never gone online. |
| 4.3 | Toggle **Online** on the rider dashboard. | Switch turns on; "Online — ready for deliveries" is shown. |
| 4.4 | Force-close and reopen the Rider app, sign in again (or remain signed in). | Dashboard restores **Online** from the server instead of defaulting to Offline (fix 3 verified). |
| 4.5 | Toggle **Offline**, restart app, sign in again. | Dashboard shows **Offline** (server state restored). |
| 4.6 | Toggle **Online** again. | Rider is online. |
| 4.7 | As admin, confirm the customer's order and assign the `QA-TEST-` rider. | Order moves to `ASSIGNED`; rider sees it under Assigned/Active delivery. |
| 4.8 | In Rider app, open the assigned delivery and advance status: Pickup (`PICKED_UP`) → Out for delivery (`OUT_FOR_DELIVERY`) → **Delivered** (`DELIVERED`). | Each transition succeeds and is reflected in the app. |
| 4.9 | In Customer app, refresh/open the order detail. | Status shows `DELIVERED`; status history/timeline is updated. |

## 5. Language switch (both apps)

| # | Step | Expected result |
|---|---|---|
| 5.1 | Customer app → Profile → Language → select **English**. | UI switches to English immediately (labels/buttons change). |
| 5.2 | Force-close and reopen Customer app. | App starts in English (choice persisted). |
| 5.3 | Switch back to **বাংলা** and restart. | App starts in Bangla (choice persisted). |
| 5.4 | Rider app → Profile → Language → select **English**. | Rider UI switches to English immediately. |
| 5.5 | Force-close and reopen Rider app. | Rider app starts in English (choice persisted); repeat for Bangla if desired. |

## 6. Release build sanity

| # | Step | Expected result |
|---|---|---|
| 6.1 | On the phone, confirm the app reaches `https://bd-quickmart.onrender.com` (catalog/login work over cellular/Wi-Fi). | No connection errors; HTTPS works. |
| 6.2 | Confirm there is no "debug" warning/banner and the app is release-signed. | Normal release UI; install accepted with release key. |
| 6.3 | Confirm wishlist, order history, reorder and low-stock admin page are reachable after deployment. | Features work against production; M2.1–M2.3 can then be marked `VERIFIED`. |

## Result summary

- Device model / Android version: ______________________
- Customer APK SHA-256 verified: ☐ yes ☐ no
- Rider APK SHA-256 verified: ☐ yes ☐ no
- Overall: ☐ PASS ☐ FAIL
- Notes / defects found: ______________________________
