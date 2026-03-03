package com.company.tickets.application.service;

import com.company.tickets.domain.entity.RefreshToken;
import com.company.tickets.domain.entity.Tenant;
import com.company.tickets.domain.entity.User;
import com.company.tickets.domain.repository.RefreshTokenRepository;
import com.company.tickets.domain.repository.TenantRepository;
import com.company.tickets.domain.repository.UserRepository;
import com.company.tickets.infrastructure.security.JwtService;
import com.company.tickets.presentation.dto.request.AuthDTOs.*;
import com.company.tickets.presentation.dto.response.ResponseDTOs.*;
import com.company.tickets.presentation.exception.BusinessException;
import com.company.tickets.presentation.exception.ResourceNotFoundException;
import com.company.tickets.presentation.exception.UnauthorizedException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class AuthService {

    private final UserRepository userRepository;
    private final TenantRepository tenantRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final JwtService jwtService;
    private final PasswordEncoder passwordEncoder;

    public AuthResponse login(LoginRequest request) {
        log.debug("Login attempt: email={}, subdomain={}", request.email(), request.subdomain());

        Tenant tenant = tenantRepository.findBySubdomain(request.subdomain())
                .filter(t -> { log.debug("Tenant found: id={}, active={}", t.getId(), t.isActive()); return t.isActive(); })
                .orElseThrow(() -> { log.warn("Tenant not found or inactive: subdomain={}", request.subdomain()); return new UnauthorizedException("Invalid subdomain or inactive tenant"); });

        log.debug("Tenant resolved: tenantId={}", tenant.getId());

        User user = userRepository.findByEmailAndTenantIdAndDeletedFalse(request.email(), tenant.getId())
                .orElseThrow(() -> { log.warn("User not found: email={}, tenantId={}", request.email(), tenant.getId()); return new UnauthorizedException("Invalid credentials"); });

        log.debug("User found: userId={}, active={}", user.getId(), user.isActive());

        if (!user.isActive()) {
            log.warn("User inactive: userId={}", user.getId());
            throw new UnauthorizedException("User account is inactive");
        }

        boolean passwordMatches = passwordEncoder.matches(request.password(), user.getPasswordHash());
        log.debug("Password match: {}", passwordMatches);

        if (!passwordMatches) {
            throw new UnauthorizedException("Invalid credentials");
        }

        log.info("User logged in: userId={}, tenantId={}", user.getId(), tenant.getId());

        return buildAuthResponse(user);
    }

    public AuthResponse refreshToken(RefreshTokenRequest request) {
        RefreshToken stored = refreshTokenRepository.findByTokenAndRevokedFalse(request.refreshToken())
                .orElseThrow(() -> new UnauthorizedException("Invalid or revoked refresh token"));

        if (stored.isExpired()) {
            refreshTokenRepository.revokeAllByUserId(stored.getUserId());
            throw new UnauthorizedException("Refresh token expired. Please login again.");
        }

        stored.setRevoked(true);
        refreshTokenRepository.save(stored);

        User user = userRepository.findById(stored.getUserId())
                .orElseThrow(() -> new UnauthorizedException("User not found"));

        return buildAuthResponse(user);
    }

    public void forgotPassword(ForgotPasswordRequest request) {
        Tenant tenant = tenantRepository.findBySubdomain(request.subdomain())
                .orElseThrow(() -> new ResourceNotFoundException("Tenant not found"));

        userRepository.findByEmailAndTenantIdAndDeletedFalse(request.email(), tenant.getId())
                .ifPresent(user -> {
                    String token = UUID.randomUUID().toString();
                    user.setPasswordResetToken(token);
                    user.setPasswordResetTokenExpiry(LocalDateTime.now().plusHours(1));
                    userRepository.save(user);

                    log.info("[NOTIFICATION] Password reset token for userId={}: {}", user.getId(), token);
                });

    }

    public void resetPassword(ResetPasswordRequest request) {
        User user = userRepository.findByPasswordResetToken(request.token())
                .orElseThrow(() -> new BusinessException("Invalid or expired reset token"));

        if (user.getPasswordResetTokenExpiry() == null ||
                LocalDateTime.now().isAfter(user.getPasswordResetTokenExpiry())) {
            throw new BusinessException("Reset token has expired");
        }

        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.setPasswordResetToken(null);
        user.setPasswordResetTokenExpiry(null);
        user.setFirstAccess(false);
        userRepository.save(user);

        refreshTokenRepository.revokeAllByUserId(user.getId());
        log.info("Password reset for userId={}", user.getId());
    }

    public void changePassword(Long userId, ChangePasswordRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", userId));

        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new BusinessException("Current password is incorrect");
        }

        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.setFirstAccess(false);
        userRepository.save(user);

        refreshTokenRepository.revokeAllByUserId(userId);
        log.info("Password changed for userId={}", userId);
    }

    private AuthResponse buildAuthResponse(User user) {
        String accessToken  = jwtService.generateAccessToken(user);
        String refreshToken = jwtService.generateRefreshToken(user);

        refreshTokenRepository.revokeAllByUserId(user.getId());
        refreshTokenRepository.save(RefreshToken.builder()
                .userId(user.getId())
                .token(refreshToken)
                .expiresAt(LocalDateTime.now().plusDays(7))
                .build());

        UserResponse userResponse = new UserResponse(
                user.getId(), user.getTenantId(), user.getName(), user.getEmail(),
                user.getPhone(), user.getCpf(), user.getRole(), user.isActive(),
                user.isFirstAccess(), user.getCreatedAt()
        );

        return new AuthResponse(accessToken, refreshToken, userResponse);
    }
}
