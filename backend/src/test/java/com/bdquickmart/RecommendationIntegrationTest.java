package com.bdquickmart;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bdquickmart.modules.auth.dto.LoginRequest;
import com.bdquickmart.modules.catalog.CategoryRepository;
import com.bdquickmart.modules.catalog.ProductEntity;
import com.bdquickmart.modules.catalog.ProductRepository;
import com.bdquickmart.modules.catalog.dto.CategoryRequest;
import com.bdquickmart.modules.catalog.dto.ProductRequest;
import com.bdquickmart.modules.inventory.dto.StockUpdateRequest;
import com.bdquickmart.modules.order.OrderEntity;
import com.bdquickmart.modules.order.OrderItemEntity;
import com.bdquickmart.modules.order.OrderItemRepository;
import com.bdquickmart.modules.order.OrderRepository;
import com.bdquickmart.modules.order.OrderStatus;
import com.bdquickmart.modules.order.OrderStatusEventEntity;
import com.bdquickmart.modules.order.OrderStatusEventRepository;
import com.bdquickmart.modules.user.AccountStatus;
import com.bdquickmart.modules.user.UserEntity;
import com.bdquickmart.modules.user.UserRepository;
import com.bdquickmart.modules.user.UserRole;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;

/** Step 2 SQL-only recommendations: frequently bought together, buy again, popular. */
@DisplayName("Recommendations (frequently bought together, buy again, popular)")
class RecommendationIntegrationTest extends BaseIntegrationTest {

    private static final String PASSWORD = "password123";

    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private ProductRepository productRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private OrderRepository orderRepository;
    @Autowired
    private OrderItemRepository orderItemRepository;
    @Autowired
    private OrderStatusEventRepository orderStatusEventRepository;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private String createUserToken(UserRole role, AccountStatus status, String email)
            throws Exception {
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

    private String customerToken(String email) throws Exception {
        return createUserToken(UserRole.CUSTOMER, AccountStatus.ACTIVE, email);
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

    private ProductEntity createProduct(String admin, String name, String sku, Long categoryId,
                                        String price, int stock) throws Exception {
        String response = mockMvc.perform(post("/api/v1/admin/products")
                        .header(HttpHeaders.AUTHORIZATION, auth(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new ProductRequest(name, null, "Desc", sku, categoryId,
                                new BigDecimal(price), null, null, true))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String publicId = objectMapper.readTree(response).get("data").get("publicId").asText();
        setStock(admin, publicId, stock);
        return productRepository.findByPublicId(publicId).orElseThrow();
    }

    private void setStock(String admin, String publicId, int stock) throws Exception {
        mockMvc.perform(put("/api/v1/admin/inventory/{id}/stock", publicId)
                        .header(HttpHeaders.AUTHORIZATION, auth(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new StockUpdateRequest(stock, 2))))
                .andExpect(status().isOk());
    }

    private UserEntity userByEmail(String email) {
        return userRepository.findByEmail(email).orElseThrow();
    }

    private OrderEntity order(UserEntity customer, OrderStatus finalStatus, Instant createdAt,
                              Map<ProductEntity, Integer> lines) {
        BigDecimal subtotal = BigDecimal.ZERO;
        for (Map.Entry<ProductEntity, Integer> entry : lines.entrySet()) {
            subtotal = subtotal.add(entry.getKey().effectivePrice()
                    .multiply(BigDecimal.valueOf(entry.getValue())));
        }
        OrderEntity order = new OrderEntity(UUID.randomUUID().toString(),
                "rec-" + UUID.randomUUID(), customer.getId(), "Test address",
                customer.getPhone(), null, subtotal, BigDecimal.ZERO, BigDecimal.ZERO, subtotal);
        Instant step = createdAt;
        if (finalStatus == OrderStatus.DELIVERED) {
            OrderStatus[] path = {
                    OrderStatus.CONFIRMED, OrderStatus.PREPARING, OrderStatus.READY_FOR_PICKUP,
                    OrderStatus.ASSIGNED, OrderStatus.PICKED_UP, OrderStatus.OUT_FOR_DELIVERY,
                    OrderStatus.DELIVERED
            };
            for (OrderStatus status : path) {
                order.transitionTo(status, step, null);
                step = step.plusSeconds(60);
            }
        } else if (finalStatus != OrderStatus.PENDING) {
            order.transitionTo(finalStatus, step, null);
        }
        OrderEntity saved = orderRepository.saveAndFlush(order);
        for (Map.Entry<ProductEntity, Integer> entry : lines.entrySet()) {
            ProductEntity product = entry.getKey();
            int quantity = entry.getValue();
            orderItemRepository.save(new OrderItemEntity(saved.getId(), product.getId(),
                    product.getPublicId(), product.getName(), product.effectivePrice(),
                    quantity, product.effectivePrice().multiply(BigDecimal.valueOf(quantity))));
        }
        orderStatusEventRepository.save(new OrderStatusEventEntity(saved.getId(),
                UUID.randomUUID().toString(), null, finalStatus, "test", createdAt));
        jdbcTemplate.update("UPDATE orders SET created_at = ?, updated_at = ? WHERE id = ?",
                Timestamp.from(createdAt), Timestamp.from(createdAt), saved.getId());
        return saved;
    }

    private static Map<ProductEntity, Integer> lines(Object... productAndQty) {
        Map<ProductEntity, Integer> map = new LinkedHashMap<>();
        for (int i = 0; i < productAndQty.length; i += 2) {
            map.put((ProductEntity) productAndQty[i], (Integer) productAndQty[i + 1]);
        }
        return map;
    }

    // ------------------------------------------------------------------
    // Tests
    // ------------------------------------------------------------------

    @Test
    @DisplayName("1. Frequently bought together ranks co-occurring DELIVERED items and falls back")
    void frequentlyBoughtTogether() throws Exception {
        String admin = createUserToken(UserRole.ADMIN, AccountStatus.ACTIVE, "admin@fbt.test");
        String customer = customerToken("customer@fbt.test");
        Long grocery = createCategory(admin, "Grocery");
        ProductEntity rice = createProduct(admin, "Rice", "FBT-RICE", grocery, "60.00", 20);
        ProductEntity dal = createProduct(admin, "Dal", "FBT-DAL", grocery, "90.00", 20);
        ProductEntity oil = createProduct(admin, "Oil", "FBT-OIL", grocery, "160.00", 20);
        ProductEntity soap = createProduct(admin, "Soap", "FBT-SOAP", grocery, "45.00", 20);

        UserEntity buyer = userByEmail("customer@fbt.test");
        Instant now = clock.instant();
        // Dal co-occurs with Rice in 3 delivered orders, Oil in 1.
        order(buyer, OrderStatus.DELIVERED, now.minus(Duration.ofDays(1)), lines(rice, 1, dal, 1));
        order(buyer, OrderStatus.DELIVERED, now.minus(Duration.ofDays(2)), lines(rice, 1, dal, 2));
        order(buyer, OrderStatus.DELIVERED, now.minus(Duration.ofDays(3)), lines(rice, 1, dal, 1));
        order(buyer, OrderStatus.DELIVERED, now.minus(Duration.ofDays(4)), lines(rice, 1, oil, 1));
        // Not delivered: must not contribute.
        order(buyer, OrderStatus.PENDING, now.minus(Duration.ofDays(1)), lines(rice, 1, soap, 1));
        order(buyer, OrderStatus.CANCELLED, now.minus(Duration.ofDays(1)), lines(rice, 1, soap, 1));

        mockMvc.perform(get("/api/v1/customer/products/{id}/frequently-bought-together",
                        rice.getPublicId())
                        .header(HttpHeaders.AUTHORIZATION, auth(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].name").value("Dal"))
                .andExpect(jsonPath("$.data[1].name").value("Oil"))
                // Never recommends the product itself.
                .andExpect(jsonPath("$.data[*].name").value(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.hasItem("Rice"))));

        // Thin data fallback: Soap has no delivered co-occurrence, so same-category products fill in.
        mockMvc.perform(get("/api/v1/customer/products/{id}/frequently-bought-together",
                        soap.getPublicId())
                        .header(HttpHeaders.AUTHORIZATION, auth(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(3))
                .andExpect(jsonPath("$.data[*].name", org.hamcrest.Matchers.containsInAnyOrder(
                        "Dal", "Oil", "Rice")));

        mockMvc.perform(get("/api/v1/customer/products/{id}/frequently-bought-together",
                        "does-not-exist")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer)))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("2. Buy again is scoped to the JWT customer, most frequent first, delivered only")
    void buyAgainIsolatedPerCustomer() throws Exception {
        String admin = createUserToken(UserRole.ADMIN, AccountStatus.ACTIVE, "admin@again.test");
        String tokenA = customerToken("customer-a@again.test");
        String tokenB = customerToken("customer-b@again.test");
        Long grocery = createCategory(admin, "Grocery");
        ProductEntity rice = createProduct(admin, "Rice", "BA-RICE", grocery, "60.00", 20);
        ProductEntity dal = createProduct(admin, "Dal", "BA-DAL", grocery, "90.00", 20);
        ProductEntity oil = createProduct(admin, "Oil", "BA-OIL", grocery, "160.00", 20);
        ProductEntity soap = createProduct(admin, "Soap", "BA-SOAP", grocery, "45.00", 20);

        UserEntity a = userByEmail("customer-a@again.test");
        UserEntity b = userByEmail("customer-b@again.test");
        Instant now = clock.instant();
        // A: Rice total qty 3, Dal qty 1, Soap only in a pending order.
        order(a, OrderStatus.DELIVERED, now.minus(Duration.ofDays(2)), lines(rice, 1, dal, 1));
        order(a, OrderStatus.DELIVERED, now.minus(Duration.ofDays(1)), lines(rice, 2));
        order(a, OrderStatus.PENDING, now.minus(Duration.ofHours(2)), lines(soap, 5));
        // B: Oil only.
        order(b, OrderStatus.DELIVERED, now.minus(Duration.ofDays(1)), lines(oil, 10));

        mockMvc.perform(get("/api/v1/customer/recommendations/buy-again")
                        .header(HttpHeaders.AUTHORIZATION, auth(tokenA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].name").value("Rice"))
                .andExpect(jsonPath("$.data[1].name").value("Dal"));

        mockMvc.perform(get("/api/v1/customer/recommendations/buy-again")
                        .header(HttpHeaders.AUTHORIZATION, auth(tokenB)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].name").value("Oil"));

        mockMvc.perform(get("/api/v1/customer/recommendations/buy-again"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("3. Popular uses last 30 days of DELIVERED orders and excludes out-of-stock")
    void popularWindowAndExclusions() throws Exception {
        String admin = createUserToken(UserRole.ADMIN, AccountStatus.ACTIVE, "admin@pop.test");
        String customer = customerToken("customer@pop.test");
        Long grocery = createCategory(admin, "Grocery");
        ProductEntity rice = createProduct(admin, "Rice", "POP-RICE", grocery, "60.00", 20);
        ProductEntity dal = createProduct(admin, "Dal", "POP-DAL", grocery, "90.00", 20);
        ProductEntity oil = createProduct(admin, "Oil", "POP-OIL", grocery, "160.00", 20);
        ProductEntity soap = createProduct(admin, "Soap", "POP-SOAP", grocery, "45.00", 20);
        ProductEntity chips = createProduct(admin, "Chips", "POP-CHIPS", grocery, "30.00", 20);

        UserEntity buyer = userByEmail("customer@pop.test");
        Instant now = clock.instant();
        // Within 30 days: Dal qty 8, Rice qty 5.
        order(buyer, OrderStatus.DELIVERED, now.minus(Duration.ofDays(5)), lines(dal, 8));
        order(buyer, OrderStatus.DELIVERED, now.minus(Duration.ofDays(6)), lines(rice, 5));
        // Outside the 30-day window: Oil qty 100 must be ignored.
        order(buyer, OrderStatus.DELIVERED, now.minus(Duration.ofDays(40)), lines(oil, 100));
        // Cancelled order: Soap qty 50 must be ignored.
        order(buyer, OrderStatus.CANCELLED, now.minus(Duration.ofDays(1)), lines(soap, 50));
        // Chips had sales but is now out of stock: excluded.
        order(buyer, OrderStatus.DELIVERED, now.minus(Duration.ofDays(1)), lines(chips, 7));
        setStock(admin, chips.getPublicId(), 0);

        mockMvc.perform(get("/api/v1/customer/products/popular")
                        .header(HttpHeaders.AUTHORIZATION, auth(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].name").value("Dal"))
                .andExpect(jsonPath("$.data[1].name").value("Rice"));

        // Frequently bought together also excludes the out-of-stock product.
        mockMvc.perform(get("/api/v1/customer/products/{id}/frequently-bought-together",
                        rice.getPublicId())
                        .header(HttpHeaders.AUTHORIZATION, auth(customer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].name").value(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.hasItem("Chips"))));
    }
}
