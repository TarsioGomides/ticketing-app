package com.company.tickets.presentation.controller;

import com.company.tickets.application.service.UserService;
import com.company.tickets.domain.enums.Role;
import com.company.tickets.infrastructure.security.TenantContext;
import com.company.tickets.presentation.dto.request.UserDTOs.*;
import com.company.tickets.presentation.dto.response.ResponseDTOs.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
@Tag(name = "Users")
public class UserController {

    private final UserService userService;

    @GetMapping
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','ADMIN')")
    @Operation(summary = "List users (paginated)")
    public ResponseEntity<Page<UserResponse>> findAll(
            @RequestParam(required = false) String name,
            @RequestParam(required = false) String email,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Role role,
            @RequestParam(required = false) Boolean active,
            @PageableDefault(size = 20, sort = "name") Pageable pageable) {
        return ResponseEntity.ok(userService.findAll(name, email, search, role, active, pageable));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get user by ID")
    public ResponseEntity<UserResponse> findById(@PathVariable Long id, Authentication auth) {
        Long requesterId = TenantContext.getCurrentUser();
        Role role = extractRole(auth);
        return ResponseEntity.ok(userService.findById(id, requesterId, role));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','ADMIN')")
    @Operation(summary = "Create user")
    public ResponseEntity<UserResponse> create(@RequestBody @Valid CreateUserRequest request, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED).body(userService.create(request, extractRole(auth)));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update user")
    public ResponseEntity<UserResponse> update(@PathVariable Long id,
                                               @RequestBody @Valid UpdateUserRequest request,
                                               Authentication auth) {
        Long requesterId = TenantContext.getCurrentUser();
        return ResponseEntity.ok(userService.update(id, request, requesterId, extractRole(auth)));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','ADMIN')")
    @Operation(summary = "Soft-delete user")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        userService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/import")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','ADMIN')")
    @Operation(summary = "Import users from CSV")
    public ResponseEntity<List<UserResponse>> importCsv(@RequestParam("file") MultipartFile file) {
        return ResponseEntity.status(HttpStatus.CREATED).body(userService.importFromCsv(file));
    }

    private Role extractRole(Authentication auth) {
        return Role.valueOf(auth.getAuthorities().iterator().next().getAuthority().replace("ROLE_", ""));
    }
}
