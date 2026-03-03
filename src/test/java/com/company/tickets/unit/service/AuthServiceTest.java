package com.company.tickets.unit.service;

import com.company.tickets.application.service.AuthService;
import com.company.tickets.domain.entity.Tenant;
import com.company.tickets.domain.entity.User;
import com.company.tickets.domain.enums.Role;
import com.company.tickets.domain.repository.RefreshTokenRepository;
import com.company.tickets.domain.repository.TenantRepository;
import com.company.tickets.domain.repository.UserRepository;
import com.company.tickets.infrastructure.security.JwtService;
import com.company.tickets.presentation.dto.request.AuthDTOs.LoginRequest;
import com.company.tickets.presentation.dto.response.ResponseDTOs.AuthResponse;
import com.company.tickets.presentation.exception.UnauthorizedException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("AuthService — login")
class AuthServiceTest {

    @Mock UserRepository userRepository;
    @Mock TenantRepository tenantRepository;
    @Mock RefreshTokenRepository refreshTokenRepository;
    @Mock JwtService jwtService;
    @Mock PasswordEncoder passwordEncoder;

    @InjectMocks AuthService authService;

    private final Tenant tenant = Tenant.builder()
        .id(1L).name("Acme").subdomain("acme").active(true).build();

    private final User user = User.builder()
        .id(10L).tenantId(1L).name("Test User").email("user@acme.com")
        .passwordHash("$hashed$").role(Role.CUSTOMER).active(true).firstAccess(false).build();

    @Test
    @DisplayName("valid credentials return tokens")
    void loginSuccess() {
        when(tenantRepository.findBySubdomain("acme")).thenReturn(Optional.of(tenant));
        when(userRepository.findByEmailAndTenantIdAndDeletedFalse("user@acme.com", 1L))
            .thenReturn(Optional.of(user));
        when(passwordEncoder.matches("password", "$hashed$")).thenReturn(true);
        when(jwtService.generateAccessToken(user)).thenReturn("access-token");
        when(jwtService.generateRefreshToken(user)).thenReturn("refresh-token");

        AuthResponse response = authService.login(new LoginRequest("user@acme.com", "password", "acme"));

        assertThat(response.accessToken()).isEqualTo("access-token");
        assertThat(response.refreshToken()).isEqualTo("refresh-token");
        assertThat(response.user().email()).isEqualTo("user@acme.com");
    }

    @Test
    @DisplayName("wrong password throws UnauthorizedException")
    void loginWrongPassword() {
        when(tenantRepository.findBySubdomain("acme")).thenReturn(Optional.of(tenant));
        when(userRepository.findByEmailAndTenantIdAndDeletedFalse("user@acme.com", 1L))
            .thenReturn(Optional.of(user));
        when(passwordEncoder.matches("wrong", "$hashed$")).thenReturn(false);

        assertThatThrownBy(() -> authService.login(new LoginRequest("user@acme.com", "wrong", "acme")))
            .isInstanceOf(UnauthorizedException.class)
            .hasMessageContaining("Invalid credentials");
    }

    @Test
    @DisplayName("unknown subdomain throws UnauthorizedException")
    void loginUnknownTenant() {
        when(tenantRepository.findBySubdomain("unknown")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(new LoginRequest("user@acme.com", "pass", "unknown")))
            .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    @DisplayName("inactive user cannot login")
    void loginInactiveUser() {
        User inactiveUser = User.builder()
            .id(11L).tenantId(1L).email("inactive@acme.com")
            .passwordHash("$hashed$").role(Role.CUSTOMER).active(false).build();

        when(tenantRepository.findBySubdomain("acme")).thenReturn(Optional.of(tenant));
        when(userRepository.findByEmailAndTenantIdAndDeletedFalse("inactive@acme.com", 1L))
            .thenReturn(Optional.of(inactiveUser));

        assertThatThrownBy(() -> authService.login(new LoginRequest("inactive@acme.com", "pass", "acme")))
            .isInstanceOf(UnauthorizedException.class)
            .hasMessageContaining("inactive");
    }
}
