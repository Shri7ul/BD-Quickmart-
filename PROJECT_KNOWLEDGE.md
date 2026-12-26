# BD QuickMart — Project Knowledge Base

> Source-verified technical reference for the entire repository.
> Repository root: `D:\Versity\263\SWE lab\BD-Quickmart-` · inspected at commit `a9741ba` (branch `main`).
>
> **How this document was produced:** by direct inspection of the repository (directory
> listings, source files, configuration, migrations, tests, deployment manifests) plus a
> small number of **read-only** live HTTP checks against the production backend. Where
> something could not be verified, it is explicitly labelled. Nothing in this document
> is taken from plans or assumed architecture. No application source, configuration or
> deployment state was modified while producing it.

---

## 0. Verification scope and limits

| Category | What was inspected / verified |
|---|---|
| Repository tree | All non-generated source files under `backend/`, `customer-app/lib/`, `rider-app/lib/`, `admin-web/src/`, `docs/`, `infrastructure/`, root config, `apps/` |
| Backend behaviour | Source reading plus executed test suite: `mvn -B clean verify` → **100 tests**, 0 failures/errors, 9 skipped, BUILD SUCCESS (78 at Phase 1 baseline; +4 M2.1; +8 M2.2; +10 M2.3) |
| Flutter behaviour | Source reading plus executed `flutter analyze` / `flutter test` for both apps (customer **27 passed**, rider 16 passed; both analyze clean). Customer was 18 at Phase 1 baseline; +4 M2.1; +5 M2.2 |
| Admin web behaviour | Source reading plus `npm run lint` (0 warnings/errors) and `npm run build` (success) |
| Live production | `GET /actuator/health/liveness` → 200; `GET /api/v1/health` → 200 with `database: UP`; `/v3/api-docs` contains 34 admin/customer/rider paths; CORS preflight from `https://bdquickmart.vercel.app` → 200 with exact-origin headers |

**Not verified (and why):**
- No authenticated live API call was made (no production credentials are available in this environment), so live order/catalog data and the deployed effect of the latest catalog fix were **not** confirmed end-to-end.
- No production database query was executed (the only `.env` in the repo points at a local host; there is no `psql` client or PostgreSQL driver in the environment). Schema statements below are verified against migration SQL and JPA entities, not against the live database.
- No physical Android device test was performed; APKs were built and string-verified for the baked-in API host.
- Admin web has **no automated tests** (no test script, no test files) — status is based on build/lint plus source inspection.

---

## 1. What is BD QuickMart?

BD QuickMart is a hyperlocal quick-commerce platform with **four clients and one shared backend**:

- a **customer Android app** (browse catalog, cart, cash-on-delivery checkout, order tracking),
- a **rider Android app** (go online, receive assigned deliveries, move them to delivered),
- an **admin web console** (catalog, inventory, orders, rider approval, dashboard, analytics), and
- a **Spring Boot REST backend** backed by **Supabase PostgreSQL**, deployed as a Docker web service.

All business data lives in PostgreSQL. Authentication is stateless JWT with rotating refresh tokens and six fixed roles. The backend owns all pricing and stock decisions; clients never send prices and never mutate stock directly.

### 1.1 Architecture at a glance

```mermaid
flowchart TB
    subgraph Clients
        CU["Customer Flutter app<br/>com.bdquickmart.customer_app"]
        RI["Rider Flutter app<br/>com.bdquickmart.rider_app"]
        AD["Admin web (React/Vite)<br/>https://bdquickmart.vercel.app"]
    end

    subgraph Backend["Backend — https://bd-quickmart.onrender.com (Render, Docker)"]
        SEC["Spring Security<br/>JWT filter + CORS + RBAC"]
        CTL["Controllers<br/>/api/v1/{auth,customer,rider,admin}"]
        SVC["Services<br/>AuthService / CatalogService / InventoryService / OrderService / RiderService"]
        REPO["Spring Data JPA repositories"]
        WS["/ws/tracking<br/>NoopTrackingHandler (transport only)"]
    end

    DB[("Supabase PostgreSQL<br/>V1 auth + V2 commerce schema")]

    CU -->|HTTPS JSON| SEC
    RI -->|HTTPS JSON| SEC
    AD -->|HTTPS JSON| SEC
    SEC --> CTL --> SVC --> REPO --> DB
    CU -.->|WS handshake, no data| WS
    AD -.->|VITE_* at build time| AD
```

**Communication rules (verified in `SecurityConfig`, `WebConfig`, clients):**
- All REST calls use `https://bd-quickmart.onrender.com/api/v1` in production (admin via Vercel `vercel.json`; Flutter via compile-time `--dart-define`).
- CORS uses an **exact origin list** with credentials enabled (`WebConfig`); the exact admin origin is a default in `application.yml`.
- Every API response uses a single envelope `{ success, code, message, data, path, timestamp, traceId }`.
- Clients unwrap `data`: a `Map` is returned directly, a `List` stays under `data` (see `ApiClient._unwrap` in both Flutter apps and `unwrap` in admin `lib/api/client.ts`).

---

## 2. Technology stack (actual, with versions from manifests)

| Layer | Technology | Where declared / verified |
|---|---|---|
| Backend runtime | Java 21, Spring Boot **3.5.6** | `backend/pom.xml` (`java.version`, parent) |
| Build | Maven, `spring-boot-maven-plugin`, **Flyway Maven plugin 11.7.2** | `backend/pom.xml` |
| REST/API | Spring MVC, Bean Validation, springdoc-openapi **2.8.13** (`/v3/api-docs`, `/swagger-ui.html`) | `pom.xml`, `OpenApiConfig.java` |
| Security | Spring Security, jjwt **0.12.6** (HS256), BCrypt | `pom.xml`, `SecurityConfig`, `JwtService`, `JwtConfig` |
| Persistence | Spring Data JPA/Hibernate, PostgreSQL driver **42.7.7**, HikariCP | `pom.xml`, `application.yml` |
| Database | Supabase PostgreSQL, Flyway migrations V1 + V2 (applied out-of-band) | `db/migration/*.sql` |
| Realtime | Spring WebSocket (`/ws/tracking`) with a no-op handler | `WebSocketConfig`, `NoopTrackingHandler` |
| Observability | Spring Actuator (`health/liveness`, `health/readiness`, info, metrics), `X-Trace-Id` filter | `application.yml`, `TraceIdFilter` |
| Customer/Rider apps | Flutter **3.35.1** / Dart **3.9.0**, `go_router ^14.6.2`, `dio ^5.7.0`, `provider ^6.1.5`, `flutter_secure_storage ^9.2.2`, `shared_preferences ^2.5.5`, `logger ^2.5.0` | both `pubspec.yaml` |
| Admin web | React **19.3.1**, TypeScript **~7.0.2**, Vite **8.3.6**, react-router-dom **7.18.5**, axios **1.21**, oxlint **1.90** | `admin-web/package.json` |
| Hosting | Render (Docker web service), Vercel (static Vite SPA), Supabase (DB) | `render.yaml`, `backend/Dockerfile`, `admin-web/vercel.json` |
| Tests | JUnit 5 + MockMvc + H2 (PostgreSQL mode) + Testcontainers PostgreSQL; `flutter_test`; **no admin test framework** | `backend/pom.xml`, `src/test/`, both `pubspec.yaml`, `admin-web/package.json` |
| CI/CD | **None in repository** (no `.github`, GitLab CI, Jenkins or Azure Pipelines config found) | repository-wide search |

---

## 3. Repository structure

| Path | Purpose |
|---|---|
| `backend/` | Spring Boot service: source, resources, Flyway SQL, Dockerfile, Maven build, logs (ignored artifacts under `target/`) |
| `customer-app/` | Customer Flutter app: `lib/`, `test/`, `android/`, `ios/`, `dart-defines/`, `.env.example` |
| `rider-app/` | Rider Flutter app, same shape |
| `admin-web/` | React/TypeScript admin console, Vite/Vercel config |
| `docs/` | architecture, database schema, deployment, progress, environment and local setup docs |
| `infrastructure/` | PostgreSQL role/verify templates and **legacy MySQL** SQL templates (historical, not used by runtime) |
| `apps/` | **Current** release APKs + README (built 2026-11-21, live-host verified) |
| `installers/` | Older ~166 MB installer APKs from 2026-11-12 — stale; superseded by `apps/` |
| `ai/` | Only `README.md` (AI/ML is out of scope and `AI_ENABLED=false`) |
| `hj/` | Stray compiled Hibernate `.class` files — not source, safe to ignore |
| `.tooling/`, `.puku-cli/` | Local tooling settings; not part of the application |
| Root files | `README.md`, `plan.md`, feature-list doc, `render.yaml`, `.env`/`.env.example`, `.gitignore`, `start-backend.ps1`, `LICENSE` |

**Important root config:** `.gitignore` excludes `*.apk`, so the release binaries in `apps/` are intentionally untracked; `apps/README.md` is tracked.

---

## 4. Backend deep analysis

### 4.1 Entry point and layering

`backend/src/main/java/com/bdquickmart/BdQuickMartApplication.java` is the Spring Boot entry point. `META-INF/spring.factories` registers `DatabaseUrlEnvironmentPostProcessor`, which parses `SUPABASE_DATABASE_URL` (or a generic `DATABASE_URL`) into datasource properties before the context starts.

Layering is conventional and consistent:

```
Controller (REST, @Valid, ApiResponse envelope)
   → Service (@Transactional, business rules)
      → Repository (Spring Data JPA; pessimistic locks where needed)
         → Entity (JPA mapping to Flyway-owned tables)
```

Cross-cutting concerns: `common/api` (envelope + codes), `common/exception/GlobalExceptionHandler` (one JSON error path), `common/util/TraceIdFilter` (`X-Trace-Id` header + MDC), `config/*` (security, CORS, JWT, OpenAPI, WebSocket, bootstrap, database URL).

### 4.2 Authentication, JWT and RBAC

**Auth endpoints** (`AuthController`, `AuthService`):
- `POST /auth/register` — only `CUSTOMER` or `RIDER`; riders become `PENDING`.
- `POST /auth/login` — identifier is email **or** phone; BCrypt check; disabled/rejected blocked; pending riders may log in but cannot use the rider API.
- `POST /auth/refresh` — rotates the refresh token; reuse of a revoked token revokes the whole family; all failures collapse to one generic 401.
- `POST /auth/logout` — revokes all live refresh tokens for the user.
- `GET /auth/me` — profile projection (never includes password hash).

**JWT** (`JwtService`, `JwtConfig`): HS256; claims `sub` = public id, `iss`, `iat`, `exp`, `jti`, plus private `purpose` (`access|refresh`), `role`, `familyId` (refresh only). Default access TTL 900 s, refresh TTL 604800 s. Only SHA-256 hashes of refresh tokens are stored. A missing secret is fatal outside test/dev profiles (ephemeral key only with `JWT_ALLOW_EPHEMERAL_DEV_KEY=true` or test/dev profile).

**Filter** (`JwtAuthenticationFilter`): skips `OPTIONS`, actuator, docs, `/ws/`, and `/api/v1/health`. Validates the bearer token, then **rebuilds authorities from the database row on every request**, so role/status changes take effect immediately. Authorities:
- `ROLE_<ROLE>` for every user;
- `PERM_RIDER_ACTIVE` only for ACTIVE riders;
- `PERM_APPROVE_RIDERS` for ADMIN and SUPER_ADMIN;
- `PERM_PROVISION_PRIVILEGED` for SUPER_ADMIN only.

**Security rules** (`SecurityConfig`, in order): `OPTIONS /**` and health/actuator/docs/swagger/ws permitted; `POST /auth/register|login|refresh` permitted; `/auth/me|logout` authenticated; `/customer/**` requires `ROLE_CUSTOMER`; `/rider/**` requires `PERM_RIDER_ACTIVE`; `GET /admin/ping` requires one of the four privileged roles; `/admin/riders/**` requires `PERM_APPROVE_RIDERS`; `POST /admin/users/provision` requires `PERM_PROVISION_PRIVILEGED`; all other `/admin/**` require one of the four privileged roles; everything else authenticated. CSRF, HTTP Basic and form login are disabled; stateless sessions.

**Roles** (`UserRole`): `CUSTOMER`, `RIDER`, `ADMIN`, `SUPER_ADMIN`, `STORE_MANAGER`, `INVENTORY_OPERATOR`. Public self-registration is limited to the first two; the rest are provisioned by a SUPER_ADMIN. No `RoleHierarchy` and no `@PreAuthorize` — all authorization is expressed as literal authorities so 401/403 share one JSON path.

### 4.3 Error handling and response envelope

`ApiResponse<T>` fields: `success`, `code`, `message`, `data`, `path`, `timestamp`, `traceId`. `ApiCode` values: `BDQM-0000` success, `0400` validation, `0401` unauthorized, `0402` invalid credentials, `0403` forbidden, `0404` not found, `0409` conflict, `0410` token invalid, `0411` token expired, `0412` account disabled, `0422` unprocessable, `0500` internal, `0503` unavailable.

`GlobalExceptionHandler` maps: not found → 404; business rule → **422**; validation/malformed body → 400; auth failures → 401; access denied → 403; duplicate/data-integrity → 409; unexpected → 500 with a generic message (stack trace logged, not returned).

### 4.4 API reference

All paths below are prefixed `/api/v1`. **B** = Bearer access token required; role in parentheses is the additional authority requirement.

**Auth (`modules/auth/AuthController`)**

| Method | Endpoint | Access | Purpose | Request | Response |
|---|---|---|---|---|---|
| POST | `/auth/register` | public | Register customer/rider | `RegisterRequest` | 201 `UserResponse` |
| POST | `/auth/login` | public | Login by email or phone | `LoginRequest{identifier,password}` | `AuthResponse` |
| POST | `/auth/refresh` | public | Rotate refresh token | `RefreshRequest{refreshToken}` | `AuthResponse` |
| POST | `/auth/logout` | B | Revoke refresh tokens | — | `Void` |
| GET | `/auth/me` | B | Current profile | — | `UserResponse` |

**Customer (`modules/customer/`)**

| Method | Endpoint | Access | Purpose | Response |
|---|---|---|---|---|
| GET | `/customer/ping` | B (`ROLE_CUSTOMER`) | Role probe | map |
| GET | `/customer/categories` | B | Active categories | `List<CategoryResponse>` |
| GET | `/customer/products` | B | Live + available products (`search`, `categoryId` params); stock is reported, **not** filtered | `List<ProductResponse>` |
| GET | `/customer/products/{publicId}` | B | Product detail (including out-of-stock) | `ProductResponse` |
| POST | `/customer/checkout` | B | Atomic COD checkout | 201 `OrderResponse` |
| GET | `/customer/orders` | B | Own orders (newest first) | `List<OrderResponse>` |
| GET | `/customer/orders/page?page=&size=` | B | Paged own orders (`size` 1–50, default 10); added in M2.1, legacy list unchanged | `OrderPageResponse{content,page,size,totalElements,totalPages,last}` |
| GET | `/customer/orders/{publicId}` | B | Own order only | `OrderResponse` |
| POST | `/customer/orders/{publicId}/reorder` | B | Reorder preview from **current** price/availability/stock; read-only, no order created (M2.1) | `ReorderResponse{sourceOrderPublicId,totalItems,reorderableItems,items[]}` |
| POST | `/customer/wishlist` | B | Idempotent save of a product (no duplicates); unavailable/deleted rejected, out-of-stock allowed (M2.2) | 201 `WishlistItemResponse` |
| GET | `/customer/wishlist` | B | Own wishlist with CURRENT price/availability/stock + counts (M2.2) | `WishlistResponse{items[],totalItems,availableItems}` |
| DELETE | `/customer/wishlist/{productPublicId}` | B | Remove own entry (works even after soft delete) (M2.2) | `Void` |
| POST | `/customer/wishlist/{productPublicId}/move-to-cart?remove=` | B | CURRENT-price/stock validated cart line, quantity clamped to stock; `remove=true` (default) clears the entry; no stock reserved (M2.2) | `WishlistCartLineResponse{product,quantity,unitPrice,lineTotal,stockQuantity}` |

**Admin catalog (`modules/admin/AdminCatalogController`)**

| Method | Endpoint | Purpose | Request / Response |
|---|---|---|---|
| GET | `/admin/categories?activeOnly=` | List categories | `List<CategoryResponse>` |
| GET | `/admin/categories/{publicId}` | Category detail | `CategoryResponse` |
| POST | `/admin/categories` | Create | `CategoryRequest` → 201 |
| PUT | `/admin/categories/{publicId}` | Update | `CategoryRequest` |
| DELETE | `/admin/categories/{publicId}` | Soft delete (blocked if in use) | `Void` |
| GET | `/admin/products?search=&categoryId=&availableOnly=` | List all non-deleted products | `List<ProductResponse>` |
| GET | `/admin/products/{publicId}` | Product detail | `ProductResponse` |
| POST | `/admin/products` | Create; also creates inventory row with **0** stock | `ProductRequest` → 201 |
| PUT | `/admin/products/{publicId}` | Update | `ProductRequest` |
| DELETE | `/admin/products/{publicId}` | Soft delete | `Void` |

**Admin inventory (`AdminInventoryController`)**

| Method | Endpoint | Purpose | Request / Response |
|---|---|---|---|
| GET | `/admin/inventory` | All stock rows | `List<InventoryResponse>` |
| GET | `/admin/inventory/{productPublicId}` | One stock row | `InventoryResponse` |
| GET | `/admin/inventory/{productPublicId}/history` | Adjustment audit | `List<AdjustmentResponse>` |
| GET | `/admin/inventory/low-stock?search=&status=` | M2.3: products at/below persisted threshold; `status` = LOW / OUT_OF_STOCK / ALL; derived state, no alert rows | `LowStockResponse{items[],totalItems,lowCount,outOfStockCount}` |
| PUT | `/admin/inventory/{productPublicId}/stock` | Absolute set | `StockUpdateRequest{quantityOnHand,reorderThreshold}` |
| PUT | `/admin/inventory/{productPublicId}/threshold` | M2.3: threshold-only update (stock + audit untouched) | `ThresholdUpdateRequest{reorderThreshold}` → `InventoryResponse` |
| POST | `/admin/inventory/{productPublicId}/adjust` | Relative delta | `StockAdjustmentRequest{delta,reason}` |

**Admin orders / dashboard (`AdminOrderController`)**

| Method | Endpoint | Purpose |
|---|---|---|
| GET | `/admin/orders` | All orders newest first |
| GET | `/admin/orders/{publicId}` | Order detail (privileged) |
| POST | `/admin/orders/{publicId}/status` | Admin-side status transition |
| POST | `/admin/orders/{publicId}/assign` | Assign approved active rider |
| GET | `/admin/orders/assignments/available` | Orders in `READY_FOR_PICKUP` |
| GET | `/admin/dashboard/summary` | Live counters |

**Admin riders (`AdminRiderController`, requires `PERM_APPROVE_RIDERS`)**

| Method | Endpoint | Purpose |
|---|---|---|
| GET | `/admin/riders` | All riders + online flag |
| GET | `/admin/riders/eligible` | ACTIVE riders + online flag |
| GET | `/admin/riders/pending` | PENDING applications |
| POST | `/admin/riders/{publicId}/approve` | Set ACTIVE |
| POST | `/admin/riders/{publicId}/reject` | Set REJECTED |

**Admin users / probes / health**

| Method | Endpoint | Access | Purpose |
|---|---|---|---|
| POST | `/admin/users/provision` | `PERM_PROVISION_PRIVILEGED` | Create privileged account |
| GET | `/admin/ping`, `/customer/ping`, `/rider/ping` | respective role | Authorization probes |
| GET | `/api/v1/health` | public | Liveness + bounded DB probe (always 200 while app is up) |
| GET | `/actuator/health/liveness` | public | Probe used by Render |
| GET | `/actuator/health/readiness` | public | Readiness; includes `db`, may return 503 |
| GET | `/v3/api-docs`, `/swagger-ui.html` | public | OpenAPI / Swagger UI |

**Rider (`modules/rider/RiderController`)**

| Method | Endpoint | Purpose | Request / Response |
|---|---|---|---|
| POST | `/rider/availability` | Persist online/offline | `AvailabilityRequest{online}` → `Void` |
| GET | `/rider/orders/assigned` | Orders assigned to me | `List<OrderResponse>` |
| GET | `/rider/orders/{publicId}` | One assigned order | `OrderResponse` |
| POST | `/rider/orders/{publicId}/status` | Pickup/delivery transition | `StatusUpdateRequest{status,note}` → `OrderResponse` |

**Key request/response DTO fields (from records):**
`ProductRequest(name, description, sku, categoryId, basePrice, discountPrice, imageUrl, available)`; `ProductResponse(publicId, name, description, sku, categoryId, categoryName, basePrice, discountPrice, effectivePrice, imageUrl, available, stockQuantity, inStock)`; `CategoryRequest(name, description, imageUrl, active)`; `CheckoutRequest(idempotencyKey, items, deliveryAddress, contactPhone, notes, paymentMethod)`; `CartItemRequest(productPublicId, quantity)`; `DashboardSummaryResponse(totalOrders, pendingOrders, revenue, activeRiders, lowStockItems, recentOrders)`; `OrderResponse(publicId, status, subtotalAmount, discountAmount, deliveryFee, totalAmount, paymentMethod, deliveryAddress, contactPhone, notes, customerPublicId, customerName, riderPublicId, riderName, items, events, createdAt, updatedAt)`.

### 4.5 Module inventory and status

| Module (package) | What exists | Status |
|---|---|---|
| `auth` | Controller, service, JWT service/filter, refresh-token entity/repo, DTOs, exceptions | IMPLEMENTED and tested (23 auth integration tests) |
| `user` | Entity, repository, mapper, role/status enums, `UserResponse` | IMPLEMENTED |
| `catalog` | Category/Product entities + repos, `CatalogService`, DTOs | IMPLEMENTED |
| `inventory` | Entity/repo (pessimistic lock), adjustment entity/repo, service, DTOs | IMPLEMENTED |
| `order` | Entities/repos, authoritative `OrderService`, `OrderStatus` state machine, DTOs | IMPLEMENTED |
| `rider` | Availability entity/repo, `RiderService`, `RiderController` | IMPLEMENTED (no GPS/location module) |
| `admin` | Catalog, inventory, order, rider-approval, user-provisioning controllers | IMPLEMENTED |
| `customer` | Catalog and order controllers | IMPLEMENTED |
| `ai`, `analytics`, `cart`, `delivery`, `notification`, `payment`, `product`, `store`, `tracking` | `package-info.java` files containing **only a package declaration** | NOT IMPLEMENTED (reserved namespaces; analytics is actually served by `OrderService.dashboard()`) |
| `common` | API envelope/codes, exception handler, trace filter, health controller | IMPLEMENTED |

**Business rules verified in services:**
- **Pricing is authoritative**: `OrderService.checkout` computes prices from `ProductEntity.effectivePrice()`; the client sends only product public IDs and quantities.
- **Idempotency**: `orders.idempotency_key` is UNIQUE; a retry with the same key returns the original order, and a key belonging to another customer is rejected.
- **Stock consistency**: `InventoryRepository.findByProductIdForUpdate` uses `@Lock(PESSIMISTIC_WRITE)` → `SELECT ... FOR UPDATE`; deduction, order insert and audit write occur in the same transaction.
- **Delivery fee** ৳40.00, waived when subtotal ≥ ৳1000.00; payment method `COD` only.
- **Cancellation restores stock once** (only when moving from a non-terminal state to a cancellation state).
- **Rider assignment** only for `CONFIRMED` or `READY_FOR_PICKUP` orders, only ACTIVE riders, and rejects a rider who already has an active assignment.
- **Out-of-stock products remain visible** in the customer catalog with `inStock=false` (fixed in commit `a9741ba`); checkout still rejects them.
- **Product creation starts with zero stock**; admin must set stock in Inventory for a product to be orderable.

---

## 5. Database knowledge

**Engine:** PostgreSQL (Supabase). Three Flyway migrations, applied **out of band** by `mvn -B flyway:migrate` with DDL-capable credentials; the runtime app role is DML-only and `spring.flyway.enabled=false` by default. `spring.jpa.hibernate.ddl-auto=none` (tests use `create-drop` on H2). All timestamps are `TIMESTAMPTZ` (UTC instants; presentation Asia/Dhaka). Money is `NUMERIC(12,2)`. Internal IDs are `BIGINT IDENTITY`; external IDs are application-generated UUID v4 strings in `VARCHAR(36)`.

### 5.1 Tables

| Table | Purpose | Important columns | Relationships / constraints |
|---|---|---|---|
| `users` | All accounts | `public_id`, `email`, `phone`, `password_hash`, `full_name`, `role`, `status`, soft-delete/version/audit | UNIQUE public_id/email/phone plus `lower(email)`/`lower(phone)` unique indexes; CHECK role (6 values) and status (ACTIVE/PENDING/REJECTED/DISABLED) |
| `refresh_tokens` | Rotating refresh-token hashes | `token_hash` (SHA-256 hex), `family_id`, `user_id`, `expires_at`, `revoked_at`, `replaced_by_hash` | FK → users (RESTRICT); family/live partial indexes; replay revokes family |
| `categories` | Product categories | `public_id`, `name`, `is_active`, audit/soft-delete | UNIQUE public_id/name; partial active index |
| `products` | Sellable products | `public_id`, `name`, `sku`, `category_id`, `base_price`, `discount_price`, `image_url`, `is_available` | FK → categories (SET NULL); UNIQUE public_id/sku; price CHECKs |
| `inventory` | One stock row per product | `product_id`, `quantity_on_hand` (default 0), `reorder_threshold` (default 5), `version` | FK → products (RESTRICT); UNIQUE product_id; CHECK quantity ≥ 0; low-stock index |
| `inventory_adjustments` | Immutable stock audit | `public_id`, `product_id`, `delta`, `quantity_after`, `reason`, `reference` | FK → products (RESTRICT); reason ∈ INITIAL/ADMIN_ADJUSTMENT/ORDER_PLACED/ORDER_CANCELLED (INITIAL currently unused) |
| `orders` | Orders | `public_id`, `idempotency_key`, `customer_id`, `rider_id`, `status`, `payment_method`, amounts, delivery fields, timestamps | UNIQUE public_id/idempotency_key; FKs → users; CHECK 11 statuses, COD-only, non-negative totals |
| `order_items` | Price/name snapshot per line | `order_id`, `product_id`, `product_public_id`, `product_name`, `unit_price`, `quantity`, `line_total` | FKs → orders (CASCADE) and products (RESTRICT); CHECK qty > 0 |
| `order_status_events` | Immutable lifecycle audit | `order_id`, `public_id`, `from_status`, `to_status`, `note`, `created_at` | FK → orders (CASCADE); UNIQUE public_id |
| `rider_availability` | Online/offline per rider | `user_id` (PK), `online`, `updated_at` | FK → users (CASCADE) |
| `wishlists` | Per-customer saved products (M2.2) | `public_id`, `user_id`, `product_id`, `created_at` | UNIQUE public_id and `(user_id, product_id)` (prevents duplicates); FKs → users (CASCADE) and products (CASCADE hard-delete backstop; soft-delete keeps the row); index `(user_id, created_at DESC)` |

### 5.2 ER diagram

```mermaid
erDiagram
    users ||--o{ refresh_tokens : "has"
    users ||--o{ orders : "customer"
    users ||--o| rider_availability : "rider online state"
    users ||--o{ orders : "rider (nullable)"
    users ||--o{ wishlists : "saves (M2.2)"
    categories ||--o{ products : "groups"
    products ||--|| inventory : "stock"
    products ||--o{ inventory_adjustments : "audit"
    products ||--o{ order_items : "snapshot"
    products ||--o{ wishlists : "saved in (M2.2)"
    orders ||--|{ order_items : "contains"
    orders ||--|{ order_status_events : "history"
```

### 5.3 Migration history and seeding

- `V1__init_auth_schema.sql` — fresh PostgreSQL auth schema; no legacy MySQL data migrated. Deliberately case-insensitive **but not accent-insensitive** uniqueness (functional `lower()` indexes).
- `V2__commerce_schema.sql` — Phase 1 commerce schema.
- `V3__wishlist_schema.sql` — Phase 2 M2.2: `wishlists` table with a UNIQUE `(user_id, product_id)` pair and FKs to users/products; **must be applied to the production database before the wishlist endpoints work**.
- `V4__inventory_low_stock.sql` — Phase 2 M2.3: no new threshold column (V2 already persists `reorder_threshold INTEGER NOT NULL DEFAULT 5` with `CHECK >= 0` and `idx_inventory_low`); adds a partial index `idx_inventory_low_stock_active` for alert-state rows and the `low_stock_products` view as the single SQL definition of the derived state (excludes soft-deleted products). **No alert table is created** — low stock is a derived state, so no duplicate/repeated alerts are possible and replenishment resolves automatically. **Must be applied to the production database** for the index/view to exist; the API itself works from the V2 column alone.
- Structural SQL tests: `FlywayMigrationSqlTest` (V1), `V2CommerceMigrationSqlTest` (V2), `V3WishlistMigrationSqlTest` (V3), `V4InventoryLowStockSqlTest` (V4); real-PostgreSQL Testcontainers tests `PostgresMigrationIntegrationTest` are **skipped when Docker is unavailable** (9 skips in this environment).
- **No seed data** in migrations. The only bootstrap process is opt-in `AdminBootstrapRunner` (`APP_BOOTSTRAP_ADMIN_ENABLED=true`) which creates one `SUPER_ADMIN` with all fields supplied via environment; it is concurrency-safe via unique constraints and must be disabled again after use.

---

## 6. Customer Flutter app

### 6.1 Bootstrap, state and navigation

`lib/main.dart` creates `PrefsKeyValueStore` → `ServerConfig` (loads persisted override) → `ApiClient` → `AuthApi` → `AuthController(allowedRole: 'CUSTOMER')` → `auth.attach()` + `bootstrap()` → `CartController(prefs)` + `restore()` → `WishlistController(WishlistApi(apiClient))` (loads only when `auth.status == authenticated`) → `CustomerApp`. `lib/app/app.dart` provides `AuthController`, `ServerConfig`, `ApiClient`, `CartController` and `WishlistController` through `MultiProvider`.

`lib/core/router/app_router.dart`: routes `/` (splash), `/login`, `/register`, `/pending`, `/home`, `/home/products`, `/home/products/:publicId`, `/home/cart`, `/home/wishlist` (M2.2), `/home/checkout`, `/home/orders`, `/home/orders/:publicId`, `/home/orders/:publicId/reorder` (M2.1), `/home/profile`. `CustomerNav` now has 6 destinations (Home, Products, Cart, Wishlist, Orders, Profile). A single `redirect` driven by `auth.status` enforces unknown → splash, unauthenticated → login, pending → pending, authenticated → home.

`ApiClient` reads `ServerConfig.baseUrl` on **every request** (runtime override from login screen takes effect immediately), injects `Authorization: Bearer …`, performs a single-flight silent refresh on 401 (skipping `/auth/` paths) and retries once. `ApiClient._unwrap` returns `body['data']` when it is a map, otherwise the whole envelope — callers read list payloads via `body['data']`. M2.2 added an optional `queryParameters` argument to `ApiClient.post` (backward-compatible) so the move-to-cart `remove` flag is sent as a real query parameter.

### 6.2 Screen reference

| Screen | File | Purpose | API dependencies | Navigation |
|---|---|---|---|---|
| Splash | `features/auth/presentation/splash_screen.dart` | Session restore message | — | redirect |
| Login | `features/auth/presentation/login_screen.dart` | Identifier/password, server-URL override dialog | `POST /auth/login` | → `/register`, `/home` |
| Register | `features/auth/presentation/register_screen.dart` | Name/email/phone/password | `POST /auth/register`, then login | → `/home` |
| Pending | `features/auth/presentation/pending_screen.dart` | Re-check approval / sign out | `POST /auth/refresh`, `POST /auth/logout` | rider-oriented, shared |
| Home | `features/home/presentation/home_screen.dart` | Categories chips, search, up to **6** products, cart badge, pull-to-refresh; each `ProductCard` has a wishlist heart (M2.2) | `GET /customer/categories`, `/customer/products`, `WishlistController` | → products/cart/wishlist/detail |
| Products | `features/products/presentation/products_screen.dart` | Full catalog, search, category dropdown, client-side sort, refresh | same catalog endpoints | → `/home/products/:publicId` |
| Product detail | `features/products/presentation/product_detail_screen.dart` | Price, stock, add-to-cart, save/unsave wishlist toggle (M2.2) | `GET /customer/products/{id}`, `WishlistController` | → cart |
| Cart | `features/cart/presentation/cart_screen.dart` | Quantities, totals, proceed | local `CartController` | → `/home/checkout` |
| Checkout | `features/cart/presentation/checkout_screen.dart` | Address/phone validation, idempotency key, place COD order, revalidate stock/prices | `GET /customer/products`, `POST /customer/checkout` | → order detail |
| Orders | `features/orders/presentation/orders_screen.dart` | Paged order history (date, item count, total, status, Reorder shortcut, "Load more") + detail with **5-second polling**, prices, delivery details, progress timeline | `GET /customer/orders/page`, `/customer/orders`, `/customer/orders/{id}` | → detail, → reorder |
| Reorder | `features/orders/presentation/reorder_screen.dart` (M2.1) | Per-item current price/stock, partial-reorder feedback, "add available to cart" | `POST /customer/orders/{id}/reorder`, local `CartController.add` | → cart |
| Wishlist | `features/wishlist/presentation/wishlist_screen.dart` (M2.2) | Saved products with CURRENT price/stock/status, "Move to cart" (enabled only when `AVAILABLE`), remove, pull-to-refresh, loading/empty/error+retry | `GET/POST/DELETE /customer/wishlist`, `POST /customer/wishlist/{id}/move-to-cart`, local `CartController.add` | → products (empty state), → cart |
| Profile | `features/profile/presentation/profile_screen.dart` | User card, sign out; language radios are currently non-functional | `POST /auth/logout` | sign out → login |

**Models:** `core/config/app_config.dart` (dart-defines), `features/catalog/domain/catalog_models.dart` (`CategoryModel`, `ProductModel` including `inStock`/`stockQuantity`), `features/orders/domain/order_models.dart`, `features/auth/models/*`. M2.1 added `OrderPageModel`, `ReorderModel`, `ReorderItemModel` (embedded live `ProductModel` + `reasonLabel`), and `OrderModel.formattedCreatedAt`. M2.2 added `features/wishlist/domain/wishlist_models.dart` (`WishlistItemModel` with `canAddToCart`/`statusLabel`/`formattedAddedAt`, `WishlistModel`, `WishlistCartLineModel` embedding a current `ProductModel`).

**Wishlist state** (`features/wishlist/state/wishlist_controller.dart`, M2.2): a `ChangeNotifier` mirroring the server's saved-product IDs for card/detail heart icons. `load()` refreshes from `GET /customer/wishlist` and keeps the last known IDs on failure; `toggle(id)` calls add/remove, updates the set and rethrows errors for UI feedback. The server is authoritative; `WishlistScreen` always reloads on entry. `features/wishlist/data/wishlist_api.dart` wraps the four endpoints.

**Cart rules** (`features/cart/state/cart_controller.dart`): persisted JSON key `bdqm.cart.v1`; ignores out-of-stock products; clamps quantity to stock; recomputes subtotal/discount/delivery (৳40, free ≥ ৳1000); `revalidate(freshProducts)` blocks checkout on missing products, changed prices or insufficient stock; sends only `{productPublicId, quantity}`.

**Idempotency** (`features/orders/data/order_api.dart:43`): `newIdempotencyKey()` builds a UUID-v4-shaped string using `dart:math Random` (8-4-43-a3-12 hex groups). It is generated once per `CheckoutScreen` instance.

**Tracking:** order detail polls the authoritative endpoint every 5 s (`Timer.periodic`), because the backend WebSocket handler is transport-only. Pull-to-refresh exists on home, products, orders and detail.

### 6.3 Build and configuration

`pubspec.yaml`: `customer_app`, version `0.1.0+1`, SDK ^3.9.0; dependencies `go_router`, `dio`, `provider`, `flutter_secure_storage`, `shared_preferences`, `logger`. `android/app/build.gradle.kts`: applicationId `com.bdquickmart.customer_app`; release uses the **debug** signing config (no production keystore). `dart-defines/production.json.example`: `IS_DEVELOPMENT=false`, `API_BASE_URL=https://bd-quickmart.onrender.com/api/v1`, `WS_BASE_URL=wss://bd-quickmart.onrender.com/ws/tracking`. Build: `flutter build apk --release --dart-define-from-file=dart-defines/production.json.example`. `AppConfig` fails closed with `.invalid` defaults when `IS_DEVELOPMENT=false`, so a release build without the file cannot contact a dev host.

**Tests:** `test/app_test.dart` (2), `test/auth_test.dart` (12), `test/catalog_test.dart` (4), `test/order_test.dart` (4, M2.1), `test/wishlist_test.dart` (5, M2.2) → **27 passed**, analyze clean.

---

## 7. Rider Flutter app

### 7.1 Bootstrap, state and navigation

`lib/main.dart` mirrors the customer graph but passes `allowedRole: 'RIDER'`, `pendingAllowed: true`, so an unapproved rider stays signed in on `/pending`. `lib/app/app.dart` provides `AuthController`, `ServerConfig`, `ApiClient`. Router (`lib/core/router/app_router.dart`): `/`, `/login`, `/register`, `/pending`, `/dashboard`, `/assignments`, `/delivery`, `/delivery/:publicId` (nested), `/earnings`, `/profile`; status-driven redirect sends authenticated riders to `/dashboard`.

`RiderApi` (`features/assignments/data/rider_api.dart`) endpoints: `POST /rider/availability`, `GET /rider/orders/assigned`, `GET /rider/orders/{publicId}`, `POST /rider/orders/{publicId}/status`.

### 7.2 Screen reference

| Screen | File | Purpose | API dependencies |
|---|---|---|---|
| Splash/Login/Register/Pending | `features/auth/presentation/*.dart` | Auth + approval gate | `/auth/*` |
| Dashboard | `features/dashboard/presentation/dashboard_screen.dart` | Availability Switch, active/completed counts, active-delivery shortcut | `/rider/availability`, `/rider/orders/assigned` |
| Assignments | `features/assignments/presentation/assignments_screen.dart` | Assigned-delivery cards, pull-to-refresh | `/rider/orders/assigned` |
| Delivery | `features/delivery/presentation/delivery_screen.dart` | Status workflow, address/items/total, event history | `/rider/orders/assigned`, `/rider/orders/{id}`, `/rider/orders/{id}/status` |
| Earnings | `features/earnings/presentation/earnings_screen.dart` | Delivered count and **sum of real order totals** | `/rider/orders/assigned` |
| Profile | `features/profile/presentation/profile_screen.dart` | Sign out | `/auth/logout` |

**Delivery transitions in the UI** (sent as the `status` string):

| Current status | Button | Sent status |
|---|---|---|
| `ASSIGNED` | Confirm pickup | `PICKED_UP` |
| `PICKED_UP` | Out for delivery | `OUT_FOR_DELIVERY` |
| `OUT_FOR_DELIVERY` | Complete delivery | `DELIVERED` |
| `OUT_FOR_DELIVERY` | Report delivery failure | `FAILED_DELIVERY` |

These are constrained server-side: riders may only send those four statuses, and only along `OrderStatus.canTransitionTo` edges.

**Models:** `features/assignments/domain/rider_order.dart` (`RiderOrderModel`, `RiderOrderItem`, `RiderOrderEvent`; `isActive` = ASSIGNED/PICKED_UP/OUT_FOR_DELIVERY); `delivery_assignment.dart` and `availability/rider_status.dart` define `DeliveryAssignment` and `RiderLocation`/`RiderStatus`, but **no screen consumes them** (only tests reference them).

### 7.3 What is not implemented in the rider app
- No device GPS/location plugin (`geolocator` etc. absent from `pubspec.yaml`); no location reporting. `AppConfig` location constants exist but are unreferenced.
- No accept/reject offer UI; assignments arrive already accepted (admin assigns directly).
- No push notification; assignment/delivery lists refresh by pull-to-refresh and after each status update.
- Earnings are order-value totals, not a payout/payment system.

**Build/config:** applicationId `com.bdquickmart.rider_app`; same dart-defines values as customer; release signed with debug key. **Tests:** `test/app_test.dart` (4) + `test/auth_test.dart` (12) → **16 passed**, analyze clean.

---

## 8. Admin web

### 8.1 Structure and auth

`index.html` → `src/main.tsx` (`StrictMode`) → `src/App.tsx` (`AuthProvider` + `AppRouter`) → `src/app/AppRouter.tsx` (mounts `router` from `src/app/router.tsx`). `createBrowserRouter` routes: `/login`, `/unauthorized`, `/` (RequireAuth → AdminLayout) with children index/`orders`/`products`/`categories`/`inventory`/`inventory/low-stock` (M2.3)/`riders` (RequireRole ADMIN|SUPER_ADMIN)/`analytics`, and `*` → `/`.

`features/auth/`: `AuthProvider` registers the ApiClient refresh handler and auth-failure callback, restores the session via `POST /auth/refresh` on mount, and enforces `isPrivileged(role)`; `RequireAuth` redirects unauthenticated users to `/login`; `RequireRole` redirects disallowed roles to `/unauthorized`; `roles.ts` defines `PRIVILEGED_ROLES` (ADMIN, SUPER_ADMIN, STORE_MANAGER, INVENTORY_OPERATOR) and `RIDER_APPROVER_ROLES` (ADMIN, SUPER_ADMIN); `session.ts` stores only the refresh token in `sessionStorage` under `bdqm.refreshToken` (access token is memory-only; XSS exposure is documented in the code). `lib/api/client.ts` is an axios instance that attaches the bearer token and performs a single-flight 401 refresh/retry, then unwraps `data`. Base URL is read from `import.meta.env.VITE_API_BASE_URL` in `lib/config/env.ts`.

### 8.2 Page reference

| Page | File | Purpose | API dependencies |
|---|---|---|---|
| Login | `features/auth/LoginPage.tsx` | Sign in | `POST /auth/login` |
| Unauthorized | `features/auth/UnauthorizedPage.tsx` | Access-denied screen | — |
| Dashboard | `pages/DashboardPage.tsx` | Live KPIs + recent orders + refresh | `GET /admin/dashboard/summary` |
| Orders | `pages/OrdersPage.tsx` | Table, detail, status buttons (CONFIRMED/PREPARING/READY_FOR_PICKUP/CANCELLED), rider assignment | `/admin/orders*`, `/admin/riders/eligible` |
| Products | `pages/ProductsPage.tsx` | Search/filter, create/edit/delete, stock column | `/admin/products*`, `/admin/categories` |
| Categories | `pages/CategoriesPage.tsx` | CRUD with active flag | `/admin/categories*` |
| Inventory | `pages/InventoryPage.tsx` | Set stock, adjust with reason, view history; links to low-stock alerts | `/admin/inventory*` |
| Low stock | `pages/LowStockPage.tsx` (M2.3) | Live derived alert list, LOW vs OUT OF STOCK badges, search/SKU + status filters, counts, refresh/retry/empty states, threshold editor | `GET /admin/inventory/low-stock`, `PUT /admin/inventory/{id}/threshold` |
| Riders | `pages/RidersPage.tsx` | Pending queue + fleet table, approve/reject | `/admin/riders*` |
| Analytics | `pages/AnalyticsPage.tsx` | Real aggregates; demand forecast explicitly "Unavailable / Not implemented in Phase 1" | `/admin/dashboard/summary` |
| FeaturePage | `pages/FeaturePage.tsx` | Placeholder "Not yet implemented" | **Orphan — not imported or routed** |

Shared: `components/layout/AdminLayout.tsx` (sidebar items Dashboard, Orders, Products, Categories, Inventory, Low stock, Riders, Analytics; sign out), `components/ui/*` (`DataTable`, `StatCard`, `StatusBadge`), `hooks/useAsync.ts`, `types/index.ts`. `features/api/commerce.ts` contains typed wrappers for all endpoints; some (`availableAssignments`, `inventoryApi.get`, `categoryApi.get`, `productApi.get`, `riderApi.pending`) are defined but unused by pages.

**Build/deploy:** `package.json` scripts `dev`/`build` (`tsc -b && vite build`)/`lint` (`oxlint`)/`preview` — **no test script**. `vercel.json` pins Vite framework, `npm ci`, `npm run build`, output `dist`, SPA rewrite and security headers, with `VITE_API_BASE_URL=https://bd-quickmart.onrender.com/api/v1`, `VITE_WS_BASE_URL=wss://bd-quickmart.onrender.com/ws/tracking`, `VITE_REQUEST_TIMEOUT=30000`, `VITE_IS_DEVELOPMENT=false`.

---

## 9. Business workflows (as implemented)

### 9.1 Registration and login

```mermaid
sequenceDiagram
    actor U as User
    participant A as Flutter/Admin UI
    participant B as AuthController → AuthService
    participant D as PostgreSQL
    U->>A: register(name,email,phone,password,role)
    A->>B: POST /api/v1/auth/register
    B->>D: INSERT users (BCrypt hash)
    B-->>A: 201 UserResponse (RIDER status=PENDING)
    U->>A: login(identifier,password)
    A->>B: POST /api/v1/auth/login
    B->>D: lookup by email OR phone; BCrypt.matches
    B->>D: INSERT refresh_tokens (SHA-256 hash, family id)
    B-->>A: AuthResponse(access, refresh, user)
    A->>A: store tokens; set bearer; route by status
```

A pending rider receives tokens but `/rider/**` requires `PERM_RIDER_ACTIVE`, which the JWT filter only grants for ACTIVE riders. The rider app polls `/auth/refresh` from the Pending screen to detect approval; the admin approves through `POST /admin/riders/{id}/approve`.

### 9.2 Product creation → customer catalog

```mermaid
sequenceDiagram
    participant AD as Admin ProductsPage
    participant API as POST /admin/products
    participant S as CatalogService (transaction)
    participant DB as PostgreSQL
    participant CU as Customer app
    AD->>API: ProductRequest + Bearer
    API->>S: createProduct()
    S->>DB: INSERT products (available flag)
    S->>DB: INSERT inventory (quantity_on_hand = 0)
    S-->>AD: 201 ProductResponse (id, price, stock 0)
    CU->>DB: GET /customer/products (via backend)
    DB-->>CU: product with inStock=false (visible, disabled Add button)
    Note over AD,CU: Admin must SET STOCK in Inventory to make it orderable
```

This was the subject of a real bug fix (commit `a9741ba`): the customer catalog previously filtered zero-stock products out entirely. Now all live/available products are returned; `inStock` tells the client whether to enable purchase.

### 9.3 Inventory management

Stock starts at 0 for every product. Admin uses `PUT /admin/inventory/{id}/stock` (absolute) or `POST /admin/inventory/{id}/adjust` (relative, reason required). Both use `findByProductIdForUpdate` (`SELECT … FOR UPDATE`), reject negative stock, and always append an `inventory_adjustments` row. Checkout deducts within the same transaction and appends an `ORDER_PLACED` adjustment; cancellation appends `ORDER_CANCELLED`. Low-stock count (`quantity_on_hand <= reorder_threshold`) feeds the dashboard.

### 9.4 Shopping, checkout and order creation

```mermaid
sequenceDiagram
    actor C as Customer
    participant App as Customer app
    participant S as OrderService (transaction)
    participant DB as PostgreSQL
    C->>App: add products to cart
    App->>App: cart persisted (bdqm.cart.v1); stock clamped
    C->>App: checkout
    App->>S: POST /customer/checkout {idempotencyKey, items{productPublicId,quantity}, address, phone, COD}
    S->>DB: SELECT order by idempotency key (retry → same order)
    loop each product
        S->>DB: SELECT product; SELECT inventory FOR UPDATE
        S->>DB: deduct stock + inventory_adjustment
    end
    S->>DB: INSERT order, order_items (price snapshots), PENDING event
    S-->>App: 201 OrderResponse
    App->>App: clear cart; open order detail; poll status every 5s
```

### 9.5 Order lifecycle (verified state machine)

`PENDING → CONFIRMED → PREPARING → READY_FOR_PICKUP → ASSIGNED → PICKED_UP → OUT_FOR_DELIVERY → DELIVERED`; cancellations from early states → `CANCELLED` or `REJECTED`; late failures → `FAILED_DELIVERY`. Terminal states (DELIVERED, CANCELLED, REJECTED, FAILED_DELIVERY) have no outgoing transitions. Admin may perform the pre-assignment transitions and cancel; only the assigned rider may perform PICKED_UP, OUT_FOR_DELIVERY, DELIVERED and FAILED_DELIVERY. Every transition writes an immutable `order_status_events` row, and cancellation restores stock exactly once.

### 9.6 Rider workflow

Admin approves the rider (`users.status = ACTIVE`) → rider toggles Online (`POST /rider/availability`, persisted in `rider_availability`) → admin assigns an order (`POST /admin/orders/{id}/assign`; requires READY_FOR_PICKUP or CONFIRMED, active rider, no other active delivery) → rider sees it in `/rider/orders/assigned` → Confirm pickup → Out for delivery → Complete delivery (or Report failure). The dashboard's counts, assignments list and earnings all derive from that same assigned-orders endpoint. No push notification: the rider refreshes manually or after each status change.

### 9.7 Order tracking and propagation

Customers see their own orders and poll the detail endpoint every 5 s; riders see assigned orders and refresh on demand; admins see all orders and the live dashboard. There is **no server-push implementation**: `/ws/tracking` accepts a connection and sends one `{"type":"connected"}` handshake from `NoopTrackingHandler`, then relays nothing.

### 9.8 Order history and reorder (M2.1, as implemented)

```mermaid
sequenceDiagram
    actor C as Customer
    participant App as Customer app
    participant S as OrderService
    participant Cat as CatalogService / Inventory
    C->>App: open Orders
    App->>S: GET /customer/orders/page?page=&size=
    S-->>App: OrderPageResponse (own orders only, newest first)
    C->>App: tap Reorder on an order
    App->>S: POST /customer/orders/{publicId}/reorder
    S->>S: verify ownership (else 403 FORBIDDEN)
    loop each historical item
        S->>Cat: current product by public id + current stock
        Cat-->>S: live ProductResponse (current prices) or removed
        S-->>S: available + suggestedQuantity=min(requested, stock), or blocker reason
    end
    S-->>App: ReorderResponse (no DB writes, no price quote)
    App->>C: show available lines, blockers and current prices
    C->>App: add available lines to cart
    App->>App: CartController.add clamps to stock
    C->>App: checkout (existing authoritative flow)
    App->>S: POST /customer/checkout with CURRENT prices re-derived server-side
```

Key rule: the reorder preview is advisory only. Historical prices and quantities are never trusted; checkout re-checks stock atomically and recomputes all totals. Blockers: `PRODUCT_REMOVED`, `PRODUCT_UNAVAILABLE`, `OUT_OF_STOCK`. Paged history is additive — the Phase 1 `GET /customer/orders` list is unchanged.

### 9.9 Wishlist (M2.2, as implemented)

```mermaid
sequenceDiagram
    actor C as Customer
    participant App as Customer app
    participant S as WishlistService
    participant DB as PostgreSQL (wishlists)
    participant Cat as Catalog / Inventory
    C->>App: tap heart on product card / detail
    App->>S: POST /customer/wishlist {productPublicId}
    S->>S: resolve customer from JWT; reject deleted/unavailable
    S->>DB: INSERT (user_id, product_id) — UNIQUE pair, idempotent
    C->>App: open Wishlist
    App->>S: GET /customer/wishlist
    S->>DB: own entries only
    loop each saved product
        S->>Cat: current price, availability and stock
        Cat-->>S: live values (or soft-deleted product row)
        S-->>S: status AVAILABLE / OUT_OF_STOCK / UNAVAILABLE / DELETED
    end
    S-->>App: WishlistResponse (no price/stock snapshots)
    C->>App: tap "Move to cart"
    App->>S: POST /customer/wishlist/{id}/move-to-cart {quantity}?remove=true
    S->>S: verify ownership; re-check current availability + stock
    S->>S: clamp quantity to stock, price from current catalog
    S->>DB: DELETE entry (remove=true)
    S-->>App: WishlistCartLineResponse (current product + line)
    App->>App: CartController.add (local cart, clamps to stock)
    C->>App: checkout (existing authoritative flow)
```

Business rules: only product identity is persisted; unavailable/deleted products are rejected when saving, out-of-stock products may be saved but show `OUT_OF_STOCK` and cannot be moved to cart; move-to-cart never reserves stock and never creates an order — final pricing/stock validation remains in `OrderService.checkout`. Ownership is structural (`user_id` from the JWT principal) plus the UNIQUE `(user_id, product_id)` constraint.

### 9.10 Low-stock alerts (M2.3, as implemented)

```mermaid
sequenceDiagram
    actor A as Admin operator
    participant UI as Admin Low-stock page
    participant S as InventoryService
    participant DB as PostgreSQL (inventory threshold)
    A->>UI: open /inventory/low-stock
    UI->>S: GET /admin/inventory/low-stock?search=&status=
    S->>DB: rows where quantity_on_hand <= reorder_threshold
    loop each candidate
        S->>DB: product (exclude soft-deleted)
        S->>S: status = OUT_OF_STOCK if qty=0 else LOW
    end
    S-->>UI: items + lowCount + outOfStockCount
    A->>UI: "Set threshold" on an item
    UI->>S: PUT /admin/inventory/{id}/threshold {reorderThreshold}
    S->>DB: pessimistic lock, update threshold only
    S-->>UI: updated InventoryResponse (no audit row)
    UI->>S: reload low-stock list
    Note over S,DB: Raising threshold above stock keeps alert; lowering below stock resolves it
    A->>UI: replenish stock in Inventory page
    UI->>S: PUT /admin/inventory/{id}/stock
    S->>DB: update quantity + audit row
    UI->>S: reload list — item disappears automatically when qty > threshold
```

Exact rules (documented and encoded in `InventoryService`, `InventoryEntity`, `InventoryRepository` and V4 SQL):

| Situation | Rule | Result |
|---|---|---|
| Stock == threshold | Low stock is **inclusive**: `quantityOnHand <= reorderThreshold` | `LOW` (alert active) |
| Stock below threshold (but > 0) | Same inclusive predicate | `LOW` |
| Stock == 0 | Stricter sub-state of LOW | `OUT_OF_STOCK` (also counted as low) |
| Stock replenished above threshold | Derived state re-evaluated on every read | Alert **resolves automatically**; row disappears |
| Threshold raised above current stock | Re-evaluated immediately | Alert stays/appears (no new record) |
| Threshold lowered below current stock | Re-evaluated immediately | Alert resolves (no delete record) |
| Newly created product | `CatalogService.createProduct` creates inventory with stock 0, threshold 5 | Immediately `OUT_OF_STOCK` and counted as low |
| No explicitly configured threshold | V2 column default 5 + JPA entity default 5; never null | Default 5 applies everywhere |
| Soft-deleted product | Excluded by `deleted_at IS NULL` | Absent from list **and** dashboard count |
| Repeated reads / refreshes | No alert rows are persisted | **No duplicate or continuously repeated alerts** |

Threshold changes are not stock mutations: they take the same `PESSIMISTIC_WRITE` lock but write **no** `inventory_adjustments` row. The dashboard's `lowStockItems` uses the same inclusive rule and now excludes soft-deleted products, so it matches the report exactly.

---

## 10. Feature implementation status

| Feature | Component | Status | Evidence / notes |
|---|---|---|---|
| Registration, login, refresh rotation, logout | Backend + all 3 clients | IMPLEMENTED | `AuthService`, JWT filter, 23 backend auth tests, 12 client auth tests each |
| RBAC (6 roles, permission authorities) | Backend + admin + apps | IMPLEMENTED | `SecurityConfig`, `JwtAuthenticationFilter`, `roles.ts`, router redirects |
| Category/product CRUD | Backend + admin | IMPLEMENTED | `AdminCatalogController`, `CatalogService`, integration tests |
| Customer catalog, search, category filter | Backend + customer app | IMPLEMENTED + TESTED (backend) | `CustomerCatalogController`, `ProductSearchService/Repository`, `CatalogApi`, screens; Step 2 adds typo-tolerant trigram search, Bangla/Banglish synonyms, suggestions, price/stock filters and backend sort; backend tests pass, customer Flutter checks pending |
| Recommendations (FBT, buy again, popular) | Backend + customer app | IMPLEMENTED + TESTED (backend) | `RecommendationService`, `CustomerRecommendationController`, `OrderItemRepository`; 3 backend integration tests; customer strips written (Flutter checks pending) |
| AI shopping chatbot (Groq, tool calling) | Backend + customer app | IMPLEMENTED + TESTED (backend) | `modules/ai/*`, `POST /customer/chat`, `GET /ai/status`; 15 backend tests with mocked Groq (incl. disabled/missing key, rate limit, retry, timeout, isolation, injection); customer `ChatScreen` written (Flutter checks pending); not yet DEPLOYED |
| Inventory set/adjust/history, pessimistic locking | Backend + admin | IMPLEMENTED | `InventoryService`, `InventoryRepository`, tests |
| Cart with stock validation, local persistence | Customer app | IMPLEMENTED | `CartController`, tests |
| Checkout (COD, idempotent, atomic stock) | Backend + customer app | IMPLEMENTED | `OrderService.checkout`, order lifecycle tests |
| Order status state machine + history + cancellation restock | Backend | IMPLEMENTED | `OrderStatus`, `OrderService.transition`, tests |
| Paged order history (M2.1) | Backend + customer app | TESTED | `GET /customer/orders/page`, `OrderPageResponse`, `OrdersScreen` load-more; 4 new backend + 4 new Flutter tests; not deployed |
| Reorder from history (M2.1) | Backend + customer app | TESTED | `POST /customer/orders/{id}/reorder`, current-price/stock preview, partial reorder; not deployed |
| Wishlist persistence + APIs (M2.2) | Backend | TESTED | `V3__wishlist_schema.sql`, `WishlistService/Controller`, 6 integration + 2 migration SQL tests; UNIQUE user+product, ownership-scoped; not deployed |
| Wishlist UI + move-to-cart (M2.2) | Customer app | TESTED | `WishlistScreen`, heart toggles, `WishlistController`, current-price/stock validated cart line; 5 Flutter tests; not deployed |
| Low-stock reporting + thresholds (M2.3) | Backend + admin web | TESTED | `V4` partial index/view, derived-state service, `GET /admin/inventory/low-stock`, `PUT .../threshold`, RBAC; 8 integration + 2 SQL tests; `LowStockPage` with live filters/states; no admin test runner; not deployed |
| Admin order management + rider assignment | Backend + admin | IMPLEMENTED | `AdminOrderController`, `OrdersPage` |
| Rider approval | Backend + admin + rider app | IMPLEMENTED | `AdminRiderController`, Pending screens, auth tests |
| Rider availability + delivery workflow | Backend + rider app | IMPLEMENTED | `RiderService`, `RiderController`, delivery screen |
| Admin dashboard + analytics aggregates | Backend + admin | IMPLEMENTED | `dashboard()` real counters; forecast explicitly unavailable |
| Customer order tracking | Customer app | PARTIALLY IMPLEMENTED | 5-second polling of real API; WebSocket push absent |
| Live WebSocket tracking / rider location | Backend + apps | NOT IMPLEMENTED | `NoopTrackingHandler`; no geolocation plugin; constants only |
| Accept/reject delivery offers | Rider app | NOT IMPLEMENTED | No offer UI; admin assigns directly |
| Online payments | All | NOT IMPLEMENTED | `PaymentMethod` = COD only; DB CHECK enforces it |
| User management (provisioning UI) | Admin web | PARTIALLY IMPLEMENTED | API exists (`POST /admin/users/provision`), no UI page |
| Settings page / language switching | Apps | IMPLEMENTED | Customer and Rider Profile language radios switch Bangla/English through `LocaleController` and persist in `KeyValueStore` (Step 1, 2026-12-25); admin has no settings page |
| Analytics demand forecast | Admin web | NOT IMPLEMENTED | Explicit "Unavailable" card |
| AI shopping assistant (chatbot) | Backend + customer app | IMPLEMENTED + TESTED (backend), NOT DEPLOYED | Groq tool-calling chatbot in `modules/ai`; off unless `AI_ENABLED=true` and `GROQ_API_KEY` set; 15 backend tests with mock Groq server; customer chat UI written but Flutter not run |
| Admin web automated tests | Admin web | NOT IMPLEMENTED | No test script or test files |
| Demo data seeder | Backend | IMPLEMENTED + TESTED | `DemoDataSeeder`/`DemoSeedRunner` with local-DB guard, dry-run and scoped cleanup; 3 integration tests |
| Notification module | Backend/apps | NOT IMPLEMENTED | Empty package; no push channel |
| Physical-device end-to-end verification | All | NEEDS VERIFICATION | APKs built and host-verified, but no on-device run recorded |

---

## 11. Deployment and environment

### 11.1 Deployed topology (verified live where stated)

- **Backend:** Render web service `bd-quickmart-backend`, `runtime: docker`, `rootDir: backend`, `branch: main`, region `singapore`, `healthCheckPath: /actuator/health/liveness`. `backend/Dockerfile` builds on `maven:3.9.9-eclipse-temurin-21` and runs on `eclipse-temurin:21-jre` as a non-root user. Live URL `https://bd-quickmart.onrender.com` answered liveness 200 and `/api/v1/health` 200 with `database: UP` during inspection. The older `bd-quickmart-backend.onrender.com` host is a **suspended** service (historical 503) and is not used.
- **Admin web:** Vercel project serving `admin-web/` via `vercel.json` (Vite, `npm ci`, `npm run build`, `dist`, SPA rewrite). Production URL `https://bdquickmart.vercel.app`; preflight from that origin returned 200 with `Access-Control-Allow-Origin: https://bdquickmart.vercel.app`, credentials true, methods GET/POST/PUT/PATCH/DELETE/OPTIONS, headers content-type/authorization.
- **Database:** Supabase PostgreSQL. Migrations are applied manually with the Flyway Maven plugin using `DB_MIGRATION_URL/USERNAME/PASSWORD` (DDL role); the runtime uses a least-privilege role via `SUPABASE_DATABASE_URL` or split `DB_*` variables. `SupabaseDatabaseUrl` parses URI-form credentials and enforces `sslmode=require`. **Phase 2 schema applied in production on 2026-12-25:** V2 commerce tables were already present; V3 (`wishlists` table with `UNIQUE (user_id, product_id)`) and V4 (partial index `idx_inventory_low_stock_active` and `low_stock_products` view) were applied directly in one transaction; existing row counts were unchanged and `wishlists` starts empty. **Flyway anomaly:** `flyway_schema_history` records only V1 — V2–V4 were applied without history rows, so a future `flyway:migrate` would try to re-run V2; reconcile Flyway history manually before using the plugin.
- **APKs:** Release-signed APKs live in `installers/` (git-ignored binaries, manifest/checksums committed): `BD-Quick-Mart-Customer-v0.1.0.apk` (51,606,325 bytes, SHA-256 `2652fdc8590f4c3211d57e756c3adec5ff9e1a1626db3063372930275cb1566e`) and `BD-Quick-Mart-Rider-v0.1.0.apk` (50,442,521 bytes, SHA-256 `13613b1d351f4f44bcc4083d1d6b0a053396465ea1237e781ab7c5f462b17694`), version 0.1.0 (versionCode 2), built 2026-12-25 with production dart-defines and signed with the external release keystore (`D:/keys/bdquickmart-release.jks`, alias `bdquickmart`, certificate SHA-256 `fec0790276857db746d95bd5543f29cb4a493982927ca0cd97b6b3114186b0b2`). See `installers/README.md` and `docs/development/PHONE_E2E_CHECKLIST.md`.
- **CI/CD:** none in repository; builds and deployments are manual (Render/Vercel auto-deploy on push to `main` for their connected projects — confirmed working on 2026-12-25 when pushing the Step 1 merge deployed both the Render backend and the Vercel admin bundle).

### 11.2 Environment variables (names and safe examples only — no secret values)

| Variable | Purpose | Required | Safe example / default |
|---|---|---|---|
| `SUPABASE_DATABASE_URL` | One-secret DB URI; authoritative over split vars | one of this or `DB_*` | `postgresql://…@…:5432/postgres?sslmode=require` |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `DB_DRIVER` | Split datasource config | if URI unset | URL `jdbc:postgresql://localhost:5432/postgres`; driver `org.postgresql.Driver` |
| `DB_DDL_AUTO` | Hibernate schema mode | no | `none` (test uses `create-drop`) |
| `DB_MIGRATION_URL/USERNAME/PASSWORD` | Out-of-band Flyway DDL role | for migrations only | supplied in shell, never committed |
| `SPRING_FLYWAY_ENABLED` | Run Flyway in app | no | `false` |
| `PORT` / `SERVER_PORT` / `SERVER_ADDRESS` | Bind address | Render injects `PORT` | `${PORT:${SERVER_PORT:8080}}`, `0.0.0.0` |
| `APP_CORS_ALLOWED_ORIGINS` | Exact allowed origins | yes in prod | `https://bdquickmart.vercel.app` |
| `APP_PUBLIC_URL` | OpenAPI server URL | recommended | `https://bd-quickmart.onrender.com` |
| `APP_API_VERSION`, `APP_API_BASE_PATH` | API prefix | no | `v1`, `/api` |
| `JWT_SECRET` | HS256 key ≥32 bytes | **yes** in prod | generate with `openssl rand -base64 48` |
| `JWT_ISSUER`, `JWT_ACCESS_EXPIRATION`, `JWT_REFRESH_EXPIRATION`, `JWT_ALLOW_EPHEMERAL_DEV_KEY` | JWT tuning | no | `bd-quickmart-backend`, `900`, `604800`, `false` |
| `APP_BOOTSTRAP_ADMIN_ENABLED`, `_EMAIL`, `_PASSWORD`, `_FULL_NAME`, `_PHONE` | One-time SUPER_ADMIN | only at bootstrap | disabled by default; never commit values |
| `AI_ENABLED`, `GEMINI_API_KEY`, `GROQ_API_KEY`, `AI_CHAT_MODEL`, `AI_EMBEDDING_MODEL` | Future AI service | no | `false`, blank keys |
| `LOG_LEVEL_BACKEND`, `LOG_LEVEL_SQL`, `LOG_FILE` | Logging | no | `INFO`, `INFO`, `logs/bd-quickmart-backend.log` |
| Frontend/build-time | `VITE_API_BASE_URL`, `VITE_WS_BASE_URL`, `VITE_REQUEST_TIMEOUT`, `VITE_IS_DEVELOPMENT` (admin); `IS_DEVELOPMENT`, `API_BASE_URL`, `WS_BASE_URL` (Flutter) | yes for prod builds | live Render URLs, `30000`, `false` |

The repository root also contains a local `.env` used by `start-backend.ps1`/local development; it is git-ignored and its values are intentionally not reproduced here.

### 11.3 Commands (from actual configuration/docs)

```bash
# Backend
cd backend
mvn -B clean verify                 # full test suite
mvn spring-boot:run                 # local run (needs DB/JWT env or test profile)
mvn -B flyway:migrate \
  -Dflyway.url="$DB_MIGRATION_URL" \
  -Dflyway.user="$DB_MIGRATION_USERNAME" \
  -Dflyway.password="$DB_MIGRATION_PASSWORD"
mvn -B flyway:info / flyway:validate # migration status/checks

# Admin web
cd admin-web
npm ci && npm run dev               # local dev
npm run lint && npm run build       # checks / production bundle

# Flutter apps (Flutter 3.35.1)
cd customer-app   # or rider-app
flutter pub get
flutter analyze && flutter test
flutter build apk --release --dart-define-from-file=dart-defines/production.json.example
```

Docs with fuller detail: `docs/development/local-setup.md`, `docs/development/DEPLOYMENT.md`, `docs/development/environment-variables.md`, `docs/database/schema.md`, `docs/architecture/*`.

---

## 12. Testing and quality

| Component | Command executed here | Result | What is covered |
|---|---|---|---|
| Backend | `mvn -B clean verify` | **141 tests, 0 failures, 0 errors, 9 skipped**; BUILD SUCCESS (Step 2, 2026-12-26) | Step 1 coverage (107) **plus** `ApiCodeStatusMappingTest`, `RiderAssignmentIntegrationTest`, `ProductSearchIntegrationTest`, `RecommendationIntegrationTest`, `V5SearchSchemaSqlTest`, `V6RecommendationIndexesSqlTest`, `DemoDataSeederIntegrationTest`, `AiChatIntegrationTest` (13), `AiDisabledIntegrationTest`, `AiMissingKeyIntegrationTest` |
| Customer app | `flutter analyze` / `flutter test` | Step 1: No issues / **29 passed**; Step 2: **NOT RUN** (Flutter SDK unavailable) | Step 2 added 8 tests in `customer-app/test/features_test.dart` (search/sort/suggest, recommendations, chat UI, 429, disabled state); run `flutter analyze && flutter test` manually |
| Rider app | `flutter analyze` / `flutter test` | Step 1: No issues / **20 passed**; Step 2: **NOT RUN** (only version bump to 0.2.0+3) | Unchanged source apart from `pubspec.yaml` version |
| Admin web | `npm run lint` / `npm run build` | Step 2: 0 warnings/errors / success (108 modules) | Static checks and TypeScript compilation only (including Step 2 OrdersPage reject/assign/error changes and ProductsPage filters/sort); **no automated tests exist** — no test script, Vitest or Testing Library in `package.json`, so no Admin Web unit/widget tests were added; the limitation is explicitly recorded |
| Docs checker | `bash scripts/check-code-guide.sh` | `CODE_GUIDE check OK: 5 guides, 61 controller endpoints documented, all backticked paths exist, all Mermaid blocks valid.` | Verifies all five guides against code |

Notes:
- Fast backend integration tests use H2 in PostgreSQL mode (`application-test.yml`) with a mutable clock and MockMvc through the real security chain; they are **not** a substitute for PostgreSQL.
- The 9 skipped `PostgresMigrationIntegrationTest` cases need Docker/Testcontainers; they were skipped here, not failed.
- No coverage tool is configured; no coverage percentage can be claimed.
- Live E2E (admin create → customer checkout → admin assign → rider deliver → customer sees DELIVERED) is **not** in the automated suite.

---

## 13. Known issues and technical debt

**Confirmed from source (Step 1 status updated 2026-12-25):**
1. ~~`CatalogService.listCategories(activeOnly)` does not actually filter `is_active`.~~ **FIXED (Step 1):** `activeOnly=true` now queries `deletedAt IS NULL AND active = true`, and `activeOnly=false` still excludes soft-deleted rows; covered by `CatalogFilterIntegrationTest`.
2. ~~`CatalogService.listProducts(search, categoryId, availableOnly)` uses `if / else if`, so supplying both silently ignores the category filter.~~ **FIXED (Step 1):** a combined `categoryId + search` repository query is used when both are supplied; covered by `CatalogFilterIntegrationTest`.
3. ~~Rider dashboard `_online` starts as `false` and is not initialised from the server.~~ **FIXED (Step 1):** added `GET /api/v1/rider/availability` and the rider dashboard loads it on startup/refresh; covered by `RiderAvailabilityIntegrationTest` and `rider-app/test/availability_test.dart`.
4. ~~Customer `ProfileScreen` language `RadioGroup.onChanged` is empty; rider Profile had the same dead control.~~ **FIXED (Step 1):** both apps use a persisted `LocaleController` wired to `MaterialApp.locale` and the Profile radios; covered by Flutter tests in both apps.
5. `AdjustmentReason.INITIAL` is defined but never written; product creation inserts the inventory row directly without an audit row. **Still open.**
6. ~~WebSocket registration uses `setAllowedOriginPatterns("*")`.~~ **FIXED (Step 1):** `WebSocketConfig` uses the same `app.cors.allowed-origins` list as HTTP CORS (no wildcard); `/ws/tracking` remains reachable for configured origins and non-browser clients; covered by `WebSocketOriginIntegrationTest`.
7. Admin web has no tests. ~~`FeaturePage.tsx` is an orphan placeholder; several typed API wrappers are unused.~~ **FIXED (Step 2):** `FeaturePage.tsx` deleted; unused `orderApi.availableAssignments` removed from the client; `riderApi.pending` typed `UserResponse[]`; the backend `GET /admin/orders/assignments/available` endpoint still exists but is unused by the UI. **Still open:** no test runner.
8. ~~Release APKs are debug-signed (`TODO` in both `android/app/build.gradle.kts`).~~ **FIXED (Step 1):** both apps read a release `signingConfig` from git-ignored `android/key.properties` (no debug fallback), `key.properties.example` is committed, and the keystore lives outside the repo at `D:/keys/bdquickmart-release.jks`. New release-signed APKs are in `installers/`.
9. ~~`apps/README.md` and `docs/development/local-setup.md` quote older test counts.~~ **FIXED (Step 1):** updated to 107 backend / 29 customer / 20 rider; `apps/README.md` now points to `installers/README.md`.
10. ~~`installers/` holds stale 166 MB APKs from 2026-11-12; `hj/` holds stray compiled Hibernate classes.~~ **PARTIALLY FIXED (Step 1):** the two stale installer APKs were deleted and replaced with release-signed v0.1.0 (build 2) APKs; legacy debug APKs under `apps/` and `hj/` remain ignored — `apps/` can be removed once the team confirms.
11. `newIdempotencyKey()` uses `dart:math Random` rather than a cryptographic RNG — collision probability is low but it is not security-grade. **Still open.**
12. No CI/CD configuration exists in the repository; no Docker availability meant the real-PostgreSQL tests were skipped locally. **Still open.**
13. **Production Flyway history anomaly (Step 1):** `flyway_schema_history` contains only V1 although the V2 commerce tables, V3 wishlist schema and V4 low-stock index/view are applied (V3/V4 applied directly on 2026-12-25). Reconcile the history table manually before running `flyway:migrate` again, otherwise Flyway will try to re-run V2. **Step 2 (2026-12-26):** V5/V6 are prepared locally but **not yet applied to production** (no DB credentials in the build environment); apply them as reviewed SQL in a transaction — see `docs/development/DEPLOYMENT.md`.
14. **Step 2 production deployment pending:** code is committed on branch `step2-ai-search` (merged to `main` and pushed); Render/Vercel auto-deploy and the V5/V6 migration still have to be verified. `AI_ENABLED=true` + `GROQ_API_KEY` must be set in Render for the chatbot; otherwise `/api/v1/ai/status` returns `enabled: false`.
15. **Step 2 Flutter checks and APKs pending:** `flutter analyze`/`flutter test` for customer-app (including new `test/features_test.dart`) and rider-app, and building/publishing the v0.2.0 release APKs, could not run (no Flutter SDK). See `installers/RELEASE_NOTES_v0.2.0.md`.
16. **Step 2 AI design limits:** in-memory per-instance rate limiter (not shared across instances), chat history not persisted, `modules/analytics` ML forecast still not implemented, search synonym seed intentionally small, `pg_trgm` index usage should be verified with `EXPLAIN ANALYZE` on realistic data in a local PostgreSQL.
17. **Bugs fixed in Step 2:** business exceptions now map to their `ApiCode` HTTP status instead of always 422; `OrderService.assignRider` now requires `READY_FOR_PICKUP` (previously allowed `CONFIRMED`, which the state machine forbids → 500), rejects offline (`BDQM-0413`) and non-active (`BDQM-0414`) riders; admin `OrdersPage` offers REJECTED for PENDING orders and only assigns READY_FOR_PICKUP orders; admin `ProductsPage` filters/sort are server-side; app READMEs rewritten.

**Architectural limitations (intentional for this phase, not bugs):**
- COD-only payments; WebSocket transport-only with 5-second polling fallback; no push notifications; no GPS/location; rider offers are assigned directly rather than accepted; no online payment gateway; `modules/analytics` ML forecast still reserved/empty (the Groq shopping chatbot in `modules/ai` is implemented, tested and disabled unless configured).

---

## 14. Project-owner knowledge section

### 14.1 Project in 60 seconds
BD QuickMart is a Flutter + React + Spring Boot quick-commerce app. Customers browse products, build a cart and place cash-on-delivery orders; admins manage categories, products, stock and orders in a web console and approve riders; riders go online, receive assigned deliveries and mark them delivered. Everything talks to one stateless JWT-secured Spring Boot API backed by Supabase PostgreSQL. Prices and stock are decided only by the backend; order steps follow a server-enforced state machine. Phase 1 is implemented and locally verified; deployment exists but full on-device production E2E is still outstanding.

### 14.2 Architecture in simple language
Think of the backend as the only place that knows the truth. The three client apps are different views onto that truth: the customer app reads the catalog and creates orders, the admin web maintains catalog/stock and assigns work, and the rider app reports delivery progress. They never write to the database directly and never decide prices. JWT tokens identify who is calling, and the backend re-checks the user's role and status from the database on every request.

### 14.3 Why each technology exists
- **Spring Boot + JPA**: one reliable transactional API; stock and orders must be created atomically.
- **PostgreSQL/Supabase + Flyway**: durable relational data with versioned schema changes owned by a DDL role, separate from the runtime role.
- **JWT + BCrypt**: stateless authentication that works across web/mobile without server sessions; refresh rotation limits token theft.
- **Flutter/Dio/Provider/go_router**: one codebase per mobile platform, with a shared HTTP client and simple notifier-based state.
- **React/TypeScript/Vite**: fast admin console with typed API calls and strict linting.
- **Render/Vercel**: container for the backend, static hosting for admin; both auto-deploy from `main`.

### 14.4 Important files to know first
1. `backend/src/main/java/com/bdquickmart/config/SecurityConfig.java` — the entire access-control model.
2. `backend/src/main/java/com/bdquickmart/modules/auth/AuthService.java` and `JwtAuthenticationFilter.java` — login/refresh and per-request authority rebuilding.
3. `backend/src/main/java/com/bdquickmart/modules/order/OrderService.java` and `OrderStatus.java` — checkout and the order state machine.
4. `backend/src/main/java/com/bdquickmart/modules/catalog/CatalogService.java` — product visibility rules (including the zero-stock fix).
5. `backend/src/main/java/com/bdquickmart/modules/inventory/InventoryService.java` + `InventoryRepository.java` — locking and stock audit.
6. `backend/src/main/resources/db/migration/V1__init_auth_schema.sql` and `V2__commerce_schema.sql` — the actual schema.
7. `backend/src/main/resources/application.yml` and `render.yaml` — all runtime configuration.
8. `customer-app/lib/core/network/api_client.dart`, `customer-app/lib/features/cart/state/cart_controller.dart`, `customer-app/lib/features/cart/presentation/checkout_screen.dart` — customer HTTP/cart/checkout.
9. `rider-app/lib/features/delivery/presentation/delivery_screen.dart` — the rider workflow buttons.
10. `admin-web/src/app/router.tsx`, `admin-web/src/features/api/commerce.ts`, `admin-web/src/features/api/../auth/*` — admin routes, API surface and session.

### 14.5 How to explain each major feature
- **Catalog visibility:** "Every product is stored with an inventory row at zero stock. The customer API returns all available products; zero-stock ones are shown with an 'Out of stock' badge and cannot be added to the cart until an admin sets stock."
- **Checkout safety:** "The client sends only product IDs and quantities. The server recomputes prices, locks each inventory row, deducts stock, writes the order and audit records in one transaction, and treats a repeated idempotency key as a retry of the same order."
- **Rider onboarding:** "Riders self-register as PENDING, can log in but cannot use the rider API until an ADMIN approves them; approval changes the database status, which the JWT filter sees on the very next request."
- **Tracking:** "There is no working live push yet; the customer detail screen polls the order endpoint every five seconds, which is honest about the WebSocket handler being a no-op."

### 14.6 Viva / interview Q&A (grounded in the code)

**Q: Why this architecture?**
A: Three different clients need one consistent set of business rules. A single Spring Boot API with JPA transactions lets pricing, stock and order state be enforced centrally, while Flutter and React remain thin views.

**Q: How do the frontends talk to the backend?**
A: HTTPS JSON under `/api/v1`. Admin uses axios with Vite `VITE_*` values baked at build time; Flutter uses Dio with `String.fromEnvironment` dart-defines and an optional runtime server override. All use the shared `ApiResponse` envelope and attach a bearer token.

**Q: How does JWT auth work?**
A: Login issues an HS256 access token (15 min) and a refresh token (7 days). The refresh token is stored only as a SHA-256 hash with a family ID; rotation revokes the old token, and replay revokes the family. The filter validates the bearer, then rebuilds authorities from the database on every request.

**Q: How is RBAC implemented?**
A: Six roles in `UserRole`; no role hierarchy. `SecurityConfig` matches path patterns to literal authorities (`ROLE_*`, `PERM_RIDER_ACTIVE`, `PERM_APPROVE_RIDERS`, `PERM_PROVISION_PRIVILEGED`). The JWT filter grants permissions based on the live DB row and status.

**Q: How is inventory consistent?**
A: `InventoryRepository.findByProductIdForUpdate` uses `PESSIMISTIC_WRITE` (`SELECT … FOR UPDATE`). Deduction, order creation and adjustment records share one `@Transactional`; a CHECK constraint prevents negative stock.

**Q: How is an order created?**
A: `POST /customer/checkout` with an idempotency key and `{productPublicId, quantity}` items. The service deduplicates by key, locks stock, snapshots price/name into `order_items`, writes the order and a PENDING event, and returns 201.

**Q: How does a rider get assigned?**
A: Admin calls `POST /admin/orders/{id}/assign`. The order must be CONFIRMED or READY_FOR_PICKUP, the rider must be ACTIVE, and the rider must have no active assignment. The order moves to ASSIGNED and the rider sees it via `/rider/orders/assigned`.

**Q: What happens when a product has zero stock?**
A: It is still returned by the customer catalog with `inStock=false`; the Add button is disabled and checkout rejects it server-side. Stock is created at zero, so an admin must set stock before the product is orderable (this is the bug fixed in `a9741ba`).

**Q: How are migrations managed?**
A: Flyway SQL files in `backend/src/main/resources/db/migration`; applied manually with `mvn flyway:migrate` using DDL credentials. Runtime has Flyway disabled and Hibernate `ddl-auto=none`.

**Q: How is the project deployed?**
A: Backend as a Render Docker service built from `backend/Dockerfile`; admin web as a Vercel Vite site configured by `admin-web/vercel.json`; mobile apps as release-signed APKs built with production dart-defines and placed in `installers/`.

**Q: What if the backend is unavailable?**
A: `/api/v1/health` always returns 200 while the app process is up (even with a DB outage) and reports `database: DOWN` in the body; `/actuator/health/readiness` includes the DB and can return 503. Render uses liveness so a transient DB outage does not restart the service. Clients surface connection/timeout errors through `ApiException`/`ApiError` and show inline error states.

---

## 15. Final verification checklist

- [x] Every documented source path exists (verified by directory listings and file reads).
- [x] Endpoints cross-checked against the actual controllers; live `/v3/api-docs` lists the Phase 1 paths.
- [x] Database tables/constraints cross-checked against `V1`/`V2` SQL and JPA entities.
- [x] Feature statuses cross-checked against implementation and executed tests (not screens alone).
- [x] Commands checked against `pom.xml`, `package.json`, `pubspec.yaml` and deployment docs.
- [x] No secrets reproduced; only variable names and public example URLs are documented.
- [ ] Live authenticated business flows and the deployed effect of the latest catalog fix — **not verifiable here** (no production credentials).
- [ ] Real-PostgreSQL Testcontainers tests (9) — **skipped** (Docker unavailable).
- [ ] Physical-device APK installation and end-to-end run — **not performed**.

---

## 16. Phase 2 — Operational Features (roadmap and living progress)

Phase 2 adds operational features on top of the completed Phase 1 foundation. This section is maintained as part of every Phase 2 implementation task (see the mandatory living-documentation rule in the Phase 2 brief). Statuses below are only advanced when code and tests actually exist locally; `DEPLOYED`/`VERIFIED` additionally require deployment evidence and are never claimed from local tests alone.

### 16.1 Verified Phase 1 baseline (re-run 2026-11-21, before Phase 2)

| Component | Command | Result |
|---|---|---|
| Backend | `mvn -B clean verify` | 78 tests, 0 failures, 0 errors, 9 skipped, BUILD SUCCESS |
| Admin web | `npm run lint` / `npm run build` | 0 warnings, 0 errors; Vite build success |
| Customer app | `flutter analyze` / `flutter test` | No issues; 18 tests passed |
| Rider app | `flutter analyze` / `flutter test` | No issues; 16 tests passed |

Git baseline: branch `main`, HEAD `a9741ba` (catalog visibility fix), working tree clean apart from this document. The catalog behaviour (out-of-stock products visible with `inStock=false`, purchase still rejected) is treated as a Phase 1 invariant that Phase 2 must not regress.

**Post-M2.1 regression (same day, local only):** backend `mvn -B clean verify` → **82 tests, 0 failures, 0 errors, 9 skipped**; customer `flutter analyze`/`flutter test` → clean / **22 passed**; rider and admin-web baselines unchanged and re-run at final verification. These are local results — nothing was deployed or production-verified.

### 16.2 Dependency analysis (all ten Phase 2 features)

| # | Feature | Existing foundation it depends on | New persistence required | Cross-cutting risk | Why it sits where it does |
|---|---|---|---|---|---|
| 1 | Order history | `orders`, `order_items`, `order_status_events` (V2), `OrderResponse`, `OrderService.listForCustomer/getOrder`, customer RBAC | None (pagination only if added) | Low | Read-only view over Phase 1 data; no new contract needed. |
| 2 | Reorder | Order history (source order) + current catalog price (`ProductEntity.effectivePrice()`) + current stock (`InventoryRepository`) + `CartController` | None if implemented as a **reorder preview** that feeds the existing cart/checkout | Medium — must never reuse historical price or stock, and must support partial reorder | Cheapest correct design reuses the authoritative checkout; adding it next avoids duplicating pricing logic later. |
| 3 | Wishlist | `products`, customer auth | `wishlists` (user + product, UNIQUE pair) | Low | Independent of orders; simple new table and customer-only APIs. |
| 4 | Low-stock alerts | `inventory.reorder_threshold`, `InventoryRepository.findLowStock()`, admin stock APIs | None, or a small alert-state table only if dedup must survive restarts | Low | Uses an existing field; also produces the first real "operational alert" trigger. |
| 5 | Coupons | `OrderService.checkout` atomic transaction, pricing/totals, idempotency | `coupons`, `coupon_usages` | **High** — touches checkout totals and must be transaction-safe and abuse-resistant | Front-loaded before notifications/analytics so later features can observe discounted revenue. Needs its own concurrent-usage tests. |
| 6 | Notifications | Order lifecycle transitions, rider assignment, low-stock (M2.3), coupons (M2.4), reviews (M2.5) | `notifications` (recipient, type, payload, read flag, timestamps) | Medium — trigger quality depends on earlier features | Deliberately after the trigger-producing features. Implement core infra + order/rider/low-stock triggers here; extend triggers as later features land. Polling first (no new real-time infrastructure). |
| 7 | Rider earnings | Completed (`DELIVERED`) orders, rider identity, order totals | `rider_earnings` (rider + order, UNIQUE pair, amount, earned/paid distinction) | Medium — must dedupe per order; do **not** invent payout completion | Independent of coupons/reviews; "earned" is computed from real delivered orders, "paid" stays explicitly unimplemented. |
| 8 | GPS tracking | Active delivery/assignment, rider + customer apps, platform permissions | `rider_locations` (current fix per rider/order, recorded-at) | **High** — mobile permissions, battery, privacy, stale data UX | Last mobile-heavy feature; needs careful interval/privacy rules and a real customer-side tracking screen. |
| 9 | Admin analytics | All persisted data above (orders, products, inventory, riders, reviews, coupon usage) | None (read-only aggregation) | Low in code, high in data completeness | Intentionally last so it can aggregate every Phase 2 dataset instead of being rewritten. |

### 16.3 Roadmap milestones

The suggested order is kept because the dependency analysis above supports it; two refinements are recorded explicitly:

- **M2.1 — Order history + Reorder** (backend + customer app). Reorder is a *preview* endpoint served from current catalog/inventory data, feeding the existing cart and checkout — no duplicate pricing logic, no new order-creation path.
- **M2.2 — Wishlist** (backend + customer app, new `wishlists` table).
- **M2.3 — Low-stock alerts** (backend query + admin UI; threshold already persisted per product via `inventory.reorder_threshold`).
- **M2.4 — Coupons** (backend validation + checkout integration first, then admin CRUD and customer apply/remove UI). Highest-risk milestone; transaction and concurrency tests are mandatory.
- **M2.5 — Ratings and reviews** (new `reviews` table, eligibility from delivered orders, product rating aggregation, admin moderation view).
- **M2.6 — Notifications** (persistent history, read/unread, polling-based UI for customer/rider/admin; wire triggers from order lifecycle, assignment, low stock; extend to coupons/reviews when convenient).
- **M2.7 — Rider earnings** (new `rider_earnings` table from delivered orders, rider history + filters, admin view; earned ≠ paid).
- **M2.8 — GPS tracking** (rider location updates during active delivery only, customer live view with stale/unavailable states, privacy and battery controls).
- **M2.9 — Admin analytics** (real DB-backed aggregations, date filters, status distribution, sales/rider performance; dashboard UI with loading/empty/error states).

Order adjustments vs. the suggested list: **none of the positions changed**. The only refinements are (a) notifications is explicitly split into "core + available triggers now, extend later", and (b) coupons is flagged as the checkpoint that must not destabilise the Phase 1 checkout transaction.

### 16.4 Phase 2 progress tracker

Statuses: NOT STARTED · IN PROGRESS · IMPLEMENTED · TESTED · DEPLOYED · VERIFIED.

| Feature | Status | Backend | Customer | Rider | Admin | Tests | Notes |
|---|---|---|---|---|---|---|---|
| Order history | DEPLOYED | Added `GET /customer/orders/page` (bounded 1–50) keeping legacy list; ownership enforced | Paged list with date, retry, "Load more", reorder shortcut | — | — | 2 backend tests in `OrderReorderIntegrationTest`; 1 Flutter test | Deployed 2026-12-25 (Render OpenAPI `/api/v1/customer/orders/page` confirmed); phone E2E pending — not yet VERIFIED |
| Reorder | DEPLOYED | Added `POST /customer/orders/{id}/reorder`: current price/availability/stock, ownership, read-only | `ReorderScreen` with partial reorder + current prices → cart | — | — | 2 backend tests; 3 Flutter tests incl. stock clamp | Preview only; checkout stays authoritative; deployed 2026-12-25 (OpenAPI path confirmed); phone E2E pending |
| Wishlist | DEPLOYED | `V3__wishlist_schema.sql`, `WishlistService`, `CustomerWishlistController` (4 endpoints), DTOs; idempotent + ownership-scoped | `WishlistScreen`, heart toggles on cards/detail, `WishlistApi`, `WishlistController`; loading/empty/error/retry | — | — | 6 backend integration + 2 migration SQL; 5 Flutter tests | V3 applied in production 2026-12-25 (table + UNIQUE pair verified, 0 rows); backend deployed (OpenAPI paths confirmed); phone E2E pending — not yet VERIFIED |
| Low-stock alerts | DEPLOYED | V4 index/view; `listLowStock` + `setThreshold`; 2 secured endpoints; dashboard count made consistent (excludes soft-deleted); 8 integration + 2 SQL tests | — | — | `LowStockPage` with filters, counts, threshold editor, refresh/empty/error states; lint+build clean; no test runner | V4 applied in production 2026-12-25 (partial index + view verified); Render OpenAPI + Vercel bundle (`Low-stock`/`lowStock`) confirmed; phone E2E pending — not yet VERIFIED |
| Step 1 stabilization | DEPLOYED | Catalog search+category combined, activeOnly filters `is_active`, soft-delete always excluded; `GET /rider/availability`; WebSocket origins restricted to `app.cors.allowed-origins` | Wishlist/reorder UI from M2.1–M2.2; locale switch persisted; release-signed APK v0.1.0+2 | Server-restored online state; locale switch persisted; release-signed APK v0.1.0+2 | Low-stock page deployed on Vercel | Backend 107 tests (+7), customer 29 (+2), rider 20 (+4); admin lint/build clean | Deployed 2026-12-25; prod health/liveness/OpenAPI/CORS checked; phone E2E checklist written; release keystore outside repo (`D:/keys/bdquickmart-release.jks`) — not VERIFIED until phone run |
| Step 2 (smart search, recommendations, AI chat, cleanup) | IMPLEMENTED + TESTED (backend/admin), NOT DEPLOYED | Trigram search/sort/filters/suggest (V5), SQL recommendations (V6), Groq chatbot with tools/rate limit/fallback, error status mapping, rider assignment validation, admin reject/filters, demo seeder; backend 141 tests (0 fail, 9 skipped), admin lint/build clean | Search suggestions, filters, backend sort, Buy again / Popular / FBT strips, AI chat screen + widget tests (written, Flutter not run); version 0.2.0+3 | — | OrdersPage REJECTED + READY_FOR_PICKUP assignment + error display; ProductsPage backend filters/sort + `nameBn`; `FeaturePage` removed; `riderApi.pending` fixed | Backend 141 (+34), customer tests written but not run, admin lint/build clean; CODE_GUIDE checker OK | Branch `step2-ai-search`; V5/V6 not yet applied to production; v0.2.0 APKs and GitHub Release not yet built/published; phone E2E pending — not DEPLOYED/VERIFIED |
| Coupons | NOT STARTED | — | — | — | — | — | High-risk: checkout transaction |
| Ratings and reviews | NOT STARTED | — | — | — | — | — | Eligibility from delivered orders |
| Notifications | NOT STARTED | — | — | — | — | — | Polling first; no fake events |
| Rider earnings | NOT STARTED | — | — | — | — | — | Earned ≠ paid |
| GPS tracking | NOT STARTED | — | — | — | — | — | Privacy/battery/stale handling |
| Admin analytics | NOT STARTED | — | — | — | — | — | Last: aggregates all data |

### 16.5 Phase 2 chronological changelog

- **2026-11-21** — Phase 2 started. Repo inspected, `PROJECT_KNOWLEDGE.md` validated, Phase 1 baseline re-run and recorded above (all green). Dependency analysis and roadmap added to this section before any code was changed. No application source modified yet.
- **2026-11-21 — M2.1 Order history + Reorder (TESTED, not deployed).**
  - *What changed:* paged order history and a server-side reorder preview that re-evaluates every line against current price/availability/stock; partial reorder with blocker feedback; available lines feed the existing cart/checkout (no duplicate pricing, no new order-creation path).
  - *Why:* "pagination where appropriate" and reorder must never reuse historical prices/stock.
  - *Files added:* backend `dto/OrderPageResponse.java`, `dto/ReorderResponse.java`, `dto/ReorderItemResponse.java`, `src/test/.../OrderReorderIntegrationTest.java`; customer `features/orders/presentation/reorder_screen.dart`, `test/order_test.dart`.
  - *Files modified:* `OrderRepository.java` (paged query), `OrderService.java` (`CatalogService` injection, `listForCustomerPaged`, `reorder`, `requireCustomer`), `CustomerOrderController.java` (2 endpoints); customer `order_models.dart` (3 models + date helper), `order_api.dart` (2 methods), `orders_screen.dart` (paging/date/retry/reorder), `app_router.dart` (reorder route).
  - *Removed:* none. *DB migrations:* none (read-only over V2 schema). *Config/env:* none.
  - *Business rules:* `size` 1–50 (default 10); ownership checked on both history and reorder; blocker codes `PRODUCT_REMOVED`/`PRODUCT_UNAVAILABLE`/`OUT_OF_STOCK`; `suggestedQuantity = min(requested, current stock)`; preview writes nothing and is not a price quote.
  - *Tests:* backend 82 tests (0 failures, 9 skipped); customer 22 tests, analyze clean.
  - *Status:* TESTED locally. NOT deployed, NOT production-verified. Customer APK rebuilt with production dart-defines (see `apps/README.md`).
- **2026-11-21 — M2.2 Wishlist (TESTED, not deployed).**
  - *What changed:* persistent, user-specific wishlist with idempotent add, remove, current-state list and a server-validated move-to-cart line; wishlist heart toggles on product cards/detail and a dedicated screen with loading/empty/error+retry states.
  - *Why:* wishlist must survive restarts, forbid duplicate entries, never snapshot stale price/stock, and not create a second cart/checkout authority.
  - *Files added:* backend `db/migration/V3__wishlist_schema.sql`, `modules/wishlist/{WishlistEntity,WishlistRepository,WishlistService,CustomerWishlistController}.java`, `modules/wishlist/dto/{AddWishlistRequest,MoveToCartRequest,WishlistItemResponse,WishlistResponse,WishlistCartLineResponse}.java`, `src/test/.../{WishlistIntegrationTest,V3WishlistMigrationSqlTest}.java`; customer `features/wishlist/{domain/wishlist_models.dart,data/wishlist_api.dart,state/wishlist_controller.dart,presentation/wishlist_screen.dart}`, `test/wishlist_test.dart`.
  - *Files modified:* `BaseIntegrationTest.java` (wishlist cleanup before parents); customer `core/network/api_client.dart` (optional `queryParameters` on `post`), `core/router/app_router.dart` (`/home/wishlist`), `core/widgets/customer_nav.dart` (6th destination), `app/app.dart` + `main.dart` (`WishlistController` provider/wiring), `features/home/presentation/home_screen.dart` + `features/products/presentation/product_detail_screen.dart` (heart toggles), `test/app_test.dart` + `test/catalog_test.dart` (provide `WishlistController`).
  - *Removed:* none. *DB migrations:* **V3 must be applied to production** before the new endpoints work. *Config/env:* none.
  - *Business rules:* UNIQUE `(user_id, product_id)`; add is idempotent; deleted/unavailable products rejected on add, out-of-stock allowed but flagged; list always re-reads current price/availability/stock with statuses `AVAILABLE`/`OUT_OF_STOCK`/`UNAVAILABLE`/`DELETED`; move-to-cart clamps to current stock, uses current price, `remove=true` default clears the entry, reserves no stock and creates no order; ownership derived from JWT principal throughout.
  - *Tests:* backend 90 tests (0 failures, 9 skipped) incl. 6 new wishlist integration + 2 migration SQL; customer 27 tests, analyze clean; rider 16 tests; admin lint/build clean.
  - *Status:* TESTED locally. NOT deployed, NOT production-verified. Customer APK rebuilt with production dart-defines (see `apps/README.md`).
- **2026-11-21 — M2.3 Low-Stock Alerts (TESTED, not deployed).**
  - *What changed:* a database-backed, derived-state low-stock model over the already-persisted `inventory.reorder_threshold`; secured reporting and threshold-update APIs; an admin console page with real filters, counts and threshold editing. No alert records are created, so duplicate/repeated alerts are impossible and replenishment resolves an alert automatically.
  - *Why:* make operational stock alerts consistent, queryable and configurable without introducing a second source of truth or a notification table (notifications belong to M2.6).
  - *Files added:* backend `db/migration/V4__inventory_low_stock.sql`, `modules/inventory/dto/{LowStockItemResponse,LowStockResponse,ThresholdUpdateRequest}.java`, `src/test/.../{LowStockIntegrationTest,V4InventoryLowStockSqlTest}.java`; admin `src/pages/LowStockPage.tsx`.
  - *Files modified:* backend `InventoryRepository.java` (`countActiveLowStock`), `InventoryService.java` (`listLowStock`, `setThreshold`, consistent `countLowStock`), `AdminInventoryController.java` (2 endpoints); admin `src/types/index.ts`, `src/features/api/commerce.ts`, `src/app/router.tsx`, `src/components/layout/AdminLayout.tsx`, `src/pages/InventoryPage.tsx` (link).
  - *Removed:* none. *DB migrations:* V4 (partial index + view; no column change — V2 already persists the threshold). **V4 must be applied to production** for the index/view; the API works from the V2 column alone. *Config/env:* none.
  - *Business rules:* `quantity <= threshold` is inclusive LOW; `quantity == 0` is `OUT_OF_STOCK` (also low); replenishment above threshold resolves; threshold changes re-evaluate immediately and write no stock audit row; new products start at 0/5; missing threshold defaults to 5; soft-deleted products excluded from both report and dashboard count; no alert rows → no duplicates.
  - *Tests:* backend 100 tests (0 failures, 9 skipped) incl. 8 new integration + 2 migration SQL; admin lint 0 warnings/errors and build success; customer 27 tests and rider 16 tests re-run unchanged; no APK rebuild (no Flutter changes).
  - *Status:* TESTED locally. NOT deployed, NOT production-verified. Admin Web has **no automated test runner**, so UI verification is limited to lint/build and source inspection.
- **2026-12-26 — Step 2 (search + sort, recommendations, Groq AI chatbot, cleanup, CODE_GUIDE maintenance; TESTED locally on backend/admin, NOT DEPLOYED).**
  - *Branch:* `step2-ai-search` from `main` (`6827bca`); logical commits per area.
  - *Backend search/sort (V5):* `V5__search_schema.sql` (`pg_trgm`, nullable `products.name_bn`, GIN trigram indexes, `product_keywords`, `search_synonyms` + small seed); `ProductSearchService`, `ProductSearchRepository` (named params + static ORDER BY whitelist; H2 fallback `TrigramSimilarity`), `ProductSort`, `ProductSearchCriteria`; `GET /customer/products` accepts `q`/`search`, `categoryId`, `minPrice`, `maxPrice`, `inStock`, `sort`, `page`, `size`; new `GET /customer/products/suggest?q=` (max 8); admin product list uses the same filters/sort.
  - *Recommendations (V6):* `V6__recommendation_indexes.sql`; `RecommendationService`, `CustomerRecommendationController`; new endpoints `GET /customer/products/{publicId}/frequently-bought-together`, `GET /customer/recommendations/buy-again`, `GET /customer/products/popular`; `OrderItemRepository` JPQL aggregates; exclude unavailable/deleted/out-of-stock.
  - *AI chatbot:* `AppProperties.Ai` + `app.ai.*` env; `AiChatService` (tool loop max 4 iterations / 15 s, sanitisation, history last 10 turns, fallback, one retry with backoff, metadata-only INFO logs), `AiToolService` (5 tools, own-orders scoping, recipe ingredient mapping), `GroqClient` (JDK HttpClient, default model `openai/gpt-oss-120b`, base URL `https://api.groq.com/openai/v1`), `AiRateLimiter` (20/min per user in memory), `CustomerChatController` (`POST /customer/chat`), `AiStatusController` (`GET /ai/status`); disabled unless `AI_ENABLED=true` + `GROQ_API_KEY`; `.env.example` and `render.yaml` list names only (`GROQ_API_KEY` `sync: false`).
  - *Cleanup/fixes:* `ApiCode.toHttpStatus()` + `GlobalExceptionHandler.handleBusiness` use correct HTTP statuses; `MethodArgumentTypeMismatchException` → 400; `OrderService.assignRider` requires `READY_FOR_PICKUP`, rejects offline (`BDQM-0413`) / non-active (`BDQM-0414`) riders; admin `OrdersPage` adds REJECTED for PENDING, assigns only READY_FOR_PICKUP, shows errors; `riderApi.pending` typed `UserResponse[]`; `FeaturePage.tsx` and unused `orderApi.availableAssignments` removed; `ProductsPage` backend filters/sort + `nameBn`; app READMEs rewritten; app versions `0.2.0+3`.
  - *Demo seeder:* `DemoProperties`, `DemoDataSeeder`, `DemoSeedRunner`; local-DB guard or `CONFIRM_PROD_SEED=yes`; dry-run; scoped cleanup.
  - *Customer app (not run):* search suggestions with debounce, filters, backend sort, Buy again / Popular / FBT strips, `ChatScreen` with product cards/add-to-cart/action chips/errors, localization strings, `test/features_test.dart`.
  - *Tests:* backend `mvn -B clean verify` → **141 tests, 0 failures, 0 errors, 9 skipped**; admin `npm run lint` 0 warnings/errors and `npm run build` success; `scripts/check-code-guide.sh` OK (5 guides, 61 endpoints). Flutter analyze/test and v0.2.0 APK build **not run** (no Flutter SDK).
  - *Docs:* all five CODE_GUIDE.md updated (new files, endpoint tables + total 61, V5/V6, ER diagrams, chatbot/rate-limit sequence diagrams, fixed bugs, new Q&As, "How to keep this guide updated"), checker scripts + CI workflow, `PHONE_E2E_CHECKLIST.md` Step 2 sections + demo prompts, `DEPLOYMENT.md` manual V5/V6 + AI env + EXPLAIN, `environment-variables.md`, `local-setup.md`, `installers/RELEASE_NOTES_v0.2.0.md`.
  - *Status:* backend/admin TESTED locally; production migration V5/V6, Render/Vercel deploy verification, Flutter checks and v0.2.0 APK/GitHub Release still pending manual action. Not DEPLOYED, not VERIFIED.
- **2026-12-25 — Step 1 stabilization (DEPLOYED, not yet VERIFIED).**
  - *Migrations:* production inspected read-only; V2 tables were present but `flyway_schema_history` only had V1. V3 (wishlists table, `UNIQUE (user_id, product_id)`, FKs/index) and V4 (partial index `idx_inventory_low_stock_active`, view `low_stock_products`) applied in order in a transaction; verified table/constraints/index/view exist and all pre-existing row counts unchanged (`wishlists` = 0). Flyway history anomaly documented as known issue #13 (manual reconciliation needed).
  - *Backend fixes:* `CatalogService.listProducts` combines search + `categoryId`; `listCategories(activeOnly)` filters `is_active` while always excluding soft-deleted rows; added `GET /api/v1/rider/availability`; `WebSocketConfig` uses the same configured origins as HTTP CORS via `AppProperties`/`WebConfig` (no wildcard) with `/ws/tracking` still working.
  - *App fixes:* customer and rider Profile language radios now switch and persist locale via `LocaleController`; rider dashboard restores online/offline state from `GET /rider/availability` on load/refresh.
  - *Build/signing:* release `signingConfig` reads git-ignored `android/key.properties` (no debug fallback) in both apps; `key.properties.example` committed; keystore generated outside repo at `D:/keys/bdquickmart-release.jks`; `versionCode` bumped to 2 (versionName 0.1.0); stale installer APKs replaced with release-signed `BD-Quick-Mart-Customer-v0.1.0.apk` and `BD-Quick-Mart-Rider-v0.1.0.apk` plus `SHA256SUMS.txt`/`README.md`; `apps/README.md` redirects to `installers/README.md`.
  - *Tests:* backend 107 (0 fail, 9 skipped), customer 29, rider 20, admin lint/build clean; new backend tests for catalog filters (2), rider availability (2), WebSocket origins (3); new Flutter tests for locale persistence/Profile switching (2 each app) and rider availability/dashboard restore (2).
  - *Deploy/verification:* merged to `main` and pushed (Render + Vercel auto-deployed). Production checks: liveness 200, `/api/v1/health` 200 `database: UP`, `/v3/api-docs` 47 paths including wishlist (4), low-stock GET + threshold PUT, reorder, paged orders and rider availability GET/POST; CORS preflight from `https://bdquickmart.vercel.app` 200 with allow-origin/credentials; Vercel bundle contains low-stock UI and live host only. M2.1–M2.3 advanced to **DEPLOYED**; **VERIFIED** waits for the real-phone run in `docs/development/PHONE_E2E_CHECKLIST.md`. Scripted production E2E was skipped (no QA test credentials provided).
