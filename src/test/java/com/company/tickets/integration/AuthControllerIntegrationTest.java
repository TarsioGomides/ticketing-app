package com.company.tickets.integration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@DisplayName("AuthController — integration tests")
class AuthControllerIntegrationTest extends BaseIntegrationTest {

    @Test
    @DisplayName("valid login returns 200 with tokens")
    void loginSuccess() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "email", "admin@test.com",
                    "password", "Admin@123",
                    "subdomain", "testcorp"
                ))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.accessToken", notNullValue()))
            .andExpect(jsonPath("$.refreshToken", notNullValue()))
            .andExpect(jsonPath("$.user.email", is("admin@test.com")))
            .andExpect(jsonPath("$.user.role", is("ADMIN")));
    }

    @Test
    @DisplayName("wrong password returns 401")
    void loginWrongPassword() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "email", "admin@test.com",
                    "password", "WrongPassword",
                    "subdomain", "testcorp"
                ))))
            .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("unknown subdomain returns 401")
    void loginUnknownSubdomain() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "email", "admin@test.com",
                    "password", "Admin@123",
                    "subdomain", "nonexistent"
                ))))
            .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("missing required fields returns 400")
    void loginMissingFields() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message", containsString("Validation")));
    }

    @Test
    @DisplayName("expired token refresh returns 401 for revoked token")
    void refreshInvalidToken() throws Exception {
        mockMvc.perform(post("/api/v1/auth/refresh-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                    "refreshToken", "invalid.token.here"
                ))))
            .andExpect(status().isUnauthorized());
    }
}
