package com.company.tickets.presentation.controller;

import com.company.tickets.application.service.NotificationService;
import com.company.tickets.infrastructure.security.TenantContext;
import com.company.tickets.presentation.dto.response.ResponseDTOs.NotificationResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
@Tag(name = "Notifications")
public class NotificationController {

    private final NotificationService notificationService;

    @GetMapping
    @Operation(summary = "List notifications for current user")
    public ResponseEntity<Page<NotificationResponse>> list(@PageableDefault(size = 20) Pageable pageable) {
        Long userId = TenantContext.getCurrentUser();
        return ResponseEntity.ok(notificationService.findForUser(userId, pageable));
    }

    @PutMapping("/{id}/read")
    @Operation(summary = "Mark notification as read")
    public ResponseEntity<NotificationResponse> markRead(@PathVariable Long id) {
        Long userId = TenantContext.getCurrentUser();
        return ResponseEntity.ok(notificationService.markAsRead(id, userId));
    }

    @PostMapping("/read-all")
    @Operation(summary = "Mark all notifications as read")
    public ResponseEntity<Void> markAllRead() {
        Long userId = TenantContext.getCurrentUser();
        notificationService.markAllAsRead(userId);
        return ResponseEntity.noContent().build();
    }
}
