package com.company.tickets.unit.security;

import com.company.tickets.domain.entity.User;
import com.company.tickets.domain.enums.Role;
import com.company.tickets.infrastructure.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("JwtService — token generation and validation")
class JwtServiceTest {

    private JwtService jwtService;

    private final User user = User.builder()
        .id(1L).tenantId(10L).email("test@acme.com")
        .role(Role.AGENT).name("Test").passwordHash("hash").build();

    @BeforeEach
    void setUp() {
        jwtService = new JwtService();
        ReflectionTestUtils.setField(jwtService, "secret",
            "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970");
        ReflectionTestUtils.setField(jwtService, "accessTokenExpiration", 900000L);
        ReflectionTestUtils.setField(jwtService, "refreshTokenExpiration", 604800000L);
    }

    @Test
    @DisplayName("access token is valid and contains correct claims")
    void accessTokenValid() {
        String token = jwtService.generateAccessToken(user);

        assertThat(jwtService.isTokenValid(token)).isTrue();
        assertThat(jwtService.extractUserId(token)).isEqualTo(1L);
        assertThat(jwtService.extractTenantId(token)).isEqualTo(10L);
        assertThat(jwtService.extractRole(token)).isEqualTo("AGENT");
        assertThat(jwtService.extractTokenType(token)).isEqualTo("access");
    }

    @Test
    @DisplayName("refresh token has different type claim")
    void refreshTokenType() {
        String token = jwtService.generateRefreshToken(user);
        assertThat(jwtService.extractTokenType(token)).isEqualTo("refresh");
    }

    @Test
    @DisplayName("tampered token is invalid")
    void tamperedToken() {
        String token = jwtService.generateAccessToken(user);
        String tampered = token.substring(0, token.length() - 5) + "XXXXX";
        assertThat(jwtService.isTokenValid(tampered)).isFalse();
    }

    @Test
    @DisplayName("expired token is invalid")
    void expiredToken() {
        ReflectionTestUtils.setField(jwtService, "accessTokenExpiration", -1000L);
        String token = jwtService.generateAccessToken(user);
        assertThat(jwtService.isTokenValid(token)).isFalse();
    }
}
