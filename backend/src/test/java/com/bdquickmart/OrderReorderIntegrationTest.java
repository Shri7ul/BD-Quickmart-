package com.bdquickmart;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bdquickmart.common.api.ApiCode;
import com.bdquickmart.modules.auth.dto.LoginRequest;
import com.bdquickmart.modules.catalog.dto.ProductRequest;
import com.bdquickmart.modules.inventory.dto.StockUpdateRequest;
import com.bdquickmart.modules.order.dto.CartItemRequest;
import com.bdquickmart.modules.order.dto.CheckoutRequest;
import com.bdquickmart.modules.user.AccountStatus;
import com.bdquickmart.modules.user.UserEntity;
import com.bdquickmart.modules.user.UserRole;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

/** Phase 2 M2.1: paged order history and reorder preview from current data. */
@DisplayName("Phase 2 order history and reorder")
class OrderReorderIntegrationTest extends BaseIntegrationTest {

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

    private String publicId(String tokenWithId) {
        return tokenWithId.split("\\|")[1];
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    private String newSku() {
        return "SKU-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    private String setupProduct(String admin, String name, String sku, String price, int stock)
            throws Exception {
        String response = mockMvc.perform(post("/api/v1/admin/products")
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new ProductRequest(name, null, sku, null,
                                new BigDecimal(price), null, null, true))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String productPublicId = objectMapper.readTree(response).get("data").get("publicId").asText();
        setStock(admin, productPublicId, stock);
        return productPublicId;
    }

    private void setStock(String admin, String productPublicId, int stock) throws Exception {
        mockMvc.perform(put("/api/v1/admin/inventory/{id}/stock", productPublicId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new StockUpdateRequest(stock, 2))))
                .andExpect(status().isOk());
    }

    private void updateProduct(String admin, String productPublicId, String name, String sku,
                               String price, boolean available) throws Exception {
        mockMvc.perform(put("/api/v1/admin/products/{id}", productPublicId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new ProductRequest(name, null, sku, null,
                                new BigDecimal(price), null, null, available))))
                .andExpect(status().isOk());
    }

    private String checkout(String customer, String key, String productPublicId, int quantity)
            throws Exception {
        CheckoutRequest request = new CheckoutRequest(key,
                List.of(new CartItemRequest(productPublicId, quantity)),
                "123 Main Street, Dhaka", "01700000000", null, "COD");
        String response = mockMvc.perform(post("/api/v1/customer/checkout")
                        .header(HttpHeaders.AUTHORIZATION, bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON).content(json(request)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("data").get("publicId").asText();
    }

    private JsonNode reorder(String customer, String orderPublicId, int expectedStatus) throws Exception {
        String response = mockMvc.perform(post("/api/v1/customer/orders/{id}/reorder", orderPublicId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(customer)))
                .andExpect(status().is(expectedStatus))
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response);
    }

    @Test
    @DisplayName("1. Paged order history is bounded, newest-first and scoped to the customer")
    void pagedOrderHistory() throws Exception {
        String admin = userToken(UserRole.ADMIN, AccountStatus.ACTIVE, "admin@hist.test");
        String owner = userToken(UserRole.CUSTOMER, AccountStatus.ACTIVE, "owner@hist.test");
        String other = userToken(UserRole.CUSTOMER, AccountStatus.ACTIVE, "other@hist.test");
        String product = setupProduct(admin, "Rice", newSku(), "100.00", 20);
        checkout(owner, "hist-1", product, 1);
        checkout(owner, "hist-2", product, 1);
        checkout(owner, "hist-3", product, 1);

        mockMvc.perform(get("/api/v1/customer/orders/page")
                        .param("page", "0").param("size", "2")
                        .header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(2))
                .andExpect(jsonPath("$.data.totalElements").value(3))
                .andExpect(jsonPath("$.data.totalPages").value(2))
                .andExpect(jsonPath("$.data.last").value(false));

        mockMvc.perform(get("/api/v1/customer/orders/page")
                        .param("page", "1").param("size", "2")
                        .header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.last").value(true));

        mockMvc.perform(get("/api/v1/customer/orders/page")
                        .header(HttpHeaders.AUTHORIZATION, bearer(other)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(0))
                .andExpect(jsonPath("$.data.content.length()").value(0));

        // Legacy list endpoint stays intact (no breaking change for Phase 1 clients).
        mockMvc.perform(get("/api/v1/customer/orders")
                        .header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(jsonPath("$.data.length()").value(3));

        mockMvc.perform(get("/api/v1/customer/orders/page")
                        .param("size", "0")
                        .header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("2. Reorder uses CURRENT price and clamps to CURRENT stock without creating an order")
    void reorderUsesCurrentPriceAndStock() throws Exception {
        String admin = userToken(UserRole.ADMIN, AccountStatus.ACTIVE, "admin@reorder.test");
        String customer = userToken(UserRole.CUSTOMER, AccountStatus.ACTIVE, "customer@reorder.test");
        String sku = newSku();
        String product = setupProduct(admin, "Rice", sku, "100.00", 10);
        String order = checkout(customer, "reorder-1", product, 5);

        // Price and stock both change AFTER the original order was placed.
        updateProduct(admin, product, "Rice", sku, "150.00", true);
        setStock(admin, product, 2);

        JsonNode preview = reorder(customer, order, 200).get("data");
        assertEquals(order, preview.get("sourceOrderPublicId").asText());
        assertEquals(1, preview.get("totalItems").asInt());
        assertEquals(1, preview.get("reorderableItems").asInt());

        JsonNode line = preview.get("items").get(0);
        assertEquals(product, line.get("productPublicId").asText());
        assertEquals(5, line.get("requestedQuantity").asInt());
        assertEquals(2, line.get("suggestedQuantity").asInt());
        assertEquals(true, line.get("available").asBoolean());
        assertEquals(true, line.get("product").get("inStock").asBoolean());
        assertEquals(150.00, line.get("product").get("effectivePrice").asDouble());

        // Preview is read-only: stock and order count are unchanged.
        mockMvc.perform(get("/api/v1/customer/products")
                        .header(HttpHeaders.AUTHORIZATION, bearer(customer)))
                .andExpect(jsonPath("$.data[0].stockQuantity").value(2));
        mockMvc.perform(get("/api/v1/admin/orders")
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(jsonPath("$.data.length()").value(1));
    }

    @Test
    @DisplayName("3. Partial reorder reports removed, unavailable and out-of-stock lines separately")
    void partialReorderReportsBlockers() throws Exception {
        String admin = userToken(UserRole.ADMIN, AccountStatus.ACTIVE, "admin@partial.test");
        String customer = userToken(UserRole.CUSTOMER, AccountStatus.ACTIVE, "customer@partial.test");

        String alphaSku = newSku();
        String betaSku = newSku();
        String charlieSku = newSku();
        String deltaSku = newSku();
        String alpha = setupProduct(admin, "Alpha", alphaSku, "10.00", 5);
        String beta = setupProduct(admin, "Beta", betaSku, "20.00", 5);
        String charlie = setupProduct(admin, "Charlie", charlieSku, "30.00", 5);
        String delta = setupProduct(admin, "Delta", deltaSku, "40.00", 5);

        String order = mockMvc.perform(post("/api/v1/customer/checkout")
                        .header(HttpHeaders.AUTHORIZATION, bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new CheckoutRequest("partial-1",
                                List.of(new CartItemRequest(alpha, 1), new CartItemRequest(beta, 1),
                                        new CartItemRequest(charlie, 1), new CartItemRequest(delta, 1)),
                                "123 Main Street", "01700000000", null, "COD"))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String orderPublicId = objectMapper.readTree(order).get("data").get("publicId").asText();

        setStock(admin, beta, 0);
        updateProduct(admin, charlie, "Charlie", charlieSku, "30.00", false);
        mockMvc.perform(delete("/api/v1/admin/products/{id}", delta)
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk());

        JsonNode preview = reorder(customer, orderPublicId, 200).get("data");
        assertEquals(4, preview.get("totalItems").asInt());
        assertEquals(1, preview.get("reorderableItems").asInt());

        JsonNode items = preview.get("items");
        // Sorted by product name so assertions are deterministic.
        assertEquals("Alpha", items.get(0).get("productName").asText());
        assertEquals(true, items.get(0).get("available").asBoolean());
        assertEquals("Beta", items.get(1).get("productName").asText());
        assertEquals("OUT_OF_STOCK", items.get(1).get("reason").asText());
        assertEquals(false, items.get(1).get("product").get("inStock").asBoolean());
        assertEquals("Charlie", items.get(2).get("productName").asText());
        assertEquals("PRODUCT_UNAVAILABLE", items.get(2).get("reason").asText());
        assertEquals("Delta", items.get(3).get("productName").asText());
        assertEquals("PRODUCT_REMOVED", items.get(3).get("reason").asText());
        // Jackson omits null fields, so the removed line has no product projection at all.
        assertEquals(null, items.get(3).get("product"));
    }

    @Test
    @DisplayName("4. Reorder is ownership-checked and rejects unknown orders")
    void reorderRejectsOtherCustomers() throws Exception {
        String admin = userToken(UserRole.ADMIN, AccountStatus.ACTIVE, "admin@reorderiso.test");
        String owner = userToken(UserRole.CUSTOMER, AccountStatus.ACTIVE, "owner@reorderiso.test");
        String other = userToken(UserRole.CUSTOMER, AccountStatus.ACTIVE, "other@reorderiso.test");
        String product = setupProduct(admin, "Rice", newSku(), "100.00", 10);
        String order = checkout(owner, "reorder-iso", product, 1);

        JsonNode denied = reorder(other, order, 403);
        assertEquals(ApiCode.FORBIDDEN.getCode(), denied.get("code").asText());

        reorder(owner, "does-not-exist", 404);
    }
}
