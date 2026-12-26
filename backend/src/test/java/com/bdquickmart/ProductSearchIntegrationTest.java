package com.bdquickmart;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bdquickmart.modules.auth.dto.LoginRequest;
import com.bdquickmart.modules.catalog.CategoryRepository;
import com.bdquickmart.modules.catalog.ProductKeywordEntity;
import com.bdquickmart.modules.catalog.ProductKeywordRepository;
import com.bdquickmart.modules.catalog.ProductRepository;
import com.bdquickmart.modules.catalog.SearchSynonymEntity;
import com.bdquickmart.modules.catalog.SearchSynonymRepository;
import com.bdquickmart.modules.catalog.dto.CategoryRequest;
import com.bdquickmart.modules.catalog.dto.ProductRequest;
import com.bdquickmart.modules.inventory.dto.StockUpdateRequest;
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

/** Step 2 smart search: typo tolerance, Bangla/Banglish, filters, sort, paging, suggest. */
@DisplayName("Product search, filters, sorting and suggestions")
class ProductSearchIntegrationTest extends BaseIntegrationTest {

    private static final String PASSWORD = "password123";

    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private ProductRepository productRepository;
    @Autowired
    private ProductKeywordRepository productKeywordRepository;
    @Autowired
    private SearchSynonymRepository searchSynonymRepository;

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private String token(UserRole role, AccountStatus status, String email) throws Exception {
        String phone = "01" + UUID.randomUUID().toString().replace("-", "").substring(0, 9);
        userRepository.save(new UserEntity(UUID.randomUUID().toString(), email, phone,
                passwordEncoder.encode(PASSWORD), "Test " + role, role, status));
        String body = objectMapper.writeValueAsString(new LoginRequest(email, PASSWORD));
        String response = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("data").get("accessToken").asText();
    }

    private String auth(String token) {
        return "Bearer " + token;
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    private Long createCategory(String admin, String name) throws Exception {
        mockMvc.perform(post("/api/v1/admin/categories")
                        .header(HttpHeaders.AUTHORIZATION, auth(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new CategoryRequest(name, null, null, true))))
                .andExpect(status().isCreated());
        return categoryRepository.findByNameIgnoreCase(name).orElseThrow().getId();
    }

    private String createProduct(String admin, String name, String nameBn, String sku,
                                 Long categoryId, String price, boolean available, int stock)
            throws Exception {
        String response = mockMvc.perform(post("/api/v1/admin/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new ProductRequest(name, nameBn, "Desc", sku, categoryId,
                                new BigDecimal(price), null, null, available))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String publicId = objectMapper.readTree(response).get("data").get("publicId").asText();
        mockMvc.perform(put("/api/v1/admin/inventory/{id}/stock", publicId)
                        .header(HttpHeaders.AUTHORIZATION, auth(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new StockUpdateRequest(stock, 2))))
                .andExpect(status().isOk());
        return publicId;
    }

    private void addKeyword(String productPublicId, String keyword) {
        Long productId = productRepository.findByPublicId(productPublicId).orElseThrow().getId();
        productKeywordRepository.save(new ProductKeywordEntity(productId, keyword));
    }

    private void addSynonym(String term, String mapped, String language) {
        searchSynonymRepository.save(new SearchSynonymEntity(term, mapped, language));
    }

    // ------------------------------------------------------------------
    // Tests
    // ------------------------------------------------------------------

    @Test
    @DisplayName("1. Typo-tolerant search finds a close product name")
    void typoTolerantSearch() throws Exception {
        String admin = token(UserRole.ADMIN, AccountStatus.ACTIVE, "admin@search.test");
        String customer = token(UserRole.CUSTOMER, AccountStatus.ACTIVE, "customer@search.test");
        Long grocery = createCategory(admin, "Grocery");
        createProduct(admin, "Rice", null, "RICE-1", grocery, "60.00", true, 10);
        createProduct(admin, "Bread", null, "BREAD-1", grocery, "40.00", true, 10);

        mockMvc.perform(get("/api/v1/customer/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer))
                        .param("q", "ricw"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].name").value("Rice"));

        // Exact and prefix queries still work.
        mockMvc.perform(get("/api/v1/customer/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer))
                        .param("q", "bre"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].name").value("Bread"));
    }

    @Test
    @DisplayName("2. Bangla names, Banglish synonyms and product keywords all match")
    void banglaAndBanglishSearch() throws Exception {
        String admin = token(UserRole.ADMIN, AccountStatus.ACTIVE, "admin@bangla.test");
        String customer = token(UserRole.CUSTOMER, AccountStatus.ACTIVE, "customer@bangla.test");
        Long grocery = createCategory(admin, "Grocery");
        String rice = createProduct(admin, "Miniket Rice", "মিনিকেট চাল", "RICE-BN", grocery,
                "75.00", true, 20);
        String egg = createProduct(admin, "Farm Egg", "ফার্ম ডিম", "EGG-BN", grocery,
                "12.00", true, 30);
        String oil = createProduct(admin, "Soybean Oil", null, "OIL-1", grocery,
                "165.00", true, 15);
        String flour = createProduct(admin, "Wheat Flour", null, "FLOUR-1", grocery,
                "65.00", true, 10);
        addKeyword(oil, "tel");
        addKeyword(flour, "atta");
        addSynonym("chal", "rice", "banglish");
        addSynonym("dim", "egg", "banglish");
        addSynonym("tel", "oil", "banglish");
        addSynonym("চাল", "rice", "bn");

        // Banglish synonym (English-named product).
        mockMvc.perform(get("/api/v1/customer/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer))
                        .param("q", "chal"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].publicId", hasItem(rice)));

        // Bangla query matches both the synonym table and the name_bn column.
        mockMvc.perform(get("/api/v1/customer/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer))
                        .param("q", "চাল"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].publicId", hasItem(rice)));

        // Bangla name_bn direct match.
        mockMvc.perform(get("/api/v1/customer/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer))
                        .param("q", "ডিম"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].publicId", hasItem(egg)));

        // Banglish synonym for another product.
        mockMvc.perform(get("/api/v1/customer/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer))
                        .param("q", "dim"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].publicId", hasItem(egg)));

        // Keyword table (tel -> Soybean Oil, atta -> Wheat Flour).
        mockMvc.perform(get("/api/v1/customer/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer))
                        .param("q", "tel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].publicId", hasItem(oil)));
        mockMvc.perform(get("/api/v1/customer/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer))
                        .param("q", "atta"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].publicId", hasItem(flour)));

        // nameBn round-trips through the API.
        mockMvc.perform(get("/api/v1/customer/products/{id}", rice)
                        .header(HttpHeaders.AUTHORIZATION, auth(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nameBn").value("মিনিকেট চাল"));
    }

    @Test
    @DisplayName("3. Sort order is server-side and only whitelisted values are accepted")
    void sortOrderAndWhitelist() throws Exception {
        String admin = token(UserRole.ADMIN, AccountStatus.ACTIVE, "admin@sort.test");
        String customer = token(UserRole.CUSTOMER, AccountStatus.ACTIVE, "customer@sort.test");
        Long grocery = createCategory(admin, "Grocery");
        createProduct(admin, "Alpha", null, "A-1", grocery, "50.00", true, 5);
        clock.advance(java.time.Duration.ofSeconds(60));
        createProduct(admin, "Beta", null, "B-1", grocery, "20.00", true, 5);
        clock.advance(java.time.Duration.ofSeconds(60));
        createProduct(admin, "Gamma", null, "G-1", grocery, "30.00", true, 5);

        mockMvc.perform(get("/api/v1/customer/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer))
                        .param("sort", "price_asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].name").value("Beta"))
                .andExpect(jsonPath("$.data[1].name").value("Gamma"))
                .andExpect(jsonPath("$.data[2].name").value("Alpha"));

        mockMvc.perform(get("/api/v1/customer/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer))
                        .param("sort", "price_desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].name").value("Alpha"))
                .andExpect(jsonPath("$.data[1].name").value("Gamma"))
                .andExpect(jsonPath("$.data[2].name").value("Beta"));

        mockMvc.perform(get("/api/v1/customer/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer))
                        .param("sort", "name_asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].name").value("Alpha"))
                .andExpect(jsonPath("$.data[1].name").value("Beta"))
                .andExpect(jsonPath("$.data[2].name").value("Gamma"));

        mockMvc.perform(get("/api/v1/customer/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer))
                        .param("sort", "newest"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].name").value("Gamma"))
                .andExpect(jsonPath("$.data[1].name").value("Beta"))
                .andExpect(jsonPath("$.data[2].name").value("Alpha"));

        // Unknown sort and SQL-injection attempts are rejected with 400 and change nothing.
        mockMvc.perform(get("/api/v1/customer/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer))
                        .param("sort", "cheapest"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BDQM-0400"));

        mockMvc.perform(get("/api/v1/customer/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer))
                        .param("sort", "price_asc; DROP TABLE products"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BDQM-0400"));

        mockMvc.perform(get("/api/v1/customer/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer))
                        .param("q", "' OR 1=1 --"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));

        // Table is intact and default sort is name_asc when there is no query.
        mockMvc.perform(get("/api/v1/customer/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(3))
                .andExpect(jsonPath("$.data[0].name").value("Alpha"));
    }

    @Test
    @DisplayName("4. Filter combinations work for customers and admins")
    void filtersCombine() throws Exception {
        String admin = token(UserRole.ADMIN, AccountStatus.ACTIVE, "admin@filter2.test");
        String customer = token(UserRole.CUSTOMER, AccountStatus.ACTIVE, "customer@filter2.test");
        Long grocery = createCategory(admin, "Grocery");
        Long snacks = createCategory(admin, "Snacks");
        createProduct(admin, "Rice", null, "F-RICE", grocery, "100.00", true, 10);
        createProduct(admin, "Dal", null, "F-DAL", grocery, "60.00", true, 0);
        createProduct(admin, "Chips", null, "F-CHIPS", snacks, "40.00", false, 5);
        createProduct(admin, "Nuts", null, "F-NUTS", snacks, "120.00", true, 3);

        // Customer catalog never returns unavailable products: Rice, Dal, Nuts.
        mockMvc.perform(get("/api/v1/customer/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(3))
                .andExpect(jsonPath("$.data[*].name", not(hasItem("Chips"))));

        mockMvc.perform(get("/api/v1/customer/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer))
                        .param("inStock", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].name", containsInAnyOrder("Rice", "Nuts")));

        mockMvc.perform(get("/api/v1/customer/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer))
                        .param("categoryId", grocery.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].name", containsInAnyOrder("Rice", "Dal")));

        mockMvc.perform(get("/api/v1/customer/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer))
                        .param("categoryId", grocery.toString())
                        .param("inStock", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].name").value("Rice"));

        mockMvc.perform(get("/api/v1/customer/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer))
                        .param("minPrice", "50")
                        .param("maxPrice", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].name", containsInAnyOrder("Rice", "Dal")));

        mockMvc.perform(get("/api/v1/customer/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer))
                        .param("minPrice", "110"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].name").value("Nuts"));

        // Invalid filter values are 400, never 500.
        mockMvc.perform(get("/api/v1/customer/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer))
                        .param("minPrice", "100")
                        .param("maxPrice", "50"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BDQM-0400"));
        mockMvc.perform(get("/api/v1/customer/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer))
                        .param("minPrice", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BDQM-0400"));
        mockMvc.perform(get("/api/v1/customer/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer))
                        .param("minPrice", "-1"))
                .andExpect(status().isBadRequest());

        // Admin list: default includes unavailable; availableOnly / inStock / sort work.
        mockMvc.perform(get("/api/v1/admin/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(4));

        mockMvc.perform(get("/api/v1/admin/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(admin))
                        .param("availableOnly", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(3));

        mockMvc.perform(get("/api/v1/admin/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(admin))
                        .param("sort", "price_desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].name").value("Nuts"))
                .andExpect(jsonPath("$.data[3].name").value("Chips"));

        mockMvc.perform(get("/api/v1/admin/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(admin))
                        .param("inStock", "false"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].name").value("Dal"));
    }

    @Test
    @DisplayName("5. Pagination is bounded and suggestions are capped at 8")
    void paginationAndSuggestions() throws Exception {
        String admin = token(UserRole.ADMIN, AccountStatus.ACTIVE, "admin@page.test");
        String customer = token(UserRole.CUSTOMER, AccountStatus.ACTIVE, "customer@page.test");
        Long grocery = createCategory(admin, "Grocery");
        for (int i = 1; i <= 12; i++) {
            createProduct(admin, "Rice " + (char) ('A' + i - 1), null, "P-RICE-" + i, grocery,
                    String.valueOf(i * 10) + ".00", true, 5);
        }

        mockMvc.perform(get("/api/v1/customer/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer))
                        .param("size", "5")
                        .param("page", "0"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(5));
        mockMvc.perform(get("/api/v1/customer/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer))
                        .param("size", "5")
                        .param("page", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2));

        mockMvc.perform(get("/api/v1/customer/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer))
                        .param("size", "101"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/customer/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer))
                        .param("page", "-1"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/v1/customer/products/suggest")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer))
                        .param("q", "rice"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(8));

        mockMvc.perform(get("/api/v1/customer/products/suggest")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer))
                        .param("q", ""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
    }

    @Test
    @DisplayName("6. Legacy search param still works and q takes precedence")
    void legacySearchParam() throws Exception {
        String admin = token(UserRole.ADMIN, AccountStatus.ACTIVE, "admin@legacy.test");
        String customer = token(UserRole.CUSTOMER, AccountStatus.ACTIVE, "customer@legacy.test");
        Long grocery = createCategory(admin, "Grocery");
        createProduct(admin, "Rice", null, "L-RICE", grocery, "60.00", true, 5);
        createProduct(admin, "Dal", null, "L-DAL", grocery, "90.00", true, 5);

        mockMvc.perform(get("/api/v1/customer/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer))
                        .param("search", "Rice"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].name").value("Rice"));

        mockMvc.perform(get("/api/v1/customer/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer))
                        .param("search", "Rice")
                        .param("q", "Dal"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].name").value("Dal"));
    }
}
