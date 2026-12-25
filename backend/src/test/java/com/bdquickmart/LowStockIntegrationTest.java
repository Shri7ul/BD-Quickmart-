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
import com.bdquickmart.modules.inventory.dto.ThresholdUpdateRequest;
import com.bdquickmart.modules.user.AccountStatus;
import com.bdquickmart.modules.user.UserEntity;
import com.bdquickmart.modules.user.UserRole;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

/** Phase 2 M2.3: persisted-threshold low-stock reporting and resolution. */
@DisplayName("Phase 2 low-stock alerts")
class LowStockIntegrationTest extends BaseIntegrationTest {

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

    private String setupProduct(String admin, String name, String sku) throws Exception {
        String response = mockMvc.perform(post("/api/v1/admin/products")
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new ProductRequest(name, null, sku, null,
                                new BigDecimal("100.00"), null, null, true))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("data").get("publicId").asText();
    }

    private void setStock(String admin, String product, int quantity, int threshold) throws Exception {
        mockMvc.perform(put("/api/v1/admin/inventory/{id}/stock", product)
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new StockUpdateRequest(quantity, threshold))))
                .andExpect(status().isOk());
    }

    private JsonNode lowStock(String admin, String search, String status, int expected)
            throws Exception {
        var request = get("/api/v1/admin/inventory/low-stock")
                .header(HttpHeaders.AUTHORIZATION, bearer(admin));
        if (search != null) request.param("search", search);
        if (status != null) request.param("status", status);
        String response = mockMvc.perform(request)
                .andExpect(status().is(expected))
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response);
    }

    @Test
    @DisplayName("1. New products start OUT_OF_STOCK at the default threshold of 5")
    void newProductDefault() throws Exception {
        String admin = userToken(UserRole.ADMIN, AccountStatus.ACTIVE, "admin@low.test");
        String product = setupProduct(admin, "Rice", newSku());

        JsonNode data = lowStock(admin, null, null, 200).get("data");
        assertEquals(1, data.get("totalItems").asInt());
        assertEquals(1, data.get("outOfStockCount").asInt());
        assertEquals(0, data.get("lowCount").asInt());
        JsonNode item = data.get("items").get(0);
        assertEquals(product, item.get("productPublicId").asText());
        assertEquals(0, item.get("quantityOnHand").asInt());
        assertEquals(5, item.get("reorderThreshold").asInt());
        assertEquals("OUT_OF_STOCK", item.get("status").asText());
    }

    @Test
    @DisplayName("2. Inclusive threshold boundary: equal is LOW, above is resolved and sorted first")
    void boundaryAndSorting() throws Exception {
        String admin = userToken(UserRole.ADMIN, AccountStatus.ACTIVE, "admin@low.test");
        String zero = setupProduct(admin, "Zero", newSku());
        String below = setupProduct(admin, "Below", newSku());
        String equal = setupProduct(admin, "Equal", newSku());
        String healthy = setupProduct(admin, "Healthy", newSku());
        setStock(admin, zero, 0, 5);
        setStock(admin, below, 3, 5);
        setStock(admin, equal, 5, 5);
        setStock(admin, healthy, 6, 5);

        JsonNode data = lowStock(admin, null, null, 200).get("data");
        assertEquals(3, data.get("totalItems").asInt()); // above threshold excluded
        assertEquals(2, data.get("lowCount").asInt());
        assertEquals(1, data.get("outOfStockCount").asInt());
        assertEquals(zero, data.get("items").get(0).get("productPublicId").asText());
        assertEquals("OUT_OF_STOCK", data.get("items").get(0).get("status").asText());
        assertEquals(below, data.get("items").get(1).get("productPublicId").asText());
        assertEquals(equal, data.get("items").get(2).get("productPublicId").asText());
        assertEquals("LOW", data.get("items").get(2).get("status").asText());
    }

    @Test
    @DisplayName("3. Threshold updates create and resolve alerts without touching stock or audit")
    void thresholdUpdates() throws Exception {
        String admin = userToken(UserRole.ADMIN, AccountStatus.ACTIVE, "admin@low.test");
        String product = setupProduct(admin, "Oil", newSku());
        setStock(admin, product, 4, 5);
        assertEquals(1, lowStock(admin, null, null, 200).get("data").get("totalItems").asInt());

        mockMvc.perform(put("/api/v1/admin/inventory/{id}/threshold", product)
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new ThresholdUpdateRequest(3))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.quantityOnHand").value(4))
                .andExpect(jsonPath("$.data.reorderThreshold").value(3));
        assertEquals(0, lowStock(admin, null, null, 200).get("data").get("totalItems").asInt());

        mockMvc.perform(put("/api/v1/admin/inventory/{id}/threshold", product)
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new ThresholdUpdateRequest(4))))
                .andExpect(status().isOk());
        JsonNode data = lowStock(admin, null, null, 200).get("data");
        assertEquals(1, data.get("totalItems").asInt());
        assertEquals("LOW", data.get("items").get(0).get("status").asText());
        assertEquals(4, data.get("items").get(0).get("quantityOnHand").asInt());

        // No stock mutation means no new adjustment rows.
        mockMvc.perform(get("/api/v1/admin/inventory/{id}/history", product)
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1)); // the single setStock row
    }

    @Test
    @DisplayName("4. Replenishment above threshold resolves the alert; dashboard count agrees")
    void replenishmentResolves() throws Exception {
        String admin = userToken(UserRole.ADMIN, AccountStatus.ACTIVE, "admin@low.test");
        String product = setupProduct(admin, "Bread", newSku());
        setStock(admin, product, 0, 5);
        assertEquals(1, lowStock(admin, null, null, 200).get("data").get("totalItems").asInt());

        setStock(admin, product, 9, 5);
        JsonNode data = lowStock(admin, null, null, 200).get("data");
        assertEquals(0, data.get("totalItems").asInt());

        String dashboard = mockMvc.perform(get("/api/v1/admin/dashboard/summary")
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertEquals(0, objectMapper.readTree(dashboard).get("data").get("lowStockItems").asInt());
    }

    @Test
    @DisplayName("5. Search by name/SKU and status filter, with invalid status rejected")
    void searchAndFilter() throws Exception {
        String admin = userToken(UserRole.ADMIN, AccountStatus.ACTIVE, "admin@low.test");
        String teaSku = newSku();
        String riceSku = newSku();
        String tea = setupProduct(admin, "Green Tea", teaSku);
        String rice = setupProduct(admin, "Basmati Rice", riceSku);
        setStock(admin, tea, 2, 5);    // LOW
        setStock(admin, rice, 0, 5);   // OUT_OF_STOCK

        assertEquals(1, lowStock(admin, "green", null, 200).get("data").get("totalItems").asInt());
        assertEquals(tea, lowStock(admin, "green", null, 200)
                .get("data").get("items").get(0).get("productPublicId").asText());
        assertEquals(1, lowStock(admin, riceSku.toLowerCase(), null, 200)
                .get("data").get("totalItems").asInt());
        assertEquals(1, lowStock(admin, null, "LOW", 200).get("data").get("totalItems").asInt());
        assertEquals(1, lowStock(admin, null, "OUT_OF_STOCK", 200)
                .get("data").get("totalItems").asInt());
        // Counts remain global while the visible list is filtered.
        JsonNode filtered = lowStock(admin, null, "LOW", 200).get("data");
        assertEquals(1, filtered.get("totalItems").asInt());
        assertEquals(1, filtered.get("outOfStockCount").asInt());
        lowStock(admin, null, "BOGUS", 400);
    }

    @Test
    @DisplayName("6. Soft-deleted products are excluded from the report and dashboard count")
    void softDeletedExcluded() throws Exception {
        String admin = userToken(UserRole.ADMIN, AccountStatus.ACTIVE, "admin@low.test");
        String product = setupProduct(admin, "Old Stock", newSku());
        setStock(admin, product, 1, 5);
        assertEquals(1, lowStock(admin, null, null, 200).get("data").get("totalItems").asInt());

        mockMvc.perform(delete("/api/v1/admin/products/{id}", product)
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk());
        assertEquals(0, lowStock(admin, null, null, 200).get("data").get("totalItems").asInt());

        String dashboard = mockMvc.perform(get("/api/v1/admin/dashboard/summary")
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertEquals(0, objectMapper.readTree(dashboard).get("data").get("lowStockItems").asInt());
    }

    @Test
    @DisplayName("7. Authorization: anonymous and customer cannot read reports or change thresholds")
    void authorization() throws Exception {
        String admin = userToken(UserRole.ADMIN, AccountStatus.ACTIVE, "admin@low.test");
        String customer = userToken(UserRole.CUSTOMER, AccountStatus.ACTIVE, "customer@low.test");
        String product = setupProduct(admin, "Milk", newSku());
        setStock(admin, product, 1, 5);

        mockMvc.perform(get("/api/v1/admin/inventory/low-stock"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/admin/inventory/low-stock")
                        .header(HttpHeaders.AUTHORIZATION, bearer(customer)))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/admin/inventory/{id}/threshold", product)
                        .header(HttpHeaders.AUTHORIZATION, bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new ThresholdUpdateRequest(2))))
                .andExpect(status().isForbidden());
        assertEquals(1, lowStock(admin, null, null, 200).get("data").get("totalItems").asInt());
    }

    @Test
    @DisplayName("8. Negative threshold input is rejected with 400")
    void validation() throws Exception {
        String admin = userToken(UserRole.ADMIN, AccountStatus.ACTIVE, "admin@low.test");
        String product = setupProduct(admin, "Salt", newSku());
        mockMvc.perform(put("/api/v1/admin/inventory/{id}/threshold", product)
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new ThresholdUpdateRequest(-1))))
                .andExpect(status().isBadRequest());
    }
}
