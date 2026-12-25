package com.bdquickmart;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bdquickmart.modules.auth.dto.LoginRequest;
import com.bdquickmart.modules.catalog.CategoryRepository;
import com.bdquickmart.modules.catalog.dto.CategoryRequest;
import com.bdquickmart.modules.catalog.dto.ProductRequest;
import com.bdquickmart.modules.user.AccountStatus;
import com.bdquickmart.modules.user.UserEntity;
import com.bdquickmart.modules.user.UserRole;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

/** Step 1 stabilization: catalog search/category filters and category active flag. */
@DisplayName("Catalog search, category and active filters")
class CatalogFilterIntegrationTest extends BaseIntegrationTest {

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
        return data.get("accessToken").asText();
    }

    private String auth(String token) {
        return "Bearer " + token;
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    private String createCategory(String adminToken, String name, boolean active) throws Exception {
        String response = mockMvc.perform(post("/api/v1/admin/categories")
                        .header(HttpHeaders.AUTHORIZATION, auth(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new CategoryRequest(name, "Test category", null, active))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("data").get("publicId").asText();
    }

    private Long categoryId(String name) {
        return categoryRepository.findByNameIgnoreCase(name).orElseThrow().getId();
    }

    private String createProduct(String adminToken, Long categoryId, String name, String sku)
            throws Exception {
        String response = mockMvc.perform(post("/api/v1/admin/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new ProductRequest(name, "Desc", sku, categoryId,
                                new BigDecimal("50.00"), null, null, true))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("data").get("publicId").asText();
    }

    @Test
    @DisplayName("1. search and categoryId both apply when supplied together")
    void searchAndCategoryCombine() throws Exception {
        String admin = token(UserRole.ADMIN, AccountStatus.ACTIVE, "admin@filter.test");
        String customer = token(UserRole.CUSTOMER, AccountStatus.ACTIVE, "customer@filter.test");
        createCategory(admin, "Fruits", true);
        createCategory(admin, "Vegetables", true);
        Long fruitsId = categoryId("Fruits");
        Long vegetablesId = categoryId("Vegetables");
        createProduct(admin, fruitsId, "Mango", "MANGO-1");
        createProduct(admin, vegetablesId, "Mango Juice", "MANGO-JUICE-1");

        mockMvc.perform(get("/api/v1/customer/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer))
                        .param("search", "Mango"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2));

        mockMvc.perform(get("/api/v1/customer/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer))
                        .param("categoryId", fruitsId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].name").value("Mango"));

        // Regression: previously the categoryId was ignored whenever search was present.
        mockMvc.perform(get("/api/v1/customer/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer))
                        .param("search", "Mango")
                        .param("categoryId", fruitsId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].name").value("Mango"));

        mockMvc.perform(get("/api/v1/customer/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer))
                        .param("search", "Juice")
                        .param("categoryId", fruitsId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
    }

    @Test
    @DisplayName("2. activeOnly filters is_active and soft-deleted categories stay hidden")
    void activeFlagAndSoftDelete() throws Exception {
        String admin = token(UserRole.ADMIN, AccountStatus.ACTIVE, "admin@cat.test");
        String customer = token(UserRole.CUSTOMER, AccountStatus.ACTIVE, "customer@cat.test");
        createCategory(admin, "Active", true);
        createCategory(admin, "Inactive", false);
        String deleted = createCategory(admin, "Deleted", true);

        mockMvc.perform(delete("/api/v1/admin/categories/{id}", deleted)
                        .header(HttpHeaders.AUTHORIZATION, auth(admin)))
                .andExpect(status().isOk());

        // Customer endpoint uses activeOnly=true: only active, non-deleted rows.
        mockMvc.perform(get("/api/v1/customer/categories")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].name").value("Active"));

        // Admin activeOnly=true behaves the same way.
        mockMvc.perform(get("/api/v1/admin/categories")
                        .header(HttpHeaders.AUTHORIZATION, auth(admin))
                        .param("activeOnly", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].name").value("Active"));

        // Admin default (activeOnly=false) includes inactive categories but not soft-deleted.
        mockMvc.perform(get("/api/v1/admin/categories")
                        .header(HttpHeaders.AUTHORIZATION, auth(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].name").value("Active"))
                .andExpect(jsonPath("$.data[1].name").value("Inactive"));
    }
}
