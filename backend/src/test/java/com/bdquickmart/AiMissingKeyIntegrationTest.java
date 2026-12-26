package com.bdquickmart;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bdquickmart.modules.ai.AiChatService;
import com.bdquickmart.modules.ai.dto.ChatRequest;
import com.bdquickmart.modules.auth.dto.LoginRequest;
import com.bdquickmart.modules.user.AccountStatus;
import com.bdquickmart.modules.user.UserEntity;
import com.bdquickmart.modules.user.UserRole;
import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MvcResult;

/** AI_ENABLED=true but GROQ_API_KEY missing: still treated as disabled, zero Groq calls. */
@DisplayName("Chatbot missing key mode")
@TestPropertySource(properties = {
        "app.ai.enabled=true",
        "app.ai.groq-api-key="
})
class AiMissingKeyIntegrationTest extends BaseIntegrationTest {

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

    @BeforeEach
    void resetCalls() {
        CALLS.set(0);
    }

    @Test
    @DisplayName("1. Missing key disables AI even when AI_ENABLED=true")
    void missingKeyDisablesAi() throws Exception {
        String email = "customer@nokey.ai.test";
        String phone = "01" + UUID.randomUUID().toString().replace("-", "").substring(0, 9);
        userRepository.save(new UserEntity(UUID.randomUUID().toString(), email, phone,
                passwordEncoder.encode(PASSWORD), "Test Customer", UserRole.CUSTOMER,
                AccountStatus.ACTIVE));
        String body = objectMapper.writeValueAsString(new LoginRequest(email, PASSWORD));
        String response = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String token = objectMapper.readTree(response).get("data").get("accessToken").asText();

        mockMvc.perform(get("/api/v1/ai/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(false))
                .andExpect(jsonPath("$.data.provider").value("groq"));

        MvcResult result = mockMvc.perform(post("/api/v1/customer/chat")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ChatRequest("hello", null))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode data = objectMapper.readTree(result.getResponse().getContentAsString()).get("data");
        assertEquals(AiChatService.FALLBACK_REPLY, data.get("reply").asText());
        assertTrue(data.get("suggestedActions").toString().contains("retry"));
        assertEquals(0, CALLS.get());
    }
}
