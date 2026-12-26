# BD QuickMart — Backend Code Guide (Viva Reference)

This guide explains the backend of BD QuickMart from the real source code.
Every path is relative to the repository root (`BD-Quickmart-`).
No secrets are shown here; where a value is needed, a placeholder like
`<your-jwt-secret>` is used.

**Simple rule for the viva:** the backend is ONE Spring Boot application
("modular monolith"). Each business area is a package under
`backend/src/main/java/com/bdquickmart/modules/`. Controllers receive HTTP,
services hold business rules, repositories talk to PostgreSQL.

> সহজ বাংলায়: ব্যাকএন্ড হলো একটাই Spring Boot অ্যাপ। প্রতিটি ফিচার
> (auth, catalog, order, inventory, rider, wishlist) আলাদা package-এ থাকে।
> Controller = দরজা, Service = নিয়ম, Repository = ডেটাবেস।

---

## A. Purpose and Tech Stack

| Item | Value (from `backend/pom.xml`) |
|---|---|
| Language / runtime | Java 21 |
| Framework | Spring Boot 3.5.6 (parent POM) |
| Build tool | Apache Maven |
| Web | `spring-boot-starter-web` (REST JSON) |
| Validation | `spring-boot-starter-validation` (Jakarta Bean Validation) |
| Security | `spring-boot-starter-security`, JWT with `jjwt` 0.12.6 (HS256) |
| Persistence | `spring-boot-starter-data-jpa` (Hibernate), PostgreSQL driver 42.7.7 |
| Migrations | Flyway 11.7.2 SQL files in `backend/src/main/resources/db/migration/` (applied out-of-band, `spring.flyway.enabled=false` by default) |
| API docs | `springdoc-openapi` 2.8.13 → Swagger UI at `/swagger-ui.html`, JSON at `/v3/api-docs` |
| Health | `spring-boot-starter-actuator` → `/actuator/health/liveness`, `/actuator/health/readiness` |
| WebSocket | `spring-boot-starter-websocket` → endpoint `/ws/tracking` (placeholder handler) |
| Tests | JUnit 5 + Spring Boot Test + H2 in PostgreSQL mode; 23 test files under `backend/src/test/java/com/bdquickmart/` |

Entry point: `backend/src/main/java/com/bdquickmart/BdQuickMartApplication.java`
(`@SpringBootApplication`, `@ConfigurationPropertiesScan`,
`@EnableJpaAuditing(dateTimeProviderRef = "auditingDateTimeProvider")`).

---

## B. Folder Tree (2–3 levels)

```
backend/
├── pom.xml                      Maven build, dependencies, Java 21
├── Dockerfile                   Multi-stage build → eclipse-temurin:21-jre runtime, non-root user bdqm, EXPOSE 8080 10000
└── src/
    ├── main/
    │   ├── java/com/bdquickmart/
    │   │   ├── BdQuickMartApplication.java   Spring Boot main class
    │   │   ├── common/          Shared API envelope, error codes, exceptions, trace filter
    │   │   │   ├── api/         ApiResponse, ApiResponses, ApiCode, HealthController
    │   │   │   ├── exception/   Business exceptions + GlobalExceptionHandler
    │   │   │   └── util/        TraceIdFilter
    │   │   ├── config/          Security, CORS, WebSocket, JWT, OpenAPI, DB URL, bootstrap
    │   │   └── modules/
    │   │       ├── auth/        Register/login/refresh/logout/me, JWT filter, refresh tokens
    │   │       ├── user/        User entity, roles, account status, repository
    │   │       ├── catalog/     Categories and products (service, entities, DTOs)
    │   │       ├── customer/    Customer catalog + order controllers, role probe
    │   │       ├── admin/       Admin catalog, inventory, order, rider, user controllers
    │   │       ├── inventory/   Stock levels, adjustments, low-stock report
    │   │       ├── order/       Checkout, order lifecycle state machine, reorder, dashboard
    │   │       ├── rider/       Rider availability, assigned deliveries, status updates
    │   │       ├── wishlist/    Customer wishlist + move-to-cart
    │   │       └── ai, analytics, cart, delivery, notification, payment, product, store, tracking
    │   │                        Placeholder packages (only package-info.java, no code)
    │   └── resources/
    │       ├── application.yml             Main configuration (env-var driven)
    │       ├── META-INF/spring.factories   Registers DatabaseUrlEnvironmentPostProcessor
    │       └── db/migration/               V1–V4 Flyway SQL migrations
    └── test/
        ├── java/com/bdquickmart/           Integration + unit tests (H2 PostgreSQL mode)
        └── resources/application-test.yml  Test profile
```

---

## C. File-by-File Table

### C.1 Entry point and `common/`

| File | What it does | Key classes/functions | Talks to |
|---|---|---|---|
| `backend/src/main/java/com/bdquickmart/BdQuickMartApplication.java` | Spring Boot entry point; enables config-property scanning and JPA auditing with the injected `Clock` | `BdQuickMartApplication.main` | Whole Spring context |
| `backend/src/main/java/com/bdquickmart/common/api/ApiCode.java` | Enum of business codes `BDQM-xxxx` (success, validation, auth, not found, conflict, server errors) | `SUCCESS`, `VALIDATION_ERROR`, `UNAUTHORIZED`, `INVALID_CREDENTIALS`, `FORBIDDEN`, `NOT_FOUND`, `CONFLICT`, `TOKEN_INVALID`, `TOKEN_EXPIRED`, `ACCOUNT_DISABLED`, `UNPROCESSABLE_ENTITY`, `INTERNAL_ERROR`, `SERVICE_UNAVAILABLE` | Used by exceptions and `ApiResponse` |
| `backend/src/main/java/com/bdquickmart/common/api/ApiResponse.java` | Standard JSON envelope for every response: `success, code, message, data, path, timestamp, traceId` | record `ApiResponse<T>`, `success(...)`, `error(...)` | All controllers |
| `backend/src/main/java/com/bdquickmart/common/api/ApiResponses.java` | Helper builders that fill `path` and `traceId` from the `HttpServletRequest` | `success(data, request)`, `success(data, message, request)` | All controllers |
| `backend/src/main/java/com/bdquickmart/common/api/HealthController.java` | `GET /api/v1/health`; runs a short-timeout DB probe on a daemon thread and always returns 200 (liveness) with DB status | `health()`, `probeDatabase()` | DataSource |
| `backend/src/main/java/com/bdquickmart/common/exception/BadRequestException.java` | Signals an invalid request (HTTP 400) | `BadRequestException` | `GlobalExceptionHandler` |
| `backend/src/main/java/com/bdquickmart/common/exception/BusinessException.java` | Business rule violation carrying an `ApiCode` and message (mapped to HTTP 422) | `BusinessException(ApiCode, message)` | Services, `GlobalExceptionHandler` |
| `backend/src/main/java/com/bdquickmart/common/exception/DuplicateResourceException.java` | Duplicate email/phone/SKU/name etc. (HTTP 409) | `DuplicateResourceException` | `AuthService`, `CatalogService`, `GlobalExceptionHandler` |
| `backend/src/main/java/com/bdquickmart/common/exception/ResourceNotFoundException.java` | Missing entity (HTTP 404) | `ResourceNotFoundException` | Services, `GlobalExceptionHandler` |
| `backend/src/main/java/com/bdquickmart/common/exception/GlobalExceptionHandler.java` | `@RestControllerAdvice`; maps each exception to `ApiResponse` error with proper HTTP status and `BDQM` code | `handleNotFound`, `handleBusiness`, `handleValidation`, `handleConstraintViolation`, `handleUnreadable`, `handleAuthentication`, `handleAccessDenied`, `handleInvalidCredentials`, `handleAccountDisabled`, `handleInvalidRefreshToken`, `handleBadRequest`, `handleDuplicate`, `handleDataIntegrity`, `handleUnexpected`, `build` | All controllers |
| `backend/src/main/java/com/bdquickmart/common/util/TraceIdFilter.java` | Servlet filter at highest precedence; reads or creates `X-Trace-Id`, puts it in MDC key `traceId` and request attribute for logs and responses | `TraceIdFilter.doFilterInternal` | Every request, logging |

### C.2 `config/`

| File | What it does | Key classes/functions | Talks to |
|---|---|---|---|
| `backend/src/main/java/com/bdquickmart/config/AppProperties.java` | `@ConfigurationProperties("app")` holding `api`, `cors`, `ai` settings | `AppProperties`, `Api`, `Cors`, `Ai` | `application.yml` |
| `backend/src/main/java/com/bdquickmart/config/JwtProperties.java` | `@ConfigurationProperties("app.jwt")`: secret, access/refresh expiry seconds, issuer, optional ephemeral dev key flag | `JwtProperties` | `JwtConfig`, `JwtService` |
| `backend/src/main/java/com/bdquickmart/config/BootstrapProperties.java` | `@ConfigurationProperties("app.bootstrap.admin")`: opt-in first administrator email/phone/password/full name | `BootstrapProperties` | `AdminBootstrapRunner` |
| `backend/src/main/java/com/bdquickmart/config/ClockConfig.java` | Provides an injectable `Clock` bean and a JPA `DateTimeProvider` so timestamps are testable | `ClockConfig.applicationClock`, `auditingDateTimeProvider` | Entities with `@CreatedDate`/`@LastModifiedDate` |
| `backend/src/main/java/com/bdquickmart/config/JwtConfig.java` | Builds the HS256 `SecretKey` (min 32 bytes; ephemeral key only allowed in test/dev or when explicitly enabled), `jwtParser` with clock | `jwtSecretKey`, `jwtParser`, `jwtParserClock` | `JwtService` |
| `backend/src/main/java/com/bdquickmart/config/SecurityConfig.java` | Stateless filter chain: disables CSRF, enables CORS, registers `JwtAuthenticationFilter`, entry point and access-denied handler; route→authority rules; BCrypt `PasswordEncoder` | `filterChain`, `passwordEncoder` | `JwtAuthenticationFilter`, `WebConfig` |
| `backend/src/main/java/com/bdquickmart/config/WebConfig.java` | CORS configuration bean; default allowed origins are `http://localhost:5173`, `http://localhost:3000`, `https://bdquickmart.vercel.app`; allows GET/POST/PUT/PATCH/DELETE/OPTIONS, exposes `X-Trace-Id`, credentials true, max age 3600 | `WebConfig.DEFAULT_ALLOWED_ORIGINS`, `corsConfigurationSource` | `SecurityConfig` |
| `backend/src/main/java/com/bdquickmart/config/WebSocketConfig.java` | Registers raw WebSocket handler at `/ws/tracking` reusing the same allowed origins | `TRACKING_PATH`, `registerWebSocketHandlers` | `NoopTrackingHandler`, `AppProperties` |
| `backend/src/main/java/com/bdquickmart/config/NoopTrackingHandler.java` | Placeholder WebSocket handler: on connect sends `{"type":"connected","message":"tracking channel ready"}`; no real tracking | `afterConnectionEstablished` | WebSocket clients |
| `backend/src/main/java/com/bdquickmart/config/OpenApiConfig.java` | OpenAPI metadata (title "BD QuickMart API", server URL from `APP_PUBLIC_URL`) and bearer JWT security scheme | `bdQuickMartOpenAPI` | springdoc |
| `backend/src/main/java/com/bdquickmart/config/DatabaseUrlEnvironmentPostProcessor.java` | `EnvironmentPostProcessor` (order LOWEST_PRECEDENCE − 10) that parses `SUPABASE_DATABASE_URL` / `DATABASE_URL` into `spring.datasource.*`; skipped for `jdbc:h2:` URLs; registered in `backend/src/main/resources/META-INF/spring.factories` | `postProcessEnvironment` | `SupabaseDatabaseUrl` |
| `backend/src/main/java/com/bdquickmart/config/SupabaseDatabaseUrl.java` | Parses a Postgres URL, enforces `sslmode=require`, keeps credentials out of the JDBC URL, splits host/port/database/user/password | `parse`, `looksLikePostgresUri`, record `Parts` | `DatabaseUrlEnvironmentPostProcessor` |
| `backend/src/main/java/com/bdquickmart/config/AdminBootstrapRunner.java` | `ApplicationRunner` that creates the first `SUPER_ADMIN` only when `APP_BOOTSTRAP_ADMIN_ENABLED=true` and no such user exists | `run` | `UserRepository`, `PasswordEncoder` |

### C.3 `modules/auth/`

| File | What it does | Key classes/functions | Talks to |
|---|---|---|---|
| `backend/src/main/java/com/bdquickmart/modules/auth/AuthController.java` | Auth REST endpoints under `/api/v1/auth`: register (201), login, refresh, logout, me | `register`, `login`, `refresh`, `logout`, `me`, `currentPublicId` | `AuthService` |
| `backend/src/main/java/com/bdquickmart/modules/auth/AuthService.java` | Core auth rules: register (CUSTOMER/RIDER only, rider PENDING), login (email or phone + BCrypt), refresh rotation with replay detection, logout (revoke family), me, rider approve/reject, privileged provisioning | `register`, `login`, `refresh`, `logout`, `me`, `pendingRiders`, `approveRider`, `rejectRider`, `provision`, `issueTokens`, `revokeFamily`, `changeRiderStatus`, `parseRole`, `ensureUnique`, `normalizeEmail` | `UserRepository`, `RefreshTokenRepository`, `JwtService`, `PasswordEncoder` |
| `backend/src/main/java/com/bdquickmart/modules/auth/JwtService.java` | Creates and parses HS256 JWTs; claims: `sub` (user publicId), `iss`, `iat`, `exp`, `jti`, `purpose` (access/refresh), `role`, `familyId` (refresh only); SHA-256 hex hashing of refresh tokens | `generateAccessToken`, `generateRefreshToken`, `parse`, `hashToken` | `JwtProperties`, `JwtConfig` |
| `backend/src/main/java/com/bdquickmart/modules/auth/JwtAuthenticationFilter.java` | `OncePerRequestFilter`: skips public paths, reads `Authorization: Bearer`, requires `purpose=access`, loads user from DB, rebuilds authorities from DB (`ROLE_<role>`, `PERM_RIDER_ACTIVE` for ACTIVE rider, `PERM_APPROVE_RIDERS` for ADMIN, `PERM_PROVISION_PRIVILEGED` for SUPER_ADMIN), stores auth errors in request attribute for the entry point | `shouldNotFilter`, `doFilterInternal`, `AUTH_ERROR` | `JwtService`, `UserRepository` |
| `backend/src/main/java/com/bdquickmart/modules/auth/TokenClaims.java` | Parsed token claims record with `isAccess()` / `isRefresh()` helpers | `TokenClaims` | `JwtService`, `AuthService`, filter |
| `backend/src/main/java/com/bdquickmart/modules/auth/RefreshTokenEntity.java` | JPA entity for `refresh_tokens`: token hash, family id, user, expiry, revoked time, replaced-by hash | `RefreshTokenEntity` | `RefreshTokenRepository` |
| `backend/src/main/java/com/bdquickmart/modules/auth/RefreshTokenRepository.java` | Queries for refresh tokens: lock row for update by hash, live tokens in a family, live tokens of a user | `findByHashForUpdate`, `findLiveByFamilyId`, `findLiveByUserId` | `refresh_tokens` |
| `backend/src/main/java/com/bdquickmart/modules/auth/RestAuthenticationEntryPoint.java` | Writes JSON 401 for missing/invalid/expired access tokens using stored auth error (`BDQM-0410`, `BDQM-0411`, default "Authentication is required") | `commence` | `ApiResponse`, request attribute |
| `backend/src/main/java/com/bdquickmart/modules/auth/RestAccessDeniedHandler.java` | Writes JSON 403 `BDQM-0403` when an authenticated user lacks the required authority | `handle` | `ApiResponse` |
| `backend/src/main/java/com/bdquickmart/modules/auth/exception/AccountDisabledException.java` | Thrown when account status is DISABLED or REJECTED | `AccountDisabledException` | `GlobalExceptionHandler` |
| `backend/src/main/java/com/bdquickmart/modules/auth/exception/InvalidCredentialsException.java` | Thrown for wrong identifier/password | `InvalidCredentialsException` | `GlobalExceptionHandler` |
| `backend/src/main/java/com/bdquickmart/modules/auth/exception/InvalidRefreshTokenException.java` | Thrown when refresh token cannot be used | `InvalidRefreshTokenException` | `GlobalExceptionHandler` |
| `backend/src/main/java/com/bdquickmart/modules/auth/dto/RegisterRequest.java` | Registration body: fullName, email, phone, password, role | record `RegisterRequest` | `AuthController` |
| `backend/src/main/java/com/bdquickmart/modules/auth/dto/LoginRequest.java` | Login body: `identifier` (email or phone), `password` | record `LoginRequest` | `AuthController` |
| `backend/src/main/java/com/bdquickmart/modules/auth/dto/RefreshRequest.java` | Body with `refreshToken` | record `RefreshRequest` | `AuthController` |
| `backend/src/main/java/com/bdquickmart/modules/auth/dto/AuthResponse.java` | Response with `accessToken`, `refreshToken`, `tokenType`, `expiresInSeconds`, `user` | record `AuthResponse` | `AuthController` |
| `backend/src/main/java/com/bdquickmart/modules/auth/dto/ProvisionRequest.java` | Body for SUPER_ADMIN user provisioning (privileged role, status ACTIVE) | record `ProvisionRequest` | `AuthController`, `AuthService` |

### C.4 `modules/user/`

| File | What it does | Key classes/functions | Talks to |
|---|---|---|---|
| `backend/src/main/java/com/bdquickmart/modules/user/UserEntity.java` | JPA entity for `users` (publicId, email, phone, passwordHash, fullName, role, status, soft delete) | `UserEntity` | `users` table |
| `backend/src/main/java/com/bdquickmart/modules/user/UserRepository.java` | Lookups by public id, email, phone, email-or-phone; existence checks; find by role and status | `findByPublicId`, `findByEmail`, `findByPhone`, `findByEmailOrPhone`, `existsByEmail`, `existsByPhone`, `existsByRole`, `findAllByRoleAndStatus` | `users` table |
| `backend/src/main/java/com/bdquickmart/modules/user/UserMapper.java` | Maps entity → `UserResponse` (no password hash exposed) | `toResponse` | DTOs |
| `backend/src/main/java/com/bdquickmart/modules/user/UserRole.java` | Enum of six roles: CUSTOMER, RIDER, ADMIN, SUPER_ADMIN, STORE_MANAGER, INVENTORY_OPERATOR; helpers `isPublicRegistration`, `isPrivileged`, `canApproveRiders` | `UserRole` | `AuthService`, `SecurityConfig` |
| `backend/src/main/java/com/bdquickmart/modules/user/AccountStatus.java` | Enum: ACTIVE, PENDING, REJECTED, DISABLED | `AccountStatus` | `UserEntity`, `AuthService` |
| `backend/src/main/java/com/bdquickmart/modules/user/dto/UserResponse.java` | Safe user projection: publicId, fullName, email, phone, role, status | record `UserResponse` | All clients |

### C.5 `modules/catalog/`

| File | What it does | Key classes/functions | Talks to |
|---|---|---|---|
| `backend/src/main/java/com/bdquickmart/modules/catalog/CatalogService.java` | Category and product CRUD, filtering (`search`, `categoryId`, `availableOnly`), soft delete, creates zero-stock inventory row for each new product, maps product with `categoryName`, `stockQuantity`, `inStock` | `createCategory`, `updateCategory`, `deleteCategory`, `listCategories`, `getCategory`, `createProduct`, `updateProduct`, `deleteProduct`, `getProduct`, `listProducts`, `listCustomerProducts`, `toResponse`, `validateProduct`, `normalise` | `CategoryRepository`, `ProductRepository`, `InventoryRepository` |
| `backend/src/main/java/com/bdquickmart/modules/catalog/CategoryEntity.java` | JPA entity for `categories` (publicId, name, description, imageUrl, active, soft delete) | `CategoryEntity` | `categories` table |
| `backend/src/main/java/com/bdquickmart/modules/catalog/CategoryRepository.java` | Category queries ordered by name, excluding soft-deleted; optional active-only | `findAllByDeletedAtIsNullOrderByNameAsc`, `findAllByDeletedAtIsNullAndActiveTrueOrderByNameAsc` | `categories` table |
| `backend/src/main/java/com/bdquickmart/modules/catalog/ProductEntity.java` | JPA entity for `products`; `effectivePrice()` returns `discountPrice` when set, else `basePrice` | `ProductEntity.effectivePrice` | `products` table |
| `backend/src/main/java/com/bdquickmart/modules/catalog/ProductRepository.java` | Product queries ordered by name; search by name/SKU, filter by category, exclude deleted | `findAllByDeletedAtIsNullOrderByNameAsc`, search/category query methods | `products` table |
| `backend/src/main/java/com/bdquickmart/modules/catalog/dto/CategoryRequest.java` | Category create/update body (name, description, imageUrl, active) | record `CategoryRequest` | `AdminCatalogController` |
| `backend/src/main/java/com/bdquickmart/modules/catalog/dto/CategoryResponse.java` | Category response (id, publicId, name, description, imageUrl, active) | record `CategoryResponse` | All clients |
| `backend/src/main/java/com/bdquickmart/modules/catalog/dto/ProductRequest.java` | Product create/update body (name, description, sku, categoryId, basePrice, discountPrice, imageUrl, available) | record `ProductRequest` | `AdminCatalogController` |
| `backend/src/main/java/com/bdquickmart/modules/catalog/dto/ProductResponse.java` | Product response including `effectivePrice`, `categoryName`, `stockQuantity`, `inStock` | record `ProductResponse` | All clients |

### C.6 `modules/customer/`

| File | What it does | Key classes/functions | Talks to |
|---|---|---|---|
| `backend/src/main/java/com/bdquickmart/modules/customer/CustomerCatalogController.java` | Customer catalog endpoints under `/api/v1/customer`: categories (active only), products (search + categoryId, available only, NO pagination), product detail | `categories`, `products`, `product` | `CatalogService` |
| `backend/src/main/java/com/bdquickmart/modules/customer/CustomerOrderController.java` | Customer order endpoints: checkout (201), list orders, paged orders, reorder preview, order detail | `checkout`, `orders`, `ordersPage`, `reorder`, `order`, `currentPublicId` | `OrderService` |
| `backend/src/main/java/com/bdquickmart/modules/customer/RoleProbeController.java` | `GET /api/v1/customer/ping` role check endpoint | `ping` | Security only |

### C.7 `modules/admin/`

| File | What it does | Key classes/functions | Talks to |
|---|---|---|---|
| `backend/src/main/java/com/bdquickmart/modules/admin/AdminCatalogController.java` | Admin category/product CRUD and filtered product list | `categories`, `category`, `createCategory`, `updateCategory`, `deleteCategory`, `products`, `product`, `createProduct`, `updateProduct`, `deleteProduct` | `CatalogService` |
| `backend/src/main/java/com/bdquickmart/modules/admin/AdminInventoryController.java` | Inventory list, low-stock report, single row, history, set stock, set threshold, adjust | `all`, `lowStock`, `one`, `history`, `setStock`, `setThreshold`, `adjust` | `InventoryService` |
| `backend/src/main/java/com/bdquickmart/modules/admin/AdminOrderController.java` | Admin order list/detail, status change, assign rider, available-for-assignment list, dashboard summary | `orders`, `order`, `status`, `assign`, `availableAssignments`, `dashboard` | `OrderService` |
| `backend/src/main/java/com/bdquickmart/modules/admin/AdminRiderController.java` | Rider fleet list, eligible riders (ACTIVE, with online flag), pending riders, approve, reject | `all`, `eligible`, `pending`, `approve`, `reject` | `UserRepository`, `RiderService`, `AuthService` |
| `backend/src/main/java/com/bdquickmart/modules/admin/AdminUserController.java` | `POST /api/v1/admin/users/provision` for privileged accounts (SUPER_ADMIN only) | `provision` | `AuthService` |
| `backend/src/main/java/com/bdquickmart/modules/admin/RoleProbeController.java` | `GET /api/v1/admin/ping` role check for the four operational roles | `ping` | Security only |
| `backend/src/main/java/com/bdquickmart/modules/admin/dto/RiderEligibilityResponse.java` | Rider row for dispatch: publicId, fullName, phone, status, online | record `RiderEligibilityResponse` | `AdminRiderController` |

### C.8 `modules/inventory/`

| File | What it does | Key classes/functions | Talks to |
|---|---|---|---|
| `backend/src/main/java/com/bdquickmart/modules/inventory/InventoryService.java` | Stock listing, history, adjust (delta + reason), set stock, set threshold, order deduction with pessimistic lock, cancellation restore, low-stock derived report | `list`, `getByProductPublicId`, `history`, `adjust`, `setStock`, `deductForOrder`, `restoreForCancellation`, `listLowStock`, `setThreshold`, `countLowStock` | `InventoryRepository`, `InventoryAdjustmentRepository`, `ProductRepository` |
| `backend/src/main/java/com/bdquickmart/modules/inventory/InventoryEntity.java` | JPA entity for `inventory` (one row per product): quantityOnHand, reorderThreshold, `isLowStock()` = qty ≤ threshold | `InventoryEntity.isLowStock` | `inventory` table |
| `backend/src/main/java/com/bdquickmart/modules/inventory/InventoryRepository.java` | Inventory lookups; `findByProductIdForUpdate` uses `@Lock(PESSIMISTIC_WRITE)`; low-stock query and count | `findByProductId`, `findByProductIdForUpdate`, `findLowStock`, `countActiveLowStock` | `inventory` table |
| `backend/src/main/java/com/bdquickmart/modules/inventory/InventoryAdjustmentEntity.java` | Immutable audit row for every stock change (delta, quantityAfter, reason, reference, createdAt) | `InventoryAdjustmentEntity` | `inventory_adjustments` table |
| `backend/src/main/java/com/bdquickmart/modules/inventory/InventoryAdjustmentRepository.java` | Reads adjustment history per product | `findByProductIdOrderByCreatedAtDesc` | `inventory_adjustments` table |
| `backend/src/main/java/com/bdquickmart/modules/inventory/AdjustmentReason.java` | Enum: INITIAL, ADMIN_ADJUSTMENT, ORDER_PLACED, ORDER_CANCELLED | `AdjustmentReason` | `InventoryService` |
| `backend/src/main/java/com/bdquickmart/modules/inventory/dto/InventoryResponse.java` | Inventory row with productPublicId, productName, sku, quantityOnHand, reorderThreshold, lowStock, updatedAt | record `InventoryResponse` | Admin web |
| `backend/src/main/java/com/bdquickmart/modules/inventory/dto/LowStockItemResponse.java` | One low-stock row with status `LOW` or `OUT_OF_STOCK`, available flag | record `LowStockItemResponse`, `STATUS_LOW`, `STATUS_OUT_OF_STOCK` | Admin web |
| `backend/src/main/java/com/bdquickmart/modules/inventory/dto/LowStockResponse.java` | Report wrapper: items, totalItems, lowCount, outOfStockCount | record `LowStockResponse` | Admin web |
| `backend/src/main/java/com/bdquickmart/modules/inventory/dto/StockAdjustmentRequest.java` | Body for relative adjustment: delta (±100000) and reason | record `StockAdjustmentRequest` | Admin web |
| `backend/src/main/java/com/bdquickmart/modules/inventory/dto/StockUpdateRequest.java` | Body for absolute stock set: quantityOnHand and reorderThreshold | record `StockUpdateRequest` | Admin web |
| `backend/src/main/java/com/bdquickmart/modules/inventory/dto/ThresholdUpdateRequest.java` | Body for threshold change: reorderThreshold 0..100000 | record `ThresholdUpdateRequest` | Admin web |
| `backend/src/main/java/com/bdquickmart/modules/inventory/dto/AdjustmentResponse.java` | One history row (publicId, delta, quantityAfter, reason, reference, createdAt) | record `AdjustmentResponse` | Admin web |

### C.9 `modules/order/`

| File | What it does | Key classes/functions | Talks to |
|---|---|---|---|
| `backend/src/main/java/com/bdquickmart/modules/order/OrderService.java` | Checkout (idempotency, stock deduction, totals, delivery fee), order listing, paging, reorder preview, rider listing, access-checked get, status transition, rider assignment, dashboard aggregates | `checkout`, `mergeQuantities`, `listAll`, `listForCustomer`, `listForCustomerPaged`, `reorder`, `listForRider`, `getOrder`, `transition`, `assignRider`, `availableAssignments`, `dashboard`, `toResponse` | `OrderRepository`, `ProductRepository`, `InventoryService`, `UserRepository`, `OrderStatusEventRepository` |
| `backend/src/main/java/com/bdquickmart/modules/order/OrderStatus.java` | State machine enum; `canTransitionTo` defines allowed next states; `isCancellation()` = CANCELLED, REJECTED, FAILED_DELIVERY | `canTransitionTo`, `isCancellation`, `isTerminal` | `OrderService`, `OrderEntity` |
| `backend/src/main/java/com/bdquickmart/modules/order/OrderEntity.java` | JPA entity for `orders` with amounts, status, rider, timestamps; `transitionTo` sets `riderId`/`assignedAt` on ASSIGNED, `pickedUpAt`, `deliveredAt`, clears rider on cancellation | `transitionTo` | `orders` table |
| `backend/src/main/java/com/bdquickmart/modules/order/OrderItemEntity.java` | Line snapshot in `order_items` (product name, unit price, quantity, line total) | `OrderItemEntity` | `order_items` table |
| `backend/src/main/java/com/bdquickmart/modules/order/OrderStatusEventEntity.java` | Immutable lifecycle event row in `order_status_events` (fromStatus, toStatus, note, createdAt) | `OrderStatusEventEntity` | `order_status_events` table |
| `backend/src/main/java/com/bdquickmart/modules/order/OrderRepository.java` | Order lookups: by publicId, by idempotency key, all newest first, by customer (list + paged), by rider, by status, counts | `findByPublicId`, `findByIdempotencyKey`, `findAllByOrderByCreatedAtDesc`, `findByCustomerIdOrderByCreatedAtDesc`, `findByRiderIdOrderByCreatedAtDesc`, `findByStatusOrderByCreatedAtDesc`, `countByStatus`, `countByRiderIdAndStatus` | `orders` table |
| `backend/src/main/java/com/bdquickmart/modules/order/OrderItemRepository.java` | Order item reads per order | `findByOrderId` | `order_items` table |
| `backend/src/main/java/com/bdquickmart/modules/order/OrderStatusEventRepository.java` | Event reads per order ordered by time | `findByOrderIdOrderByCreatedAtAsc` | `order_status_events` table |
| `backend/src/main/java/com/bdquickmart/modules/order/PaymentMethod.java` | Enum with single value `COD` | `PaymentMethod` | `CheckoutRequest` |
| `backend/src/main/java/com/bdquickmart/modules/order/dto/CheckoutRequest.java` | Checkout body: idempotencyKey, items (productPublicId, quantity ≥ 1), deliveryAddress, contactPhone, notes, paymentMethod must match `COD` | record `CheckoutRequest` | Customer app |
| `backend/src/main/java/com/bdquickmart/modules/order/dto/CartItemRequest.java` | One checkout line: productPublicId, quantity ≥ 1 | record `CartItemRequest` | `CheckoutRequest` |
| `backend/src/main/java/com/bdquickmart/modules/order/dto/OrderResponse.java` | Full order projection: amounts, status, address, customer/rider names, items, events, timestamps | record `OrderResponse` | All clients |
| `backend/src/main/java/com/bdquickmart/modules/order/dto/OrderItemResponse.java` | Order line projection | record `OrderItemResponse` | `OrderResponse` |
| `backend/src/main/java/com/bdquickmart/modules/order/dto/OrderStatusEventResponse.java` | Event projection (status, at, note) | record `OrderStatusEventResponse` | `OrderResponse` |
| `backend/src/main/java/com/bdquickmart/modules/order/dto/OrderPageResponse.java` | Paged orders: content, page, size, totalElements, totalPages, last | record `OrderPageResponse` | Customer app |
| `backend/src/main/java/com/bdquickmart/modules/order/dto/StatusUpdateRequest.java` | Status change body: status, optional note | record `StatusUpdateRequest` | Admin web, rider app |
| `backend/src/main/java/com/bdquickmart/modules/order/dto/AssignRiderRequest.java` | Body with `riderPublicId` | record `AssignRiderRequest` | Admin web |
| `backend/src/main/java/com/bdquickmart/modules/order/dto/ReorderItemResponse.java` | Reorder line: requested vs suggested quantity, available flag, reason (`PRODUCT_REMOVED`, `PRODUCT_UNAVAILABLE`, `OUT_OF_STOCK`), live product projection | record `ReorderItemResponse` | Customer app |
| `backend/src/main/java/com/bdquickmart/modules/order/dto/ReorderResponse.java` | Reorder preview wrapper: sourceOrderPublicId, totalItems, reorderableItems, items | record `ReorderResponse` | Customer app |
| `backend/src/main/java/com/bdquickmart/modules/order/dto/DashboardSummaryResponse.java` | Dashboard numbers: totalOrders, pendingOrders, revenue (DELIVERED only), activeRiders, lowStockItems, recentOrders | record `DashboardSummaryResponse` | Admin web |

### C.10 `modules/rider/` and `modules/wishlist/`

| File | What it does | Key classes/functions | Talks to |
|---|---|---|---|
| `backend/src/main/java/com/bdquickmart/modules/rider/RiderController.java` | Rider endpoints: get/set availability, assigned orders, order detail (must be assigned), status update (must be assigned, rider-only statuses) | `availability` (GET/POST), `assigned`, `order`, `status`, `requireAssignedToMe` | `RiderService`, `OrderService` |
| `backend/src/main/java/com/bdquickmart/modules/rider/RiderService.java` | Availability rules (only RIDER with ACTIVE status can change), online lookup, eligible rider list | `setAvailability`, `isOnline`, `getAvailability`, `eligibleRiders` | `UserRepository`, `RiderAvailabilityRepository` |
| `backend/src/main/java/com/bdquickmart/modules/rider/RiderAvailabilityEntity.java` | JPA entity for `rider_availability` (primary key = user id, `online` flag, updatedAt) | `RiderAvailabilityEntity` | `rider_availability` table |
| `backend/src/main/java/com/bdquickmart/modules/rider/RiderAvailabilityRepository.java` | Reads/writes availability rows by user id | `findById`, `save` | `rider_availability` table |
| `backend/src/main/java/com/bdquickmart/modules/rider/RoleProbeController.java` | `GET /api/v1/rider/ping` role check | `ping` | Security only |
| `backend/src/main/java/com/bdquickmart/modules/rider/dto/AvailabilityRequest.java` | Body `{online}` | record `AvailabilityRequest` | Rider app |
| `backend/src/main/java/com/bdquickmart/modules/rider/dto/AvailabilityResponse.java` | Response `{online}` | record `AvailabilityResponse` | Rider app |
| `backend/src/main/java/com/bdquickmart/modules/wishlist/CustomerWishlistController.java` | Wishlist endpoints under `/api/v1/customer/wishlist`: add (201, idempotent), list, remove, move-to-cart | `add`, `list`, `remove`, `moveToCart` | `WishlistService` |
| `backend/src/main/java/com/bdquickmart/modules/wishlist/WishlistService.java` | Add/remove/list wishlist entries; live status per item (`AVAILABLE`, `OUT_OF_STOCK`, `UNAVAILABLE`, `DELETED`); move-to-cart validates stock, clamps quantity, optionally deletes row; no stock deducted | `add`, `remove`, `list`, `moveToCart` | `WishlistRepository`, `ProductRepository`, `InventoryRepository` |
| `backend/src/main/java/com/bdquickmart/modules/wishlist/WishlistEntity.java` | JPA entity for `wishlists` with unique (user_id, product_id) | `WishlistEntity` | `wishlists` table |
| `backend/src/main/java/com/bdquickmart/modules/wishlist/WishlistRepository.java` | Wishlist queries by public id, user and product, and user ordered by newest | `findByPublicId`, `findByUserIdAndProductId`, `findByUserIdOrderByCreatedAtDesc` | `wishlists` table |
| `backend/src/main/java/com/bdquickmart/modules/wishlist/dto/AddWishlistRequest.java` | Body `{productPublicId}` | record `AddWishlistRequest` | Customer app |
| `backend/src/main/java/com/bdquickmart/modules/wishlist/dto/MoveToCartRequest.java` | Body `{quantity}` 1..99; `quantityOrDefault()` | record `MoveToCartRequest` | Customer app |
| `backend/src/main/java/com/bdquickmart/modules/wishlist/dto/WishlistItemResponse.java` | Wishlist row with current price/stock/status | record `WishlistItemResponse` | Customer app |
| `backend/src/main/java/com/bdquickmart/modules/wishlist/dto/WishlistResponse.java` | Wrapper: items, totalItems, availableItems | record `WishlistResponse` | Customer app |
| `backend/src/main/java/com/bdquickmart/modules/wishlist/dto/WishlistCartLineResponse.java` | Validated cart line (product projection, quantity, unitPrice, lineTotal, stockQuantity) | record `WishlistCartLineResponse` | Customer app |

### C.11 Placeholder packages, resources and tests

| File | What it does | Key classes/functions | Talks to |
|---|---|---|---|
| `backend/src/main/java/com/bdquickmart/modules/ai/package-info.java` (and `analytics`, `cart`, `delivery`, `notification`, `payment`, `product`, `store`, `tracking`) | Empty reserved packages; documentation only, no executable code | — | — |
| `backend/src/main/resources/application.yml` | Configuration: datasource from `DB_URL`/`DB_USERNAME`/`DB_PASSWORD`, Hikari, JPA `ddl-auto: none`, Flyway disabled by default, Jackson time zone `Asia/Dhaka`, port `${PORT:${SERVER_PORT:8080}}`, `app.api.version`, `app.cors.allowed-origins`, `app.ai.enabled=false`, `app.jwt.*`, `app.bootstrap.admin.*`, actuator endpoints, springdoc paths, log pattern with trace id | — | Spring Boot |
| `backend/src/main/resources/META-INF/spring.factories` | Registers `DatabaseUrlEnvironmentPostProcessor` | — | Spring Boot startup |
| `backend/src/main/resources/db/migration/V1__init_auth_schema.sql` | Creates `users` and `refresh_tokens` with unique/lower() indexes and CHECK constraints | — | PostgreSQL |
| `backend/src/main/resources/db/migration/V2__commerce_schema.sql` | Creates `categories`, `products`, `inventory`, `inventory_adjustments`, `orders`, `order_items`, `order_status_events`, `rider_availability` | — | PostgreSQL |
| `backend/src/main/resources/db/migration/V3__wishlist_schema.sql` | Creates `wishlists` with unique (user_id, product_id) | — | PostgreSQL |
| `backend/src/main/resources/db/migration/V4__inventory_low_stock.sql` | Partial index `idx_inventory_low_stock_active` and view `low_stock_products` | — | PostgreSQL |
| `backend/src/test/java/com/bdquickmart/BaseIntegrationTest.java` | Shared Spring Boot test base (MockMvc, H2 PostgreSQL mode, test clock) | `BaseIntegrationTest` | Tests |
| `backend/src/test/java/com/bdquickmart/AuthIntegrationTest.java` | Register/login/refresh/logout/me + role protection tests | — | Auth module |
| `backend/src/test/java/com/bdquickmart/CatalogFilterIntegrationTest.java` | Product search/category/available filters | — | Catalog |
| `backend/src/test/java/com/bdquickmart/CatalogInventoryIntegrationTest.java` | Product creation creates inventory; stock updates | — | Catalog, inventory |
| `backend/src/test/java/com/bdquickmart/CorsIntegrationTest.java` | CORS preflight and allowed origins | — | WebConfig |
| `backend/src/test/java/com/bdquickmart/DatabaseUrlEnvironmentPostProcessorTest.java` | Database URL env parsing behaviour | — | Config |
| `backend/src/test/java/com/bdquickmart/FlywayMigrationSqlTest.java` | V1 migration SQL structure checks | — | Migrations |
| `backend/src/test/java/com/bdquickmart/HealthControllerTest.java` | Health endpoint behaviour | — | HealthController |
| `backend/src/test/java/com/bdquickmart/LowStockIntegrationTest.java` | Low-stock report, threshold, filters | — | Inventory |
| `backend/src/test/java/com/bdquickmart/NormalizationIntegrationTest.java` | Email lowercase/trim and phone trim uniqueness | — | Auth, user |
| `backend/src/test/java/com/bdquickmart/OrderLifecycleIntegrationTest.java` | Checkout, stock deduction, transitions, assign rider, cancellation restore | — | Order |
| `backend/src/test/java/com/bdquickmart/OrderReorderIntegrationTest.java` | Reorder preview rules | — | Order |
| `backend/src/test/java/com/bdquickmart/PostgresMigrationIntegrationTest.java` | Optional real-PostgreSQL Testcontainers check (skipped without Docker) | — | Migrations |
| `backend/src/test/java/com/bdquickmart/RealHttpSmokeTest.java` | Real HTTP smoke test | — | Server |
| `backend/src/test/java/com/bdquickmart/RiderAvailabilityIntegrationTest.java` | Rider online/offline and permissions | — | Rider |
| `backend/src/test/java/com/bdquickmart/SupabaseDatabaseUrlTest.java` | URL parser unit tests | — | Config |
| `backend/src/test/java/com/bdquickmart/TestClockConfiguration.java` | Fixed `Clock` bean for tests | — | Tests |
| `backend/src/test/java/com/bdquickmart/V2CommerceMigrationSqlTest.java` | V2 SQL structure checks | — | Migrations |
| `backend/src/test/java/com/bdquickmart/V3WishlistMigrationSqlTest.java` | V3 SQL structure checks | — | Migrations |
| `backend/src/test/java/com/bdquickmart/V4InventoryLowStockSqlTest.java` | V4 SQL structure checks | — | Migrations |
| `backend/src/test/java/com/bdquickmart/WebSocketOriginIntegrationTest.java` | WebSocket handshake origin rules | — | WebSocketConfig |
| `backend/src/test/java/com/bdquickmart/WishlistIntegrationTest.java` | Wishlist add/list/remove/move-to-cart | — | Wishlist |
| `backend/src/test/resources/application-test.yml` | Test profile: in-memory H2 in PostgreSQL mode, Flyway off, test JWT settings | — | Tests |

---

## D. Flow Walkthroughs (Step by Step)

### D.1 Login, token refresh, logout, role check

1. **Register** — Client sends `POST /api/v1/auth/register` with
   `{fullName, email, phone, password, role}` (`role` must be `CUSTOMER` or
   `RIDER`). `AuthController.register` calls `AuthService.register`:
   email is trimmed + lowercased (`normalizeEmail`), `ensureUnique` checks
   email/phone via `UserRepository.existsByEmail` / `existsByPhone`, password is
   hashed with `PasswordEncoder` (BCrypt), a rider is created with status
   `PENDING`, a customer with `ACTIVE`. Response is `201` with `UserResponse`.
   No tokens are issued at register.
2. **Login** — `POST /api/v1/auth/login` with `{identifier, password}`
   (`LoginRequest`). `AuthService.login` finds the user with
   `UserRepository.findByEmailOrPhone` (email is normalized first), checks
   `passwordEncoder.matches`, rejects `DISABLED`/`REJECTED` with
   `AccountDisabledException`, otherwise calls `issueTokens(user, newFamilyId)`.
   `JwtService.generateAccessToken` creates a short-lived access JWT
   (`purpose=access`, 900 s default), `generateRefreshToken` creates a refresh JWT
   (`purpose=refresh`, `familyId`, 604800 s default). Only the SHA-256 hash of
   the refresh token is stored in `refresh_tokens`
   (`RefreshTokenRepository`). Response: `200` with `AuthResponse`
   `{accessToken, refreshToken, tokenType, expiresInSeconds, user}`.
   A `PENDING` rider CAN log in (the app shows the pending screen); the token
   simply has no `PERM_RIDER_ACTIVE` authority.
3. **Authenticated request** — Client sends `Authorization: Bearer <access>`.
   `JwtAuthenticationFilter` parses the token with `JwtService.parse`, requires
   `purpose=access`, loads the user fresh from `UserRepository.findByPublicId`,
   and builds authorities from the **database** role/status:
   `ROLE_<role>`, plus `PERM_RIDER_ACTIVE` when role is `RIDER` and status is
   `ACTIVE`, `PERM_APPROVE_RIDERS` for `ADMIN`, and both `PERM_APPROVE_RIDERS`
   and `PERM_PROVISION_PRIVILEGED` for `SUPER_ADMIN`. Expired token →
   request attribute `bdqm.auth.error = TOKEN_EXPIRED`; invalid → `TOKEN_INVALID`.
   `RestAuthenticationEntryPoint` turns that into JSON 401 with `BDQM-0411` or
   `BDQM-0410`. Missing/invalid authority → `RestAccessDeniedHandler` gives
   JSON 403 `BDQM-0403`.
4. **Refresh** — `POST /api/v1/auth/refresh` with `{refreshToken}`. Controller
   calls `AuthService.refresh` which returns `Optional<AuthResponse>`; if empty
   the controller throws `InvalidRefreshTokenException` (401). Inside
   `refresh`: parse token, must be `purpose=refresh`; lock the stored row with
   `RefreshTokenRepository.findByHashForUpdate`; if the row is already revoked
   this looks like replay, so `revokeFamily(familyId)` revokes every live token
   of that login session and returns empty; expired or user not ACTIVE/eligible
   → empty; otherwise mark old row `revokedAt` + `replacedByHash`, save a new
   refresh row in the same family, and return a new access+refresh pair
   (rotation).
5. **Logout** — `POST /api/v1/auth/logout` (Bearer access token).
   `AuthController.logout` reads the principal public id and calls
   `AuthService.logout`, which finds the user and revokes all live refresh
   tokens (`RefreshTokenRepository.findLiveByUserId`). The client then deletes
   its local tokens.
6. **Me / role check** — `GET /api/v1/auth/me` returns the current
   `UserResponse`. Role probes: `GET /api/v1/customer/ping`,
   `GET /api/v1/rider/ping`, `GET /api/v1/admin/ping` — protected only by
   `SecurityConfig` authority rules.

> সহজ বাংলায়: লগইনে দুটি টোকেন মেলে — ছোট access token (১৫ মিনিট) আর
> লম্বা refresh token (৭ দিন)। refresh token-এর শুধু hash ডেটাবেসে রাখা হয়।
> refresh করলে পুরোনোটা বাতিল হয়ে নতুন জোড়া মেলে (rotation)। পুরোনো বাতিল
> টোকেন আবার ব্যবহার করলে পুরো family বাতিল হয়।

### D.2 Product listing (data source, endpoint, pagination)

- **Data source:** `products` table joined in code with `categories` name and
  the `inventory` row (`CatalogService.toResponse`). Only products with
  `deleted_at IS NULL` are returned; customer listing also requires
  `available = true`.
- **Customer endpoint:** `GET /api/v1/customer/products?search=&categoryId=`
  → `CustomerCatalogController.products` → `CatalogService.listCustomerProducts`
  → `CatalogService.listProducts(search, categoryId, true)`. Response is
  `ApiResponse<List<ProductResponse>>`. Each item has `basePrice`,
  `discountPrice`, `effectivePrice`, `available`, `stockQuantity`, `inStock`
  (`inStock = available && stockQuantity > 0`).
- **Ordering:** the repository queries end with `OrderByNameAsc`, so the list
  is sorted by product name A–Z on the **server**.
- **Pagination:** there is **no pagination** on product listing. Both customer
  and admin product endpoints return the full filtered list
  (`List<ProductResponse>`). Only order history is paginated
  (`GET /api/v1/customer/orders/page`).
- **Admin endpoint:** `GET /api/v1/admin/products?search=&categoryId=&availableOnly=`
  → `AdminCatalogController.products` → `CatalogService.listProducts(...)`.

### D.3 Search, category filter, and sorting

- **Search:** `search` is a request parameter handled on the **server** by
  `ProductRepository` name/SKU query methods (case-insensitive name/SKU match,
  excluding soft-deleted rows). Customer app `CatalogApi.products(search:)`
  sends `GET /api/v1/customer/products?search=<text>`.
- **Category filter:** `categoryId` is a numeric id handled on the **server**
  by the product query (`category_id = ?`). Customer app sends
  `categoryId` in the same query string.
- **Sorting:** sorting is **client-side** for the customer app, NOT a backend
  `ORDER BY` option. The backend always returns name order
  (`...OrderByNameAsc`). In `customer-app/lib/features/products/presentation/products_screen.dart`
  the `_ProductsScreenState._sorted` getter sorts the fetched list by
  `effectivePrice` (`price_asc`, `price_desc`) or `name`. The home screen
  `customer-app/lib/features/home/presentation/home_screen.dart` filters its
  already-loaded list in memory (`_filtered`) by category and name.
- **Admin web:** `ProductsPage` sends `search`, `categoryId`, `availableOnly`
  to the backend and displays results in backend name order (no sort control).

### D.4 Product detail, add to cart, cart update

1. **Product detail** — Customer app calls
   `GET /api/v1/customer/products/{publicId}` →
   `CustomerCatalogController.product` → `CatalogService.getProduct`. Returns
   one `ProductResponse` with live stock and `effectivePrice`.
2. **Add to cart** — The cart is **local only** on the device; there is no
   server cart endpoint (`modules/cart` is an empty placeholder package).
   `ProductCard` / `ProductDetailScreen` call `CartController.add(product)`
   (`customer-app/lib/features/cart/state/cart_controller.dart`), which clamps
   the quantity to `stockQuantity`, persists lines as JSON in
   `SharedPreferences` under key `bdqm.cart.v1` (through `KeyValueStore`), and
   calls `notifyListeners()`.
3. **Cart update** — `CartScreen` plus/minus buttons call
   `CartController.setQuantity(publicId, quantity)` (0 removes the line).
   Totals are computed locally in the controller: `subtotal` = Σ
   `effectivePrice × qty`, `discount` = Σ (`basePrice − effectivePrice`) × qty,
   `delivery` = 0 when subtotal ≥ 1000 or cart empty, else 40,
   `total = subtotal − discount + delivery` (same constants as backend:
   `DELIVERY_FEE = 40.00`, `FREE_DELIVERY_THRESHOLD = 1000.00`).
4. **Revalidation before checkout** — `CheckoutScreen._placeOrder` fetches
   fresh products (`CatalogApi.products()`) and calls
   `CartController.revalidate(fresh)`; if a product is unavailable, its price
   changed, or stock is lower than the cart quantity, the order is blocked and
   the message is shown. The server re-checks everything again on checkout.

### D.5 Checkout / place order (COD), stock reduction, idempotency

1. `CheckoutScreen` generates one idempotency key when the screen opens:
   `newIdempotencyKey()` in `customer-app/lib/features/orders/data/order_api.dart`
   (UUID v4 style string). It stays the same across retries of the same screen.
2. Request: `POST /api/v1/customer/checkout` with body
   `{idempotencyKey, items: [{productPublicId, quantity}], deliveryAddress, contactPhone, notes, paymentMethod: "COD"}`
   → `CustomerOrderController.checkout` → `OrderService.checkout(customerPublicId, request)`.
3. **Idempotency:** `OrderRepository.findByIdempotencyKey(key)` is checked
   first. If the key exists and belongs to the same customer, the original
   order is returned unchanged; if it belongs to another customer, a
   `BusinessException` with `CONFLICT` is thrown. The DB also has a unique
   constraint `uk_orders_idempotency_key`.
4. **Validation:** lines are merged by product id (`mergeQuantities`); each
   product must exist, be available and not deleted (else `CONFLICT`).
5. **Stock reduction (no oversell):** for each product,
   `InventoryService.deductForOrder` calls
   `InventoryRepository.findByProductIdForUpdate` (pessimistic write lock,
   `SELECT ... FOR UPDATE`), throws `CONFLICT` "Insufficient stock for product"
   if quantity is too low, otherwise reduces `quantityOnHand` and writes an
   `InventoryAdjustmentEntity` with reason `ORDER_PLACED`.
6. **Totals:** `subtotal` = Σ `basePrice × qty`; `discount` = Σ
   (`basePrice − effectivePrice`) × qty; `deliveryFee` = 0 when subtotal ≥
   1000.00 else 40.00; `total` = subtotal − discount + deliveryFee. Only
   `COD` is allowed (`PaymentMethod`, `@Pattern("COD")` on the request).
7. **Persistence:** `OrderEntity` with status `PENDING` is saved, then
   `OrderItemEntity` snapshots (name, unit price, line total) and the first
   `OrderStatusEventEntity` (PENDING, note "Order placed").
8. Response `201` with `OrderResponse`. Customer app then clears the local cart
   (`CartController.clear()`) and opens the order detail screen. If the request
   fails, the idempotency key is reused on retry, so a duplicate order is not
   created.

### D.6 Order status lifecycle (state machine) and who can change what

Defined in `backend/src/main/java/com/bdquickmart/modules/order/OrderStatus.java`
(`canTransitionTo`):

```
PENDING          → CONFIRMED, CANCELLED, REJECTED
CONFIRMED        → PREPARING, CANCELLED
PREPARING        → READY_FOR_PICKUP, CANCELLED
READY_FOR_PICKUP → ASSIGNED, CANCELLED
ASSIGNED         → PICKED_UP, CANCELLED
PICKED_UP        → OUT_FOR_DELIVERY, FAILED_DELIVERY
OUT_FOR_DELIVERY → DELIVERED, FAILED_DELIVERY
DELIVERED, CANCELLED, REJECTED, FAILED_DELIVERY → terminal (no outgoing)
```

- **Admin / operational roles** (`POST /api/v1/admin/orders/{publicId}/status` →
  `OrderService.transition(publicId, body, riderAction=false)`): can set any
  status allowed by the state machine **except** the four rider-only statuses
  `PICKED_UP`, `OUT_FOR_DELIVERY`, `DELIVERED`, `FAILED_DELIVERY` — trying
  those throws `FORBIDDEN`. Admin web `OrdersPage` offers buttons only for
  `CONFIRMED`, `PREPARING`, `READY_FOR_PICKUP`, `CANCELLED`.
- **Rider** (`POST /api/v1/rider/orders/{publicId}/status` →
  `OrderService.transition(..., riderAction=true)`): may only send
  `PICKED_UP`, `OUT_FOR_DELIVERY`, `DELIVERED`, `FAILED_DELIVERY`, and the
  controller first checks `requireAssignedToMe` (order's rider must be this
  rider).
- Every valid transition saves an `OrderStatusEventEntity` (from, to, note).
- **Cancellation restore:** when the new status `isCancellation()`
  (`CANCELLED`, `REJECTED`, `FAILED_DELIVERY`), `OrderService.transition` calls
  `InventoryService.restoreForCancellation` for every order item, which adds
  the quantity back and writes an adjustment with reason `ORDER_CANCELLED`.
- Invalid transition → `BusinessException` with `CONFLICT` (HTTP 422 body code
  `BDQM-0409`, see section H).

### D.7 Admin assigns rider → rider sees assignment → marks delivered

1. **Admin** opens `OrdersPage`, selects an order with status `CONFIRMED` or
   `READY_FOR_PICKUP`; the dropdown loads `GET /api/v1/admin/riders/eligible`
   (`AdminRiderController.eligible` → `RiderService.eligibleRiders`, filtered to
   ACTIVE, each with `online`).
2. Admin clicks Assign → `POST /api/v1/admin/orders/{publicId}/assign`
   `{riderPublicId}` → `AdminOrderController.assign` →
   `OrderService.assignRider`. It requires the order status to be `CONFIRMED`
   or `READY_FOR_PICKUP`, the user to be role `RIDER` with status `ACTIVE`,
   and the rider to have no active deliveries (orders in `ASSIGNED`,
   `PICKED_UP`, `OUT_FOR_DELIVERY` counted with
   `OrderRepository.countByRiderIdAndStatus`; too many → `CONFLICT`). The order
   transitions to `ASSIGNED` with `riderId` and `assignedAt` set
   (`OrderEntity.transitionTo`), and an event "Rider assigned: <name>" is saved.
3. **Rider app** sees it through `GET /api/v1/rider/orders/assigned` →
   `RiderController.assigned` → `OrderService.listForRider` (orders where
   `rider_id = current rider`, newest first). `AssignmentsScreen` lists them;
   `DashboardScreen` shows the active delivery; `DeliveryScreen` loads the
   order via `GET /api/v1/rider/orders/{publicId}` (controller checks
   `requireAssignedToMe`).
4. **Rider updates status:** `POST /api/v1/rider/orders/{publicId}/status`
   with `{status, note}`. In the app `DeliveryScreen._update` sends
   `PICKED_UP` ("Confirm pickup"), then `OUT_FOR_DELIVERY` ("Out for
   delivery"), then `DELIVERED` ("Complete delivery") or `FAILED_DELIVERY`
   ("Report delivery failure"), always with note "Updated by rider".
   `RiderController.status` verifies assignment then calls
   `OrderService.transition(publicId, body, true)`. On `DELIVERED`,
   `OrderEntity.transitionTo` sets `deliveredAt`; on cancellation-type
   statuses (including `FAILED_DELIVERY`) stock is restored.
5. **Customer** sees the status by polling
   `GET /api/v1/customer/orders/{publicId}` every 5 seconds in
   `OrderDetailScreen`.

### D.8 Wishlist, reorder, low-stock alert

- **Wishlist** (`backend/src/main/java/com/bdquickmart/modules/wishlist/`):
  - Add: `POST /api/v1/customer/wishlist` `{productPublicId}` →
    `CustomerWishlistController.add` → `WishlistService.add` (idempotent; 404
    if product missing/deleted; `BusinessException` 422 if unavailable;
    returns 201 with `WishlistItemResponse`).
  - List: `GET /api/v1/customer/wishlist` → `WishlistService.list`. Each item
    is evaluated against CURRENT product/inventory state: status `AVAILABLE`,
    `OUT_OF_STOCK`, `UNAVAILABLE` (not available flag) or `DELETED`. Response
    has `items`, `totalItems`, `availableItems`.
  - Remove: `DELETE /api/v1/customer/wishlist/{productPublicId}`.
  - Move to cart: `POST /api/v1/customer/wishlist/{productPublicId}/move-to-cart?remove=true`
    with optional `{quantity}` (default 1, 1..99). `WishlistService.moveToCart`
    rejects deleted/unavailable/out-of-stock (422), clamps quantity to stock,
    deletes the wishlist row when `remove=true`, and returns a
    `WishlistCartLineResponse` with live product, price and stock. **No stock
    is deducted here** — only checkout deducts stock. The customer app adds the
    returned line to the local cart.
- **Reorder preview** (`POST /api/v1/customer/orders/{publicId}/reorder` →
  `OrderService.reorder`): checks the order belongs to the caller; for each
  original line compares against current product/stock and labels it:
  `PRODUCT_REMOVED` (deleted/missing), `PRODUCT_UNAVAILABLE` (not available),
  `OUT_OF_STOCK` (stock 0), or available with
  `suggestedQuantity = min(requested, stock)`. It performs **no writes** and
  is not a price quote; the customer app adds available lines to the cart and
  checkout recalculates. Response: `ReorderResponse`.
- **Low-stock alert (admin):** there are no alert rows; low stock is a derived
  state (`quantityOnHand <= reorderThreshold`). Endpoint:
  `GET /api/v1/admin/inventory/low-stock?search=&status=LOW|OUT_OF_STOCK` →
  `AdminInventoryController.lowStock` → `InventoryService.listLowStock`. It
  loads inventory, computes status per row (`OUT_OF_STOCK` when qty = 0, else
  `LOW`), filters by search (name/SKU) and status, and sorts OUT_OF_STOCK
  first, then quantity, then name. Response: `LowStockResponse`
  `{items, totalItems, lowCount, outOfStockCount}`. Threshold changes:
  `PUT /api/v1/admin/inventory/{productPublicId}/threshold` →
  `InventoryService.setThreshold` (no adjustment row). The dashboard also
  reports `lowStockItems` via `InventoryService.countLowStock`.

### D.9 Language switching (Bangla / English) and where it is stored

- Language is a **client-side UI concern only**; the backend has no locale
  endpoint and does not store a user language.
- Customer and rider apps: `LocaleController`
  (`customer-app/lib/core/localization/locale_controller.dart`,
  `rider-app/lib/core/localization/locale_controller.dart`) extends
  `ChangeNotifier`, default locale `bn`, storage key `app_locale` in
  `SharedPreferences`. `load()` reads the saved code; `setLanguageCode(code)`
  saves it and notifies listeners. `ProfileScreen` radio buttons call
  `setLanguageCode('bn')` or `('en')`. `app.dart` rebuilds
  `MaterialApp.router` with `locale: localeController.locale` and
  `AppLocalizations` from `app_localizations.dart`. Most screen labels are
  still hardcoded English strings; the localized strings cover navigation and
  common labels.
- Admin web: English only (no i18n library).
- Backend: timestamps are returned as instants/ISO strings with Jackson time
  zone `Asia/Dhaka` configured in `application.yml`; money is BDT (`৳`).

### D.10 Rider online/offline availability

1. Rider app `DashboardScreen._load` calls `RiderApi.assignedOrders()` then
   `RiderApi.availability()` → `GET /api/v1/rider/availability` →
   `RiderController.availability` → `RiderService.getAvailability(publicId)` →
   returns `{online}` (defaults to offline/false when no row exists).
2. The Switch calls `RiderApi.setAvailability(value)` →
   `POST /api/v1/rider/availability` `{online}` →
   `RiderController.availability` → `RiderService.setAvailability(publicId, online)`.
   `RiderService` requires the user to be a `RIDER` with status `ACTIVE`,
   otherwise `CONFLICT`; it inserts/updates the single `rider_availability`
   row (primary key = user id) and returns "You are online" / "You are offline".
3. Admin sees the online flag in `GET /api/v1/admin/riders` and
   `GET /api/v1/admin/riders/eligible` (via `RiderService.isOnline`).
4. Availability does **not** block assignment: `OrderService.assignRider` does
   not require the rider to be online; the admin console shows online/offline
   as information only.

---

## E. API Endpoint Table

All paths include the `/api/v1` prefix. "Public" = no token required.
"Authenticated" = any valid access token. Role names are the authorities from
`SecurityConfig` / `JwtAuthenticationFilter`.

| Method | Path | Role | Controller.method | Service method | Tables touched |
|---|---|---|---|---|---|
| GET | `/api/v1/health` | Public | `HealthController.health` | none (direct DB probe) | none (probe only) |
| POST | `/api/v1/auth/register` | Public | `AuthController.register` | `AuthService.register` | users |
| POST | `/api/v1/auth/login` | Public | `AuthController.login` | `AuthService.login` | users, refresh_tokens |
| POST | `/api/v1/auth/refresh` | Public | `AuthController.refresh` | `AuthService.refresh` | refresh_tokens, users |
| POST | `/api/v1/auth/logout` | Authenticated | `AuthController.logout` | `AuthService.logout` | refresh_tokens, users |
| GET | `/api/v1/auth/me` | Authenticated | `AuthController.me` | `AuthService.me` | users |
| GET | `/api/v1/customer/ping` | `ROLE_CUSTOMER` | `Customer.RoleProbeController.ping` | none | none |
| GET | `/api/v1/customer/categories` | `ROLE_CUSTOMER` | `CustomerCatalogController.categories` | `CatalogService.listCategories(activeOnly=true)` | categories |
| GET | `/api/v1/customer/products` | `ROLE_CUSTOMER` | `CustomerCatalogController.products` | `CatalogService.listCustomerProducts` | products, categories, inventory |
| GET | `/api/v1/customer/products/{publicId}` | `ROLE_CUSTOMER` | `CustomerCatalogController.product` | `CatalogService.getProduct` | products, categories, inventory |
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
| POST | `/api/v1/rider/orders/{publicId}/status` | `PERM_RIDER_ACTIVE` | `RiderController.status` | `OrderService.getOrder`, `OrderService.transition(riderAction=true)` | orders, order_status_events, inventory, inventory_adjustments (on failure status) |
| GET | `/api/v1/admin/ping` | ADMIN, SUPER_ADMIN, STORE_MANAGER, INVENTORY_OPERATOR | `Admin.RoleProbeController.ping` | none | none |
| GET | `/api/v1/admin/categories` | ADMIN, SUPER_ADMIN, STORE_MANAGER, INVENTORY_OPERATOR | `AdminCatalogController.categories` | `CatalogService.listCategories` | categories |
| GET | `/api/v1/admin/categories/{publicId}` | same four roles | `AdminCatalogController.category` | `CatalogService.getCategory` | categories |
| POST | `/api/v1/admin/categories` | same four roles | `AdminCatalogController.createCategory` | `CatalogService.createCategory` | categories |
| PUT | `/api/v1/admin/categories/{publicId}` | same four roles | `AdminCatalogController.updateCategory` | `CatalogService.updateCategory` | categories |
| DELETE | `/api/v1/admin/categories/{publicId}` | same four roles | `AdminCatalogController.deleteCategory` | `CatalogService.deleteCategory` | categories, products (in-use check) |
| GET | `/api/v1/admin/products` | same four roles | `AdminCatalogController.products` | `CatalogService.listProducts` | products, categories, inventory |
| GET | `/api/v1/admin/products/{publicId}` | same four roles | `AdminCatalogController.product` | `CatalogService.getProduct` | products, categories, inventory |
| POST | `/api/v1/admin/products` | same four roles | `AdminCatalogController.createProduct` | `CatalogService.createProduct` | products, inventory, categories |
| PUT | `/api/v1/admin/products/{publicId}` | same four roles | `AdminCatalogController.updateProduct` | `CatalogService.updateProduct` | products, categories, inventory |
| DELETE | `/api/v1/admin/products/{publicId}` | same four roles | `AdminCatalogController.deleteProduct` | `CatalogService.deleteProduct` | products |
| GET | `/api/v1/admin/inventory` | same four roles | `AdminInventoryController.all` | `InventoryService.list` | inventory, products |
| GET | `/api/v1/admin/inventory/low-stock` | same four roles | `AdminInventoryController.lowStock` | `InventoryService.listLowStock` | inventory, products |
| GET | `/api/v1/admin/inventory/{productPublicId}` | same four roles | `AdminInventoryController.one` | `InventoryService.getByProductPublicId` | inventory, products |
| GET | `/api/v1/admin/inventory/{productPublicId}/history` | same four roles | `AdminInventoryController.history` | `InventoryService.history` | inventory_adjustments, inventory, products |
| PUT | `/api/v1/admin/inventory/{productPublicId}/stock` | same four roles | `AdminInventoryController.setStock` | `InventoryService.setStock` | inventory, inventory_adjustments, products |
| PUT | `/api/v1/admin/inventory/{productPublicId}/threshold` | same four roles | `AdminInventoryController.setThreshold` | `InventoryService.setThreshold` | inventory, products |
| POST | `/api/v1/admin/inventory/{productPublicId}/adjust` | same four roles | `AdminInventoryController.adjust` | `InventoryService.adjust` | inventory, inventory_adjustments, products |
| GET | `/api/v1/admin/orders` | same four roles | `AdminOrderController.orders` | `OrderService.listAll` | orders, order_items, order_status_events, users |
| GET | `/api/v1/admin/orders/{publicId}` | same four roles | `AdminOrderController.order` | `OrderService.getOrder` | orders, order_items, order_status_events, users |
| POST | `/api/v1/admin/orders/{publicId}/status` | same four roles | `AdminOrderController.status` | `OrderService.transition(riderAction=false)` | orders, order_status_events, inventory, inventory_adjustments (on cancellation) |
| POST | `/api/v1/admin/orders/{publicId}/assign` | same four roles | `AdminOrderController.assign` | `OrderService.assignRider` | orders, order_status_events, users |
| GET | `/api/v1/admin/orders/assignments/available` | same four roles | `AdminOrderController.availableAssignments` | `OrderService.availableAssignments` | orders, order_items, order_status_events |
| GET | `/api/v1/admin/dashboard/summary` | same four roles | `AdminOrderController.dashboard` | `OrderService.dashboard` | orders, users, inventory |
| GET | `/api/v1/admin/riders` | `PERM_APPROVE_RIDERS` (ADMIN, SUPER_ADMIN) | `AdminRiderController.all` | `RiderService.isOnline` per user | users, rider_availability |
| GET | `/api/v1/admin/riders/eligible` | `PERM_APPROVE_RIDERS` | `AdminRiderController.eligible` | `RiderService.eligibleRiders`, `RiderService.isOnline` | users, rider_availability |
| GET | `/api/v1/admin/riders/pending` | `PERM_APPROVE_RIDERS` | `AdminRiderController.pending` | `AuthService.pendingRiders` | users |
| POST | `/api/v1/admin/riders/{publicId}/approve` | `PERM_APPROVE_RIDERS` | `AdminRiderController.approve` | `AuthService.approveRider` | users |
| POST | `/api/v1/admin/riders/{publicId}/reject` | `PERM_APPROVE_RIDERS` | `AdminRiderController.reject` | `AuthService.rejectRider` | users |
| POST | `/api/v1/admin/users/provision` | `PERM_PROVISION_PRIVILEGED` (SUPER_ADMIN) | `AdminUserController.provision` | `AuthService.provision` | users |

Non-API endpoints: `/actuator/**` (health, info, metrics), `/v3/api-docs/**`,
`/swagger-ui/**`, `/swagger-ui.html`, `/api-docs/**`, `/ws/tracking`
(WebSocket, placeholder) — all public per `SecurityConfig`.

---

## F. Database

PostgreSQL 17 (Supabase). Internal PKs are `BIGINT IDENTITY`; external ids
(`public_id`, `family_id`) are UUID v4 strings stored as `VARCHAR(36)`.
Timestamps are `TIMESTAMPTZ` (UTC); money is `NUMERIC(12,2)`.

### F.1 Main tables and key columns

- **users** — `id`, `public_id` (unique), `email`, `phone`, `password_hash`,
  `full_name`, `role`, `status`, `version`, `created_at`, `updated_at`,
  `deleted_at`. Unique indexes on `lower(email)` and `lower(phone)`; CHECK
  constraints for the six roles and four statuses.
- **refresh_tokens** — `id`, `token_hash` (unique, SHA-256 hex), `family_id`,
  `user_id` (FK users), `expires_at`, `created_at`, `revoked_at`,
  `replaced_by_hash`, `version`.
- **categories** — `id`, `public_id`, `name` (unique), `description`,
  `image_url`, `is_active`, `version`, timestamps, `deleted_at`.
- **products** — `id`, `public_id`, `name`, `description`, `sku` (unique),
  `category_id` (FK categories, SET NULL), `base_price`, `discount_price`,
  `image_url`, `is_available`, `version`, timestamps, `deleted_at`.
- **inventory** — `id`, `product_id` (unique, FK products), `quantity_on_hand`,
  `reorder_threshold` (default 5), `version`, `updated_at`.
- **inventory_adjustments** — `id`, `public_id`, `product_id`, `delta`,
  `quantity_after`, `reason`, `reference`, `created_at` (append-only audit).
- **orders** — `id`, `public_id`, `idempotency_key` (unique), `customer_id`
  (FK users), `rider_id` (FK users, nullable), `status`, `payment_method`
  (only `COD`), `delivery_address`, `contact_phone`, `notes`,
  `subtotal_amount`, `discount_amount`, `delivery_fee`, `total_amount`,
  `assigned_at`, `picked_up_at`, `delivered_at`, `version`, timestamps.
- **order_items** — `id`, `order_id` (FK orders, CASCADE), `product_id`,
  `product_public_id`, `product_name`, `unit_price`, `quantity`, `line_total`
  (price/name snapshot).
- **order_status_events** — `id`, `order_id` (FK orders, CASCADE),
  `public_id`, `from_status`, `to_status`, `note`, `created_at`.
- **rider_availability** — `user_id` (PK, FK users), `online`, `updated_at`.
- **wishlists** — `id`, `public_id`, `user_id` (FK users), `product_id`
  (FK products), `created_at`, unique `(user_id, product_id)`.
- **low_stock_products** (V4 view) — derived projection of inventory rows where
  `quantity_on_hand <= reorder_threshold` and product is not deleted.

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
        varchar sku
        bigint category_id FK
        numeric base_price
        numeric discount_price
        boolean is_available
        timestamptz deleted_at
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

> সহজ বাংলায়: `users`-এর সাথে `orders` দুইভাবে যুক্ত — customer হিসেবে এবং
> rider হিসেবে। `products`-এর সাথে এক-একটি `inventory` row, আর প্রতিটি স্টক
> পরিবর্তনের হিসাব থাকে `inventory_adjustments`-এ।

### F.3 Flyway migrations (V1–V4)

| Version | File | What it creates |
|---|---|---|
| V1 | `backend/src/main/resources/db/migration/V1__init_auth_schema.sql` | `users`, `refresh_tokens`, lower() unique indexes, CHECK constraints |
| V2 | `backend/src/main/resources/db/migration/V2__commerce_schema.sql` | `categories`, `products`, `inventory`, `inventory_adjustments`, `orders`, `order_items`, `order_status_events`, `rider_availability` |
| V3 | `backend/src/main/resources/db/migration/V3__wishlist_schema.sql` | `wishlists` with unique `(user_id, product_id)` |
| V4 | `backend/src/main/resources/db/migration/V4__inventory_low_stock.sql` | partial index `idx_inventory_low_stock_active`, view `low_stock_products` |

Migrations are applied **out-of-band** with a DDL-capable role
(`mvn -B flyway:migrate ...` as documented in
`docs/development/local-setup.md`); the running app uses a least-privilege DML
role and `spring.flyway.enabled=false` by default. Known issue: the Flyway
history table has an anomaly (only V1 recorded while V2–V4 were applied) — see
`PROJECT_KNOWLEDGE.md`.

---

## G. Sequence Diagrams

### G.1 Login (and authenticated request)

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
        AS->>JS: issueAccessToken and issueRefreshToken (new familyId)
        JS-->>AS: access JWT and refresh JWT
        AS->>DB: save RefreshTokenEntity with SHA-256 hash
        AS-->>AC: AuthResponse
        AC-->>C: 200 ApiResponse with accessToken and refreshToken
    end

    Note over C,DB: Next request carries Authorization Bearer accessToken
    C->>AC: GET /api/v1/auth/me
    Note over AC: JwtAuthenticationFilter parses JWT, requires purpose access, loads user from DB, builds authorities
    AC-->>C: 200 UserResponse
```

### G.2 Place order (COD checkout)

```mermaid
sequenceDiagram
    autonumber
    participant App as Customer App (CheckoutScreen)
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
    participant Admin as Admin Web (OrdersPage)
    participant AO as AdminOrderController
    participant OS as OrderService
    participant DB as PostgreSQL
    participant RC as RiderController
    participant RApp as Rider App (DeliveryScreen)

    Admin->>AO: POST /api/v1/admin/orders/{publicId}/assign with riderPublicId
    AO->>OS: assignRider(publicId, AssignRiderRequest)
    OS->>DB: check order status CONFIRMED or READY_FOR_PICKUP
    OS->>DB: check rider is RIDER ACTIVE and has no active deliveries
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
    RApp->>RC: POST /api/v1/rider/orders/{publicId}/status with DELIVERED
    RC->>OS: transition(publicId, request, riderAction true)
    OS->>DB: set deliveredAt, save event
    RC-->>RApp: 200 OrderResponse DELIVERED
```

---

## H. Error Handling and Security

### H.1 Response envelope and error codes

Every response is `ApiResponse`:
`{success, code, message, data, path, timestamp, traceId}`. `ApiCode`
(`backend/src/main/java/com/bdquickmart/common/api/ApiCode.java`) defines:

| Code | Meaning | Typical HTTP status |
|---|---|---|
| `BDQM-0000` | Success | 200 / 201 |
| `BDQM-0400` | Validation error | 400 |
| `BDQM-0401` | Unauthorized (refresh invalid) | 401 |
| `BDQM-0402` | Invalid credentials | 401 |
| `BDQM-0403` | Forbidden | 403 |
| `BDQM-0404` | Not found | 404 |
| `BDQM-0409` | Conflict (duplicate, insufficient stock, invalid transition) | 409 or 422 |
| `BDQM-0410` | Access token invalid | 401 |
| `BDQM-0411` | Access token expired | 401 |
| `BDQM-0412` | Account disabled/rejected | 401 |
| `BDQM-0422` | Unprocessable entity (business rule) | 422 |
| `BDQM-0500` | Internal error | 500 |
| `BDQM-0503` | Service unavailable | 503 |

`GlobalExceptionHandler` (`backend/src/main/java/com/bdquickmart/common/exception/GlobalExceptionHandler.java`)
maps exceptions: `BusinessException` → HTTP 422 with its own `ApiCode` in the
body; `MethodArgumentNotValidException` → 400 `VALIDATION_ERROR`;
`InvalidCredentialsException` → 401 `INVALID_CREDENTIALS`;
`AccountDisabledException` → 401 `ACCOUNT_DISABLED`;
`InvalidRefreshTokenException` → 401 `UNAUTHORIZED`;
`DuplicateResourceException` / `DataIntegrityViolationException` → 409
`CONFLICT`; `ResourceNotFoundException` → 404 `NOT_FOUND`; any other
`Exception` → 500 `INTERNAL_ERROR`. `TraceIdFilter` adds `X-Trace-Id` (also in
MDC `traceId`) to every request/response/log line.

### H.2 JWT access/refresh tokens

- **Access token:** HS256, claims `sub` (user publicId), `iss`, `iat`, `exp`,
  `jti`, `purpose=access`, `role`. Default lifetime 900 s
  (`app.jwt.access-expiration-seconds` / `JWT_ACCESS_EXPIRATION`).
- **Refresh token:** same signing, `purpose=refresh`, `familyId`, default
  lifetime 604800 s. Only its SHA-256 hash is stored in `refresh_tokens`.
- **Rotation & replay detection:** `AuthService.refresh` locks the row
  (`findByHashForUpdate`), revokes the old row (`revokedAt`,
  `replacedByHash`) and issues a new pair in the same family. Reuse of a
  revoked token revokes the whole family.
- **Secret:** `JWT_SECRET` env var (min 32 bytes). In test/dev an ephemeral key
  may be generated when explicitly allowed (`allowEphemeralDevKey`); production
  must set a real secret (placeholder: `<your-jwt-secret>`).
- **Stateless:** `SessionCreationPolicy.STATELESS`; no server session.

### H.3 Roles and authorities

| Authority | Granted to |
|---|---|
| `ROLE_CUSTOMER`, `ROLE_RIDER`, `ROLE_ADMIN`, `ROLE_SUPER_ADMIN`, `ROLE_STORE_MANAGER`, `ROLE_INVENTORY_OPERATOR` | Every authenticated user, from DB role |
| `PERM_RIDER_ACTIVE` | RIDER with status ACTIVE |
| `PERM_APPROVE_RIDERS` | ADMIN and SUPER_ADMIN |
| `PERM_PROVISION_PRIVILEGED` | SUPER_ADMIN only |

Authorities are rebuilt from the database on every request, so disabling or
rejecting a user takes effect immediately even if their access token has not
expired.

### H.4 CORS, validation, other security

- **CORS:** `WebConfig.corsConfigurationSource` uses the configured origin list
  (`APP_CORS_ALLOWED_ORIGINS`), default includes `http://localhost:5173`,
  `http://localhost:3000`, `https://bdquickmart.vercel.app`. Credentials are
  allowed, so `*` cannot be used. Preflight `OPTIONS /**` is permitted in
  `SecurityConfig`. `X-Trace-Id` is exposed.
- **Password hashing:** BCrypt via `PasswordEncoder` bean in `SecurityConfig`.
- **Validation:** Jakarta Bean Validation annotations on DTOs
  (`@NotBlank`, `@Email`, `@Size`, `@Min`, `@Pattern("COD")` etc.) plus service
  checks (`validateProduct`, `requireAssignedToMe`, etc.).
- **Soft delete:** products and categories set `deleted_at`; queries exclude
  deleted rows; orders keep snapshot rows.
- **Idempotency:** unique `orders.idempotency_key`; same customer + same key
  returns the original order.
- **WebSocket:** `/ws/tracking` is public and uses the same allowed origins;
  the handler is a placeholder (`NoopTrackingHandler`).

> সহজ বাংলায়: প্রতিটি error response-এ একটি `BDQM-xxxx` কোড ও `traceId` থাকে,
> তাই লগ খুঁজে সমস্যা বের করা সহজ। JWT স্টেটলেস — সার্ভারে সেশন রাখা হয় না।

---

## I. How to Demo and Prove It Live

### Run locally

1. Start backend (loads root `.env` into the process and runs Maven):
   `.\start-backend.ps1` from the repo root (PowerShell). Alternative:
   `cd backend && mvn spring-boot:run` with environment variables set.
2. Health check: `curl http://localhost:8080/api/v1/health` → JSON with
   `success: true` and database status.
3. Swagger UI: open `http://localhost:8080/swagger-ui.html` (raw JSON:
   `http://localhost:8080/v3/api-docs`).
4. Actuator: `http://localhost:8080/actuator/health/liveness` and
   `http://localhost:8080/actuator/health/readiness`.
5. Run tests: `cd backend && mvn -B clean verify` (H2 in PostgreSQL mode; the
   Testcontainers PostgreSQL test is skipped when Docker is not available).
6. Run admin web: `cd admin-web && npm run dev` (default
   `http://localhost:5173`), built with `npm run build`, linted with
   `npm run lint`.

### Prove flows in the browser DevTools (Network tab)

- **Login:** submit login form → `POST /api/v1/auth/login` → 200; response
  `data.accessToken`, `data.refreshToken`, `data.user.role`. Check the next
  request has header `Authorization: Bearer ...`.
- **Refresh:** wait for access token expiry or force a 401 → `POST
  /api/v1/auth/refresh` with the refresh token; retried original request
  succeeds. Reusing an old refresh token returns 401.
- **Product list / search / category:** `GET /api/v1/customer/products` →
  `data` array; add `?search=rice` or `?categoryId=1` → filtered array. In the
  customer app, selecting "Price: low to high" on `ProductsScreen` sends **no
  new request** — sorting happens in the app (`_sorted` getter).
- **Checkout:** place a COD order → `POST /api/v1/customer/checkout` → 201
  `data.publicId`, `data.status = PENDING`. Retry with the same
  `idempotencyKey` returns the same order id. Check stock decreased via
  `GET /api/v1/admin/inventory` or the low-stock page.
- **Admin lifecycle:** `POST /api/v1/admin/orders/{publicId}/status` with
  `CONFIRMED`, then `PREPARING`, then `READY_FOR_PICKUP`; then
  `POST /api/v1/admin/orders/{publicId}/assign`; rider app sends
  `PICKED_UP`, `OUT_FOR_DELIVERY`, `DELIVERED` via
  `POST /api/v1/rider/orders/{publicId}/status`; customer order detail shows
  the new status within 5 seconds (polling).
- **Role enforcement:** call `/api/v1/admin/orders` with a customer token →
  403 `BDQM-0403`; call `/api/v1/rider/orders/assigned` as a PENDING rider →
  403 (no `PERM_RIDER_ACTIVE`).

---

## J. Not Implemented / Known Limitations (Honest List)

- **Online payments:** only `COD` exists (`PaymentMethod` enum, DB CHECK
  `payment_method IN ('COD')`). `modules/payment` is an empty placeholder.
- **Real-time tracking:** WebSocket endpoint `/ws/tracking` exists but
  `NoopTrackingHandler` only sends a "connected" message. No GPS/location
  storage. Customer app polls order detail every 5 seconds
  (`OrderDetailScreen` `Timer.periodic`).
- **AI / analytics forecast:** `modules/ai` and `modules/analytics` are empty
  `package-info.java` files; `app.ai.enabled=false`; admin Analytics page shows
  "Demand forecast: Unavailable — Not implemented in Phase 1".
- **Server-side cart:** no cart table or cart endpoints; `modules/cart` is
  empty; cart lives in the customer app's SharedPreferences.
- **Push notifications:** `modules/notification` is empty.
- **Rider offers / acceptance:** there is no offer/accept flow; admin assigns a
  rider directly (`OrderService.assignRider`). `modules/delivery` is empty.
- **Store management:** `modules/store` and `modules/product` are empty.
- **Product pagination and backend sorting:** product list is unpaginated and
  always name-ordered on the server; sorting is client-side in the customer
  app.
- **Inventory low-stock report** is filtered/sorted in memory in
  `InventoryService.listLowStock` (after loading rows).
- **Availability does not affect assignment:** an offline rider can still be
  assigned.
- **Flyway history anomaly:** production Flyway history records only V1 while
  V2–V4 were applied manually (known issue #13 in `PROJECT_KNOWLEDGE.md`).
- **Hardcoded language coverage:** backend has no localization; apps translate
  only part of the UI strings.

---

## K. Where to Change What (Cheat Sheet)

| I want to change... | Edit this file |
|---|---|
| Add a new API endpoint | New/existing controller class in the matching module package under `backend/src/main/java/com/bdquickmart/modules/`, then add the route rule in `backend/src/main/java/com/bdquickmart/config/SecurityConfig.java` |
| Change who can call an endpoint | `backend/src/main/java/com/bdquickmart/config/SecurityConfig.java` (`authorizeHttpRequests`) |
| Change role → permission mapping | `backend/src/main/java/com/bdquickmart/modules/auth/JwtAuthenticationFilter.java` |
| Change order status rules | `backend/src/main/java/com/bdquickmart/modules/order/OrderStatus.java` (`canTransitionTo`) |
| Change delivery fee / free-delivery threshold | `backend/src/main/java/com/bdquickmart/modules/order/OrderService.java` constants `DELIVERY_FEE`, `FREE_DELIVERY_THRESHOLD` (and customer app `cart_controller.dart` for display) |
| Change checkout logic / idempotency | `backend/src/main/java/com/bdquickmart/modules/order/OrderService.java` (`checkout`) |
| Change stock deduction / low-stock rules | `backend/src/main/java/com/bdquickmart/modules/inventory/InventoryService.java` |
| Change rider assignment rules | `backend/src/main/java/com/bdquickmart/modules/order/OrderService.java` (`assignRider`) |
| Change wishlist status logic | `backend/src/main/java/com/bdquickmart/modules/wishlist/WishlistService.java` |
| Change token lifetimes / claims | `backend/src/main/java/com/bdquickmart/config/JwtProperties.java`, `backend/src/main/java/com/bdquickmart/modules/auth/JwtService.java`, `backend/src/main/resources/application.yml` |
| Change CORS origins | `backend/src/main/java/com/bdquickmart/config/WebConfig.java` defaults + env `APP_CORS_ALLOWED_ORIGINS` (`render.yaml`) |
| Change error codes / messages | `backend/src/main/java/com/bdquickmart/common/api/ApiCode.java`, `backend/src/main/java/com/bdquickmart/common/exception/GlobalExceptionHandler.java` |
| Change DB schema | Add a new SQL migration file in `backend/src/main/resources/db/migration/` and matching entity fields |
| Change health check behaviour | `backend/src/main/java/com/bdquickmart/common/api/HealthController.java` |
| Change Swagger title/server | `backend/src/main/java/com/bdquickmart/config/OpenApiConfig.java` |
| Change CORS/WebSocket origins | `backend/src/main/java/com/bdquickmart/config/WebSocketConfig.java` (uses `app.cors.allowed-origins`) |
