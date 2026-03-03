package com.company.tickets.application.async;

import com.company.tickets.domain.entity.Ticket;
import com.company.tickets.domain.enums.ProcessingStatus;
import com.company.tickets.domain.enums.TicketPriority;
import com.company.tickets.domain.repository.ApprovalRequestRepository;
import com.company.tickets.domain.repository.TicketRepository;
import com.company.tickets.domain.entity.ApprovalRequest;
import com.company.tickets.domain.enums.ApprovalStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Recover;
import org.springframework.retry.annotation.Retryable;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.concurrent.CompletableFuture;

@Service
@RequiredArgsConstructor
@Slf4j
public class TicketProcessingService {

    private final TicketRepository ticketRepository;
    private final ApprovalRequestRepository approvalRequestRepository;

    @Async("asyncExecutor")
    public CompletableFuture<Void> processNewTicketAsync(Long ticketId, Long tenantId) {
        log.info("[ASYNC] Starting processing for ticketId={}", ticketId);
        try {
            updateStatus(ticketId, ProcessingStatus.PROCESSING);
            analyzePriority(ticketId, tenantId);
            checkSlaAndAlert(ticketId);
            sendCreationNotification(ticketId, tenantId);
            updateStatus(ticketId, ProcessingStatus.DONE);
        } catch (Exception ex) {
            log.error("[ASYNC] Processing failed for ticketId={}: {}", ticketId, ex.getMessage(), ex);
            updateStatus(ticketId, ProcessingStatus.FAILED);
        }
        return CompletableFuture.completedFuture(null);
    }

    @Retryable(
        retryFor = {RuntimeException.class},
        maxAttempts = 3,
        backoff = @Backoff(delay = 1000, multiplier = 2.0)
    )
    public void analyzePriority(Long ticketId, Long tenantId) {
        log.info("[ASYNC] Analyzing priority for ticketId={}", ticketId);

        Ticket ticket = ticketRepository.findById(ticketId)
            .orElseThrow(() -> new RuntimeException("Ticket not found: " + ticketId));

        if (ticket.getPriority() == TicketPriority.CRITICAL) {
            boolean alreadyHasPendingApproval = approvalRequestRepository
                .existsByTicketIdAndStatus(ticketId, ApprovalStatus.PENDING);

            if (!alreadyHasPendingApproval) {
                ApprovalRequest approval = ApprovalRequest.builder()
                    .tenantId(tenantId)
                    .ticketId(ticketId)
                    .requesterId(ticket.getCustomerId())
                    .status(ApprovalStatus.PENDING)
                    .justification("Auto-generated: CRITICAL priority ticket requires manager approval")
                    .build();
                approvalRequestRepository.save(approval);
                log.info("[ASYNC] ApprovalRequest created for CRITICAL ticketId={}", ticketId);
            }
        }
    }

    @Retryable(
        retryFor = {RuntimeException.class},
        maxAttempts = 3,
        backoff = @Backoff(delay = 1000, multiplier = 2.0)
    )
    public void checkSlaAndAlert(Long ticketId) {
        Ticket ticket = ticketRepository.findById(ticketId).orElseThrow();

        if (ticket.getSlaDeadline() != null) {
            long hoursUntilDeadline = java.time.Duration.between(
                LocalDateTime.now(), ticket.getSlaDeadline()).toHours();

            if (hoursUntilDeadline <= 2) {
                log.warn("[SLA ALERT] ticketId={} approaching deadline in {}h. Deadline: {}",
                    ticketId, hoursUntilDeadline, ticket.getSlaDeadline());
            } else {
                log.info("[ASYNC] SLA check OK for ticketId={}. Deadline: {}", ticketId, ticket.getSlaDeadline());
            }
        }
    }

    @Retryable(
        retryFor = {RuntimeException.class},
        maxAttempts = 3,
        backoff = @Backoff(delay = 500, multiplier = 2.0)
    )
    public void sendCreationNotification(Long ticketId, Long tenantId) {

        log.info("[NOTIFICATION] Ticket #{} created in tenant {}. Notifying agents...", ticketId, tenantId);
    }

    @Recover
    public void recoverAnalyzePriority(RuntimeException ex, Long ticketId, Long tenantId) {
        log.error("[RECOVER] Priority analysis failed after retries for ticketId={}: {}", ticketId, ex.getMessage());
    }

    @Recover
    public void recoverCheckSla(RuntimeException ex, Long ticketId) {
        log.error("[RECOVER] SLA check failed after retries for ticketId={}: {}", ticketId, ex.getMessage());
    }

    @Recover
    public void recoverSendNotification(RuntimeException ex, Long ticketId, Long tenantId) {
        log.error("[RECOVER] Notification failed after retries for ticketId={}: {}", ticketId, ex.getMessage());
    }

    private void updateStatus(Long ticketId, ProcessingStatus status) {
        ticketRepository.findById(ticketId).ifPresent(ticket -> {
            ticket.setProcessingStatus(status);
            ticketRepository.save(ticket);
            log.debug("[ASYNC] ticketId={} processingStatus -> {}", ticketId, status);
        });
    }
}
