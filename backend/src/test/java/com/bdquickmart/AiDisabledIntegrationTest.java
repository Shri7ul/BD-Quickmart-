package com.bdquickmart;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bdquickmart.modules.ai.AiChatService;
import com.bdquickmart.modules.ai.dto.ChatRequest;
import com.bdquickmart.modules.auth.dto.LoginRequest;
import com.bdquickmart.modules.catalog.CategoryRepository;
import com.bdquickmart.modules.catalog.dto.CategoryRequest;
import com.bdquickmart.modules.catalog.dto.ProductRequest;
import com.bdquickmart.modules.inventory.dto.StockUpdateRequest;
import com.bdquickmart.modules.user.AccountStatus;
import com.bdquickmart.modules.user.UserEntity;
import com.bdquickmart.modules.user.UserRole;
import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MvcResult;

/** AI_ENABLED=false: nothing calls Groq; chat returns a fallback plus normal search results. */
@DisplayName("Chatbot disabled mode")
@TestPropertySource(properties = {
        "app.ai.enabled=false",
        "app.ai.groq-api-key=test-key-not-real"
})
class AiDisabledIntegrationTest extends BaseIntegrationTest {

    private static final String PASSWORD = "password123";
    private static final AtomicInteger CALLS = new AtomicInteger();
    private static final HttpServer SERVER;

    static {
        try {
            SERVER = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            SERVER.createContext("/", exchange -> {
                CALLS.incrementAndGet();
                exchange.sendResponseHeaders(500, -1);
                exchange.close();
            });
            SERVER.setExecutor(Executors.newCachedThreadPool());
            SERVER.start();
        } catch (IOException ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }

    @DynamicPropertySource
    static void groqBaseUrl(DynamicPropertyRegistry registry) {
        registry.add("app.ai.groq-base-url",
                () -> "http://127.0.0.1:" + SERVER.getAddress().getPort() + "/openai/v1");
    }

    @AfterAll
    static void stopServer() {
        SERVER.stop(0);
    }

    @Autowired
    private CategoryRepository categoryRepository;

    @BeforeEach
    void resetCalls() {
        CALLS.set(0);
    }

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

    @Test
    @DisplayName("1. Status reports disabled and chat returns fallback + search results with zero Groq calls")
    void disabledModeNeverCallsGroq() throws Exception {
        String admin = token(UserRole.ADMIN, AccountStatus.ACTIVE, "admin@off.ai.test");
        String customer = token(UserRole.CUSTOMER, AccountStatus.ACTIVE, "customer@off.ai.test");

        mockMvc.perform(post("/api/v1/admin/categories")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CategoryRequest("Grocery", null, null, true))))
                .andExpect(status().isCreated());
        Long categoryId = categoryRepository.findByNameIgnoreCase("Grocery").orElseThrow().getId();
        String productResponse = mockMvc.perform(post("/api/v1/admin/products")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ProductRequest("Rice",
                                "Desc", "OFF-RICE", categoryId, new BigDecimal("60.00"),
                                null, null, true))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String productPublicId = objectMapper.readTree(productResponse)
                .get("data").get("publicId").asText();
        mockMvc.perform(put("/api/v1/admin/inventory/{id}/stock", productPublicId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new StockUpdateRequest(10, 2))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/ai/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(false))
                .andExpect(jsonPath("$.data.provider").value("groq"));

        MvcResult result = mockMvc.perform(post("/api/v1/customer/chat")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + customer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ChatRequest("rice", null))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode data = objectMapper.readTree(result.getResponse().getContentAsString()).get("data");
        assertEquals(AiChatService.FALLBACK_REPLY, data.get("reply").asText());
        assertEquals(1, data.get("products").size());
        assertEquals("Rice", data.get("products").get(0).get("name").asText());
        assertTrue(data.get("suggestedActions").toString().contains("retry"));
        assertEquals(0, CALLS.get());
    }
}
