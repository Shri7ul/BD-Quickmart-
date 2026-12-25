package com.bdquickmart;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bdquickmart.modules.auth.dto.LoginRequest;
import com.bdquickmart.modules.catalog.dto.ProductRequest;
import com.bdquickmart.modules.inventory.dto.StockUpdateRequest;
import com.bdquickmart.modules.user.AccountStatus;
import com.bdquickmart.modules.user.UserEntity;
import com.bdquickmart.modules.user.UserRole;
import com.bdquickmart.modules.wishlist.dto.AddWishlistRequest;
import com.bdquickmart.modules.wishlist.dto.MoveToCartRequest;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

/** Phase 2 M2.2: persistent, ownership-scoped wishlist with current-data cart moves. */
@DisplayName("Phase 2 wishlist")
class WishlistIntegrationTest extends BaseIntegrationTest {

    private static final String PASSWORD = "password123";

    private String userToken(UserRole role, AccountStatus status, String email) throws Exception {
        String phone = "01" + UUID.randomUUID().toString().replace("-", "").substring(0, 9);
        UserEntity user = userRepository.save(new UserEntity(UUID.randomUUID().toString(), email, phone,
                passwordEncoder.encode(PASSWORD), "Test " + role, role, status));
        String body = objectMapper.writeValueAsString(new LoginRequest(email, PASSWORD));
        String response = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode data = objectMapper.readTree(response).get("data");
        return data.get("accessToken").asText() + "|" + user.getPublicId();
    }

    private String bearer(String tokenWithId) {
        return "Bearer " + tokenWithId.split("\\|")[0];
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    private String newSku() {
        return "SKU-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    private String setupProduct(String admin, String name, String price, int stock, boolean available)
            throws Exception {
        String response = mockMvc.perform(post("/api/v1/admin/products")
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new ProductRequest(name, null, newSku(), null,
                                new BigDecimal(price), null, null, available))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String publicId = objectMapper.readTree(response).get("data").get("publicId").asText();
        setStock(admin, publicId, stock);
        return publicId;
    }

    private void setStock(String admin, String productPublicId, int stock) throws Exception {
        mockMvc.perform(put("/api/v1/admin/inventory/{id}/stock", productPublicId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new StockUpdateRequest(stock, 2))))
                .andExpect(status().isOk());
    }

    private void add(String customer, String productPublicId, int expectedStatus) throws Exception {
        mockMvc.perform(post("/api/v1/customer/wishlist")
                        .header(HttpHeaders.AUTHORIZATION, bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new AddWishlistRequest(productPublicId))))
                .andExpect(status().is(expectedStatus));
    }

    private JsonNode list(String customer, int expectedStatus) throws Exception {
        String response = mockMvc.perform(get("/api/v1/customer/wishlist")
                        .header(HttpHeaders.AUTHORIZATION, bearer(customer)))
                .andExpect(status().is(expectedStatus))
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("data");
    }

    private JsonNode moveToCart(String customer, String productPublicId, MoveToCartRequest body,
                                boolean remove, int expectedStatus) throws Exception {
        var request = post("/api/v1/customer/wishlist/{id}/move-to-cart", productPublicId)
                .header(HttpHeaders.AUTHORIZATION, bearer(customer))
                .param("remove", String.valueOf(remove));
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json(body));
        }
        String response = mockMvc.perform(request)
                .andExpect(status().is(expectedStatus))
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response);
    }

    @Test
    @DisplayName("1. Add is idempotent and entries are scoped to the owning customer")
    void addIsIdempotentAndScoped() throws Exception {
        String admin = userToken(UserRole.ADMIN, AccountStatus.ACTIVE, "admin@wish.test");
        String owner = userToken(UserRole.CUSTOMER, AccountStatus.ACTIVE, "owner@wish.test");
        String other = userToken(UserRole.CUSTOMER, AccountStatus.ACTIVE, "other@wish.test");
        String product = setupProduct(admin, "Milk", "50.00", 4, true);

        add(owner, product, 201);
        add(owner, product, 201); // duplicate save must be a no-op, not a second row

        JsonNode mine = list(owner, 200);
        assertEquals(1, mine.get("totalItems").asInt());
        assertEquals(1, mine.get("availableItems").asInt());
        assertEquals(1, mine.get("items").size());
        assertEquals(product, mine.get("items").get(0).get("productPublicId").asText());
        assertEquals("AVAILABLE", mine.get("items").get(0).get("status").asText());

        assertEquals(0, list(other, 200).get("totalItems").asInt());
    }

    @Test
    @DisplayName("2. Out-of-stock entries stay visible but cannot move to cart until stock returns")
    void outOfStockHandling() throws Exception {
        String admin = userToken(UserRole.ADMIN, AccountStatus.ACTIVE, "admin@wish.test");
        String customer = userToken(UserRole.CUSTOMER, AccountStatus.ACTIVE, "c@wish.test");
        String product = setupProduct(admin, "Bread", "40.00", 0, true);
        add(customer, product, 201);

        JsonNode empty = list(customer, 200);
        assertEquals("OUT_OF_STOCK", empty.get("items").get(0).get("status").asText());
        assertEquals(false, empty.get("items").get(0).get("inStock").asBoolean());
        assertEquals(0, empty.get("availableItems").asInt());
        moveToCart(customer, product, null, true, 422);

        setStock(admin, product, 3);
        JsonNode stocked = list(customer, 200);
        assertEquals("AVAILABLE", stocked.get("items").get(0).get("status").asText());
        assertEquals(3, stocked.get("items").get(0).get("stockQuantity").asInt());
        JsonNode line = moveToCart(customer, product, new MoveToCartRequest(2), true, 200);
        assertEquals(2, line.get("data").get("quantity").asInt());
        assertEquals(80.0, line.get("data").get("lineTotal").asDouble(), 0.001);
    }

    @Test
    @DisplayName("3. Deleted and unavailable products are handled; removal still works")
    void deletedAndUnavailableHandling() throws Exception {
        String admin = userToken(UserRole.ADMIN, AccountStatus.ACTIVE, "admin@wish.test");
        String customer = userToken(UserRole.CUSTOMER, AccountStatus.ACTIVE, "c@wish.test");

        // Unavailable products cannot be saved.
        String unavailable = setupProduct(admin, "Hidden", "20.00", 5, false);
        add(customer, unavailable, 422);

        String product = setupProduct(admin, "Eggs", "60.00", 5, true);
        add(customer, product, 201);
        mockMvc.perform(delete("/api/v1/admin/products/{id}", product)
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk());

        JsonNode afterDelete = list(customer, 200);
        assertEquals(1, afterDelete.get("totalItems").asInt());
        assertEquals("DELETED", afterDelete.get("items").get(0).get("status").asText());
        assertEquals(true, afterDelete.get("items").get(0).get("deleted").asBoolean());
        moveToCart(customer, product, null, true, 422);

        // A soft-deleted product's entry can still be removed by its owner.
        mockMvc.perform(delete("/api/v1/customer/wishlist/{id}", product)
                        .header(HttpHeaders.AUTHORIZATION, bearer(customer)))
                .andExpect(status().isOk());
        assertEquals(0, list(customer, 200).get("totalItems").asInt());
    }

    @Test
    @DisplayName("4. Move-to-cart uses CURRENT price, clamps to stock, and obeys remove=false")
    void moveToCartUsesCurrentData() throws Exception {
        String admin = userToken(UserRole.ADMIN, AccountStatus.ACTIVE, "admin@wish.test");
        String customer = userToken(UserRole.CUSTOMER, AccountStatus.ACTIVE, "c@wish.test");
        String product = setupProduct(admin, "Oil", "100.00", 2, true);
        add(customer, product, 201);

        // Price and stock change after the item was saved.
        mockMvc.perform(put("/api/v1/admin/products/{id}", product)
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new ProductRequest("Oil", null, newSku(), null,
                                new BigDecimal("150.00"), null, null, true))))
                .andExpect(status().isOk());
        setStock(admin, product, 3);

        JsonNode line = moveToCart(customer, product, new MoveToCartRequest(9), false, 200)
                .get("data");
        assertEquals(3, line.get("quantity").asInt()); // clamped to current stock
        assertEquals(150.0, line.get("unitPrice").asDouble(), 0.001);
        assertEquals(450.0, line.get("lineTotal").asDouble(), 0.001);
        assertEquals(150.0, line.get("product").get("effectivePrice").asDouble(), 0.001);
        assertEquals(1, list(customer, 200).get("totalItems").asInt()); // remove=false kept it

        moveToCart(customer, product, null, true, 200); // default one unit, remove entry
        assertEquals(0, list(customer, 200).get("totalItems").asInt());
    }

    @Test
    @DisplayName("5. Another customer cannot remove or move someone else's wishlist entry")
    void ownershipIsEnforced() throws Exception {
        String admin = userToken(UserRole.ADMIN, AccountStatus.ACTIVE, "admin@wish.test");
        String owner = userToken(UserRole.CUSTOMER, AccountStatus.ACTIVE, "owner@wish.test");
        String other = userToken(UserRole.CUSTOMER, AccountStatus.ACTIVE, "other@wish.test");
        String product = setupProduct(admin, "Tea", "80.00", 5, true);
        add(owner, product, 201);

        mockMvc.perform(delete("/api/v1/customer/wishlist/{id}", product)
                        .header(HttpHeaders.AUTHORIZATION, bearer(other)))
                .andExpect(status().isNotFound());
        moveToCart(other, product, null, true, 404);
        assertEquals(1, list(owner, 200).get("totalItems").asInt());
    }

    @Test
    @DisplayName("6. Unauthenticated access is rejected and blank product ids fail validation")
    void securityAndValidation() throws Exception {
        mockMvc.perform(get("/api/v1/customer/wishlist")).andExpect(status().isUnauthorized());

        String customer = userToken(UserRole.CUSTOMER, AccountStatus.ACTIVE, "c@wish.test");
        mockMvc.perform(post("/api/v1/customer/wishlist")
                        .header(HttpHeaders.AUTHORIZATION, bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new AddWishlistRequest("  "))))
                .andExpect(status().isBadRequest());
    }
}
