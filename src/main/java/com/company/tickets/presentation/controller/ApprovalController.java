package com.company.tickets.presentation.controller;

import com.company.tickets.application.service.ApprovalService;
import com.company.tickets.domain.enums.ApprovalStatus;
import com.company.tickets.domain.enums.Role;
import com.company.tickets.infrastructure.security.TenantContext;
import com.company.tickets.presentation.dto.request.ApprovalDTOs.*;
import com.company.tickets.presentation.dto.response.ResponseDTOs.ApprovalResponse;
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

@RestController
@RequestMapping("/api/v1/approvals")
@RequiredArgsConstructor
@Tag(name = "Approvals")
public class ApprovalController {

    private final ApprovalService approvalService;

    @GetMapping
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','ADMIN','MANAGER')")
    @Operation(summary = "List approval requests")
    public ResponseEntity<Page<ApprovalResponse>> findAll(
            @RequestParam(required = false) ApprovalStatus status,
            @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(approvalService.findAll(status, pageable));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','ADMIN','MANAGER')")
    @Operation(summary = "Get approval by ID")
    public ResponseEntity<ApprovalResponse> findById(@PathVariable Long id) {
        return ResponseEntity.ok(approvalService.findById(id));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','ADMIN','MANAGER')")
    @Operation(summary = "Create approval request")
    public ResponseEntity<ApprovalResponse> create(@RequestBody @Valid CreateApprovalRequest request) {
        Long requesterId = TenantContext.getCurrentUser();
        return ResponseEntity.status(HttpStatus.CREATED).body(approvalService.create(request, requesterId));
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','MANAGER')")
    @Operation(summary = "Approve request (MANAGER only)")
    public ResponseEntity<ApprovalResponse> approve(@PathVariable Long id,
                                                    @RequestBody @Valid ApproveRequest request,
                                                    Authentication auth) {
        Long approverId = TenantContext.getCurrentUser();
        return ResponseEntity.ok(approvalService.approve(id, request, approverId, extractRole(auth)));
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','MANAGER')")
    @Operation(summary = "Reject request (MANAGER only)")
    public ResponseEntity<ApprovalResponse> reject(@PathVariable Long id,
                                                   @RequestBody @Valid RejectRequest request,
                                                   Authentication auth) {
        Long approverId = TenantContext.getCurrentUser();
        return ResponseEntity.ok(approvalService.reject(id, request, approverId, extractRole(auth)));
    }

    private Role extractRole(Authentication auth) {
        return Role.valueOf(auth.getAuthorities().iterator().next().getAuthority().replace("ROLE_", ""));
    }
}
