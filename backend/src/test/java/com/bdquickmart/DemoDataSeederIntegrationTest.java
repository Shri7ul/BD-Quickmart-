package com.bdquickmart;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bdquickmart.modules.auth.dto.LoginRequest;
import com.bdquickmart.modules.catalog.CategoryRepository;
import com.bdquickmart.modules.catalog.dto.CategoryRequest;
import com.bdquickmart.modules.catalog.dto.ProductRequest;
import com.bdquickmart.modules.demo.DemoDataSeeder;
import com.bdquickmart.modules.demo.DemoDataSeeder.DemoSeedReport;
import com.bdquickmart.modules.inventory.dto.StockUpdateRequest;
import com.bdquickmart.modules.order.OrderEntity;
import com.bdquickmart.modules.order.OrderRepository;
import com.bdquickmart.modules.user.AccountStatus;
import com.bdquickmart.modules.user.UserEntity;
import com.bdquickmart.modules.user.UserRepository;
import com.bdquickmart.modules.user.UserRole;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

/** Step 2 demo seeder: dry-run, idempotency, and cleanup that removes ONLY demo rows. */
@DisplayName("Demo data seeder and cleanup")
class DemoDataSeederIntegrationTest extends BaseIntegrationTest {

    private static final String PASSWORD = "password123";

    @Autowired
    private DemoDataSeeder seeder;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private OrderRepository orderRepository;
    @Autowired
    private UserRepository userRepository;

    private String adminToken() throws Exception {
        String email = "admin@demo.test";
        String phone = "01" + UUID.randomUUID().toString().replace("-", "").substring(0, 9);
        userRepository.save(new UserEntity(UUID.randomUUID().toString(), email, phone,
                passwordEncoder.encode(PASSWORD), "Admin", UserRole.ADMIN, AccountStatus.ACTIVE));
        String body = objectMapper.writeValueAsString(new LoginRequest(email, PASSWORD));
        String response = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("data").get("accessToken").asText();
    }

    private void setupProducts(String admin) throws Exception {
        mockMvc.perform(post("/api/v1/admin/categories")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CategoryRequest("Grocery", null, null, true))))
                .andExpect(status().isCreated());
        Long categoryId = categoryRepository.findByNameIgnoreCase("Grocery").orElseThrow().getId();
        String[] names = {"Rice", "Dal", "Oil", "Soap", "Milk"};
        for (int i = 0; i < names.length; i++) {
            String response = mockMvc.perform(post("/api/v1/admin/products")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new ProductRequest(names[i],
                                    "Desc", "DEMO-P-" + i, categoryId,
                                    new BigDecimal((i + 1) * 30 + ".00"), null, null, true))))
                    .andExpect(status().isCreated())
                    .andReturn().getResponse().getContentAsString();
            String publicId = objectMapper.readTree(response).get("data").get("publicId").asText();
            mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                            .put("/api/v1/admin/inventory/{id}/stock", publicId)
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(
                                    new StockUpdateRequest(50, 5))))
                    .andExpect(status().isOk());
        }
    }

    private UserEntity realCustomer(String email) {
        return userRepository.save(new UserEntity(UUID.randomUUID().toString(), email,
                "01" + UUID.randomUUID().toString().replace("-", "").substring(0, 9),
                passwordEncoder.encode(PASSWORD), "Real Customer", UserRole.CUSTOMER,
                AccountStatus.ACTIVE));
    }

    private OrderEntity realOrder(UserEntity customer, String key) {
        return orderRepository.save(new OrderEntity(UUID.randomUUID().toString(), key,
                customer.getId(), "Real address", customer.getPhone(), null,
                new BigDecimal("100.00"), BigDecimal.ZERO, new BigDecimal("40.00"),
                new BigDecimal("140.00")));
    }

    @Test
    @DisplayName("1. Dry-run reports what would be created and writes nothing")
    void dryRunWritesNothing() throws Exception {
        String admin = adminToken();
        setupProducts(admin);
        long usersBefore = userRepository.count();
        long ordersBefore = orderRepository.count();

        DemoSeedReport report = seeder.seed(true);

        assertTrue(report.dryRun());
        assertEquals("seed-dry-run", report.action());
        assertEquals(3, report.demoUsers());
        assertEquals(10, report.demoOrders());
        assertTrue(report.demoOrderItems() >= 10);
        assertEquals(usersBefore, userRepository.count());
        assertEquals(ordersBefore, orderRepository.count());
    }

    @Test
    @DisplayName("2. Seed is idempotent and cleanup deletes only demo users/orders")
    void seedAndCleanupAreScoped() throws Exception {
        String admin = adminToken();
        setupProducts(admin);
        UserEntity real = realCustomer("real@example.test");
        realOrder(real, "real-order-1");

        DemoSeedReport first = seeder.seed(false);
        assertEquals("seed", first.action());
        assertEquals(3, first.demoUsers());
        assertEquals(10, first.demoOrders());
        long totalOrders = orderRepository.count();
        assertEquals(11, totalOrders);
        assertEquals(1, orderRepository.findByIdempotencyKeyStartingWith("demo-seed-").stream()
                .filter(o -> o.getIdempotencyKey().equals("demo-seed-1")).count());
        assertTrue(userRepository.findAllByEmailStartingWith("demo-customer-").size() == 3);
        assertTrue(orderRepository.findByIdempotencyKeyStartingWith("demo-seed-").stream()
                .allMatch(o -> o.getStatus().name().equals("DELIVERED")));

        // Second run creates nothing new.
        DemoSeedReport second = seeder.seed(false);
        assertEquals(0, second.demoOrders());
        assertEquals(0, second.demoUsers());
        assertEquals(totalOrders, orderRepository.count());

        // Cleanup dry-run changes nothing.
        DemoSeedReport cleanupPreview = seeder.cleanup(true);
        assertEquals("cleanup-dry-run", cleanupPreview.action());
        assertEquals(10, cleanupPreview.demoOrders());
        assertEquals(3, cleanupPreview.demoUsers());
        assertEquals(totalOrders, orderRepository.count());

        DemoSeedReport cleanup = seeder.cleanup(false);
        assertEquals("cleanup", cleanup.action());
        assertEquals(10, cleanup.demoOrders());
        assertEquals(3, cleanup.demoUsers());
        // Real user and real order survive untouched.
        assertEquals(1, orderRepository.count());
        assertTrue(orderRepository.findByIdempotencyKey("real-order-1").isPresent());
        assertTrue(userRepository.findByEmail("real@example.test").isPresent());
        assertFalse(userRepository.existsByEmail("demo-customer-1@example.test"));
        assertFalse(userRepository.existsByEmail("demo-customer-2@example.test"));
        assertFalse(userRepository.existsByEmail("demo-customer-3@example.test"));
        assertTrue(orderRepository.findByIdempotencyKeyStartingWith("demo-seed-").isEmpty());

        // Cleanup again is a no-op.
        DemoSeedReport again = seeder.cleanup(false);
        assertEquals(0, again.demoOrders());
        assertEquals(0, again.demoUsers());
    }

    @Test
    @DisplayName("3. Demo users cannot log in")
    void demoUsersCannotLogIn() throws Exception {
        String admin = adminToken();
        setupProducts(admin);
        seeder.seed(false);
        String body = objectMapper.writeValueAsString(
                new LoginRequest("demo-customer-1@example.test", "password123"));
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
    }
}
