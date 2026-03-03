package com.company.tickets.application.service;

import com.company.tickets.domain.entity.Notification;
import com.company.tickets.domain.repository.NotificationRepository;
import com.company.tickets.infrastructure.security.TenantContext;
import com.company.tickets.presentation.dto.response.ResponseDTOs.NotificationResponse;
import com.company.tickets.presentation.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class NotificationService {

    private final NotificationRepository notificationRepository;

    @Async("asyncExecutor")
    public void notifyAsync(Long userId, Long tenantId, String title, String message) {
        try {
            Notification notification = Notification.builder()
                .tenantId(tenantId)
                .userId(userId)
                .title(title)
                .message(message)
                .build();
            notificationRepository.save(notification);
            log.info("[NOTIFICATION] Sent to userId={}: {}", userId, title);
        } catch (Exception e) {
            log.error("[NOTIFICATION] Failed to send notification to userId={}: {}", userId, e.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public Page<NotificationResponse> findForUser(Long userId, Pageable pageable) {
        return notificationRepository.findByUserIdOrderByCreatedAtDesc(userId, pageable)
            .map(this::toResponse);
    }

    public NotificationResponse markAsRead(Long id, Long userId) {
        Notification n = notificationRepository.findById(id)
            .filter(notif -> notif.getUserId().equals(userId))
            .orElseThrow(() -> new ResourceNotFoundException("Notification", id));
        n.setRead(true);
        return toResponse(notificationRepository.save(n));
    }

    public void markAllAsRead(Long userId) {
        notificationRepository.markAllAsReadByUserId(userId);
    }

    private NotificationResponse toResponse(Notification n) {
        return new NotificationResponse(n.getId(), n.getTitle(), n.getMessage(), n.isRead(), n.getCreatedAt());
    }
}
