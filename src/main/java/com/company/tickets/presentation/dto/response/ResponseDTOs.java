package com.company.tickets.presentation.dto.response;

import com.company.tickets.domain.enums.*;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public class ResponseDTOs {

    public record AuthResponse(
            String accessToken,
            String refreshToken,
            String tokenType,
            Long expiresIn,
            UserResponse user
    ) {
        public AuthResponse(String accessToken, String refreshToken, UserResponse user) {
            this(accessToken, refreshToken, "Bearer", 900L, user);
        }
    }

    public record UserResponse(
            Long id,
            Long tenantId,
            String name,
            String email,
            String phone,
            String cpf,
            Role role,
            boolean active,
            boolean firstAccess,
            LocalDateTime createdAt
    ) {}

    public record TicketResponse(
            Long id,
            Long tenantId,
            String title,
            String description,
            TicketStatus status,
            TicketPriority priority,
            Long categoryId,
            String categoryName,
            Long customerId,
            String customerName,
            Long agentId,
            String agentName,
            ProcessingStatus processingStatus,
            LocalDateTime slaDeadline,
            LocalDateTime resolvedAt,
            LocalDateTime closedAt,
            LocalDateTime createdAt,
            LocalDateTime updatedAt
    ) {}

    public record TicketMessageResponse(
            Long id,
            Long ticketId,
            Long senderId,
            String senderName,
            String content,
            MessageType type,
            LocalDateTime createdAt,
            List<AttachmentResponse> attachments
    ) {}

    public record AttachmentResponse(
            Long id,
            Long ticketId,
            Long messageId,
            String fileName,
            String mimeType,
            Long fileSize,
            LocalDateTime createdAt
    ) {}

    public record ApprovalResponse(
            Long id,
            Long tenantId,
            Long ticketId,
            String ticketTitle,
            Long requesterId,
            String requesterName,
            Long approverId,
            String approverName,
            ApprovalStatus status,
            String justification,
            String approverNotes,
            LocalDateTime createdAt,
            LocalDateTime updatedAt
    ) {}

    public record CategoryResponse(
            Long id,
            Long tenantId,
            String name,
            String description,
            Integer slaHours,
            boolean active
    ) {}

    public record NotificationResponse(
            Long id,
            String title,
            String message,
            boolean read,
            LocalDateTime createdAt
    ) {}

    public record DashboardSummary(
            long totalOpen,
            long totalInProgress,
            long totalResolved,
            long totalClosed,
            long totalCancelled,
            long totalReopened,
            long pendingApprovals,
            Map<String, Long> byPriority
    ) {}

    public record TicketsByStatusReport(
            LocalDateTime from,
            LocalDateTime to,
            List<StatusCount> data
    ) {
        public record StatusCount(String status, long total) {}
    }

    public record TicketsByCategoryReport(
            LocalDateTime from,
            LocalDateTime to,
            List<CategoryCount> data
    ) {
        public record CategoryCount(String category, long total) {}
    }

    public record SlaComplianceReport(
            LocalDateTime from,
            LocalDateTime to,
            long totalTickets,
            long withoutSla,
            long withinSla,
            long breachedSla,
            long overdueOpen,
            double complianceRate
    ) {}

    public record PageResponse<T>(
            List<T> content,
            int page,
            int size,
            long totalElements,
            int totalPages,
            boolean last
    ) {}
}
