package com.company.tickets.application.service;

import com.company.tickets.domain.entity.User;
import com.company.tickets.domain.enums.Role;
import com.company.tickets.domain.repository.UserRepository;
import com.company.tickets.infrastructure.persistence.specification.UserSpecification;
import com.company.tickets.infrastructure.security.TenantContext;
import com.company.tickets.presentation.dto.request.UserDTOs.*;
import com.company.tickets.presentation.dto.response.ResponseDTOs.*;
import com.company.tickets.presentation.exception.BusinessException;
import com.company.tickets.presentation.exception.ForbiddenException;
import com.company.tickets.presentation.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Transactional(readOnly = true)
    public Page<UserResponse> findAll(String name, String email, String search, Role role, Boolean active, Pageable pageable) {
        Long tenantId = TenantContext.getCurrentTenant();

        Specification<User> spec = Specification.where(UserSpecification.forCurrentTenant())
                .and(UserSpecification.hasRole(role))
                .and(UserSpecification.isActive(active))
                .and(UserSpecification.nameLike(name))
                .and(UserSpecification.emailLike(email))
                .and(UserSpecification.searchTerm(search));

        return userRepository.findAll(spec, pageable).map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public UserResponse findById(Long id, Long requesterId, Role requesterRole) {
        Long tenantId = TenantContext.getCurrentTenant();
        User user = userRepository.findByIdAndTenantIdAndDeletedFalse(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("User", id));

        if (requesterRole != Role.SUPER_ADMIN && requesterRole != Role.ADMIN
                && !requesterId.equals(id)) {
            throw new ForbiddenException("Access denied");
        }

        return toResponse(user);
    }

    public UserResponse create(CreateUserRequest request, Role creatorRole) {
        Long tenantId = TenantContext.getCurrentTenant();

        validateUniqueConstraints(request.email(), request.cpf(), tenantId, null);

        if (creatorRole == Role.ADMIN && request.role() == Role.SUPER_ADMIN) {
            throw new ForbiddenException("ADMIN cannot create SUPER_ADMIN users");
        }

        User user = User.builder()
                .tenantId(tenantId)
                .name(request.name())
                .email(request.email())
                .passwordHash(passwordEncoder.encode(request.password()))
                .phone(request.phone())
                .cpf(request.cpf())
                .role(request.role())
                .firstAccess(true)
                .build();

        user = userRepository.save(user);
        log.info("User created: userId={}, tenantId={}, role={}", user.getId(), tenantId, user.getRole());
        return toResponse(user);
    }

    public UserResponse update(Long id, UpdateUserRequest request, Long requesterId, Role requesterRole) {
        Long tenantId = TenantContext.getCurrentTenant();
        User user = userRepository.findByIdAndTenantIdAndDeletedFalse(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("User", id));

        if (requesterRole != Role.SUPER_ADMIN && requesterRole != Role.ADMIN
                && !requesterId.equals(id)) {
            throw new ForbiddenException("You can only update your own profile");
        }

        if (request.name() != null) user.setName(request.name());
        if (request.phone() != null) user.setPhone(request.phone());
        if (request.active() != null && (requesterRole == Role.ADMIN || requesterRole == Role.SUPER_ADMIN)) {
            user.setActive(request.active());
        }

        return toResponse(userRepository.save(user));
    }

    public void delete(Long id) {
        Long tenantId = TenantContext.getCurrentTenant();
        User user = userRepository.findByIdAndTenantIdAndDeletedFalse(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("User", id));
        user.softDelete();
        userRepository.save(user);
        log.info("User soft-deleted: userId={}, tenantId={}", id, tenantId);
    }

    @Transactional
    public List<UserResponse> importFromCsv(MultipartFile file) {
        Long tenantId = TenantContext.getCurrentTenant();
        List<UserResponse> created = new ArrayList<>();

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8));
             CSVParser csvParser = new CSVParser(reader,
                     CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true).build())) {

            for (CSVRecord record : csvParser) {
                long line = csvParser.getCurrentLineNumber();
                String email = record.get("email");

                String cpf   = blankToNull(record.isMapped("cpf")   ? record.get("cpf")   : null);
                String phone = blankToNull(record.isMapped("phone") ? record.get("phone") : null);

                if (userRepository.existsByEmailAndTenantIdAndDeletedFalse(email, tenantId)) {
                    throw new BusinessException(
                            "Import aborted at line " + line + ": email already in use: " + email);
                }

                if (cpf != null && userRepository.existsByCpfAndTenantIdAndDeletedFalse(cpf, tenantId)) {
                    throw new BusinessException(
                            "Import aborted at line " + line + ": CPF already in use: " + cpf);
                }

                User user = User.builder()
                        .tenantId(tenantId)
                        .name(record.get("name"))
                        .email(email)
                        .passwordHash(passwordEncoder.encode(record.get("password")))
                        .phone(phone)
                        .cpf(cpf)
                        .role(Role.valueOf(record.get("role").toUpperCase()))
                        .firstAccess(true)
                        .build();

                created.add(toResponse(userRepository.save(user)));
            }

        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException("Import aborted: " + e.getMessage());
        }

        log.info("CSV import completed: {} users created, tenantId={}", created.size(), tenantId);
        return created;
    }

    private String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value;
    }

    private void validateUniqueConstraints(String email, String cpf, Long tenantId, Long excludeId) {
        if (userRepository.existsByEmailAndTenantIdAndDeletedFalse(email, tenantId)) {
            throw new BusinessException("Email already in use: " + email);
        }
        if (cpf != null && !cpf.isBlank()
                && userRepository.existsByCpfAndTenantIdAndDeletedFalse(cpf, tenantId)) {
            throw new BusinessException("CPF already in use: " + cpf);
        }
    }

    public UserResponse toResponse(User user) {
        return new UserResponse(
                user.getId(), user.getTenantId(), user.getName(), user.getEmail(),
                user.getPhone(), user.getCpf(), user.getRole(), user.isActive(),
                user.isFirstAccess(), user.getCreatedAt()
        );
    }
}
