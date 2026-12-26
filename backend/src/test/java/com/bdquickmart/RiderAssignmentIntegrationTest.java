package com.bdquickmart;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bdquickmart.modules.auth.dto.LoginRequest;
import com.bdquickmart.modules.catalog.CategoryRepository;
import com.bdquickmart.modules.catalog.dto.CategoryRequest;
import com.bdquickmart.modules.catalog.dto.ProductRequest;
import com.bdquickmart.modules.inventory.dto.StockUpdateRequest;
import com.bdquickmart.modules.order.dto.AssignRiderRequest;
import com.bdquickmart.modules.order.dto.CartItemRequest;
import com.bdquickmart.modules.order.dto.CheckoutRequest;
import com.bdquickmart.modules.order.dto.StatusUpdateRequest;
import com.bdquickmart.modules.user.AccountStatus;
import com.bdquickmart.modules.user.UserEntity;
import com.bdquickmart.modules.user.UserRole;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

/** Step 2: a rider can only be assigned when approved, active and online. */
@DisplayName("Rider assignment eligibility")
class RiderAssignmentIntegrationTest extends BaseIntegrationTest {

    private static final String PASSWORD = "password123";

    @Autowired
    private CategoryRepository categoryRepository;

    private String token(UserRole role, AccountStatus status, String email) throws Exception {
        String phone = "01" + UUID.randomUUID().toString().replace("-", "").substring(0, 9);
        userRepository.save(new UserEntity(UUID.randomUUID().toString(), email, phone,
                passwordEncoder.encode(PASSWORD), "Test " + role, role, status));
        String body = objectMapper.writeValueAsString(new LoginRequest(email, PASSWORD));
        String response = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode data = objectMapper.readTree(response).get("data");
        return data.get("accessToken").asText() + "|" + data.get("user").get("publicId").asText();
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

    private String confirmedOrder(String admin, String customer) throws Exception {
        if (categoryRepository.findByNameIgnoreCase("Grocery").isEmpty()) {
            mockMvc.perform(post("/api/v1/admin/categories")
                            .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(new CategoryRequest("Grocery", null, null, true))))
                    .andExpect(status().isCreated());
        }
        Long categoryId = categoryRepository.findByNameIgnoreCase("Grocery").orElseThrow().getId();
        String productResponse = mockMvc.perform(post("/api/v1/admin/products")
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new ProductRequest("Rice", "Desc", "RA-" + UUID.randomUUID(),
                                categoryId, new BigDecimal("100.00"), null, null, true))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String product = objectMapper.readTree(productResponse).get("data").get("publicId").asText();
        mockMvc.perform(put("/api/v1/admin/inventory/{id}/stock", product)
                        .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new StockUpdateRequest(10, 2))))
                .andExpect(status().isOk());
        String checkoutResponse = mockMvc.perform(post("/api/v1/customer/checkout")
                        .header(HttpHeaders.AUTHORIZATION, bearer(customer))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new CheckoutRequest("idem-" + UUID.randomUUID(),
                                List.of(new CartItemRequest(product, 1)), "123 Main Street, Dhaka",
                                "01700000000", null, "COD"))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String order = objectMapper.readTree(checkoutResponse).get("data").get("publicId").asText();
        for (String status : new String[]{"CONFIRMED", "PREPARING", "READY_FOR_PICKUP"}) {
            mockMvc.perform(post("/api/v1/admin/orders/{id}/status", order)
                            .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(new StatusUpdateRequest(status, status))))
                    .andExpect(status().isOk());
        }
        return order;
    }

    private void assign(String admin, String order, String riderPublicId, int expectedStatus,
                        String expectedCode) throws Exception {
        var action = mockMvc.perform(post("/api/v1/admin/orders/{id}/assign", order)
                .header(HttpHeaders.AUTHORIZATION, bearer(admin))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(new AssignRiderRequest(riderPublicId))));
        if (expectedStatus == 200) {
            action.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.status").value("ASSIGNED"));
        } else {
            action.andExpect(status().is(expectedStatus))
                    .andExpect(jsonPath("$.code").value(expectedCode));
        }
    }

    @Test
    @DisplayName("1. Offline rider is rejected with 409 BDQM-0413; going online allows assignment")
    void offlineRiderRejectedThenOnlineAllowed() throws Exception {
        String admin = token(UserRole.ADMIN, AccountStatus.ACTIVE, "admin@assign.test");
        String customer = token(UserRole.CUSTOMER, AccountStatus.ACTIVE, "customer@assign.test");
        String rider = token(UserRole.RIDER, AccountStatus.ACTIVE, "rider@assign.test");
        String order = confirmedOrder(admin, customer);

        // Rider has not gone online yet.
        assign(admin, order, publicId(rider), 409, "BDQM-0413");

        mockMvc.perform(post("/api/v1/rider/availability")
                        .header(HttpHeaders.AUTHORIZATION, bearer(rider))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"online\":true}"))
                .andExpect(status().isOk());

        assign(admin, order, publicId(rider), 200, null);
    }

    @Test
    @DisplayName("2. Pending (not approved) rider and non-riders are rejected with 409 BDQM-0414")
    void unapprovedOrNonRiderRejected() throws Exception {
        String admin = token(UserRole.ADMIN, AccountStatus.ACTIVE, "admin@assign2.test");
        String customer = token(UserRole.CUSTOMER, AccountStatus.ACTIVE, "customer@assign2.test");
        String pendingRider = token(UserRole.RIDER, AccountStatus.PENDING, "pending@assign2.test");
        String order1 = confirmedOrder(admin, customer);

        assign(admin, order1, publicId(pendingRider), 409, "BDQM-0414");

        String order2 = confirmedOrder(admin, customer);
        // A customer account can never be assigned as a rider.
        assign(admin, order2, publicId(customer), 409, "BDQM-0414");
    }
}
