package com.bdquickmart;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bdquickmart.modules.auth.dto.LoginRequest;
import com.bdquickmart.modules.user.AccountStatus;
import com.bdquickmart.modules.user.UserEntity;
import com.bdquickmart.modules.user.UserRole;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

/** Step 1 stabilization: rider app can restore its online state from the server. */
@DisplayName("Rider availability read endpoint")
class RiderAvailabilityIntegrationTest extends BaseIntegrationTest {

    private static final String PASSWORD = "password123";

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

    @Test
    @DisplayName("1. GET availability reflects the persisted server state")
    void availabilityRoundTrip() throws Exception {
        String rider = token(UserRole.RIDER, AccountStatus.ACTIVE, "rider@availability.test");

        mockMvc.perform(get("/api/v1/rider/availability")
                        .header(HttpHeaders.AUTHORIZATION, auth(rider)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.online").value(false));

        mockMvc.perform(post("/api/v1/rider/availability")
                        .header(HttpHeaders.AUTHORIZATION, auth(rider))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"online\":true}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/rider/availability")
                        .header(HttpHeaders.AUTHORIZATION, auth(rider)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.online").value(true));

        mockMvc.perform(post("/api/v1/rider/availability")
                        .header(HttpHeaders.AUTHORIZATION, auth(rider))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"online\":false}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/rider/availability")
                        .header(HttpHeaders.AUTHORIZATION, auth(rider)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.online").value(false));
    }

    @Test
    @DisplayName("2. Pending riders cannot read availability")
    void pendingRiderForbidden() throws Exception {
        String rider = token(UserRole.RIDER, AccountStatus.PENDING, "pending@availability.test");

        mockMvc.perform(get("/api/v1/rider/availability")
                        .header(HttpHeaders.AUTHORIZATION, auth(rider)))
                .andExpect(status().isForbidden());
    }
}
