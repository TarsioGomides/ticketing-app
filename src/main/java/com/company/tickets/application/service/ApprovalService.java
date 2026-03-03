package com.company.tickets.application.service;

import com.company.tickets.domain.entity.ApprovalRequest;
import com.company.tickets.domain.enums.ApprovalStatus;
import com.company.tickets.domain.enums.Role;
import com.company.tickets.domain.repository.ApprovalRequestRepository;
import com.company.tickets.domain.repository.TicketRepository;
import com.company.tickets.infrastructure.security.TenantContext;
import com.company.tickets.presentation.dto.request.ApprovalDTOs.*;
import com.company.tickets.presentation.dto.response.ResponseDTOs.ApprovalResponse;
import com.company.tickets.presentation.exception.BusinessException;
import com.company.tickets.presentation.exception.ForbiddenException;
import com.company.tickets.presentation.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class ApprovalService {

    private final ApprovalRequestRepository approvalRequestRepository;
    private final TicketRepository ticketRepository;
    private final NotificationService notificationService;

    @Transactional(readOnly = true)
    public Page<ApprovalResponse> findAll(ApprovalStatus status, Pageable pageable) {
        Long tenantId = TenantContext.getCurrentTenant();
        if (status != null) {
            return approvalRequestRepository
                .findByTenantIdAndStatusOrderByCreatedAtAsc(tenantId, status, pageable)
                .map(this::toResponse);
        }
        return approvalRequestRepository
            .findByTenantIdOrderByCreatedAtAsc(tenantId, pageable)
            .map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public ApprovalResponse findById(Long id) {
        Long tenantId = TenantContext.getCurrentTenant();
        return toResponse(approvalRequestRepository.findByIdAndTenantId(id, tenantId)
            .orElseThrow(() -> new ResourceNotFoundException("ApprovalRequest", id)));
    }

    public ApprovalResponse create(CreateApprovalRequest request, Long requesterId) {
        Long tenantId = TenantContext.getCurrentTenant();

        ticketRepository.findByIdAndTenantId(request.ticketId(), tenantId)
            .orElseThrow(() -> new ResourceNotFoundException("Ticket", request.ticketId()));

        if (approvalRequestRepository.existsByTicketIdAndStatus(request.ticketId(), ApprovalStatus.PENDING)) {
            throw new BusinessException("Ticket already has a pending approval request");
        }

        ApprovalRequest approval = ApprovalRequest.builder()
            .tenantId(tenantId)
            .ticketId(request.ticketId())
            .requesterId(requesterId)
            .status(ApprovalStatus.PENDING)
            .justification(request.justification())
            .build();

        approval = approvalRequestRepository.save(approval);
        log.info("ApprovalRequest created: id={}, ticketId={}", approval.getId(), request.ticketId());
        return toResponse(approval);
    }

    public ApprovalResponse approve(Long id, ApproveRequest request, Long approverId, Role approverRole) {
        if (approverRole != Role.MANAGER && approverRole != Role.SUPER_ADMIN) {
            throw new ForbiddenException("Only MANAGER can approve requests");
        }

        Long tenantId = TenantContext.getCurrentTenant();
        ApprovalRequest approval = approvalRequestRepository.findByIdAndTenantId(id, tenantId)
            .orElseThrow(() -> new ResourceNotFoundException("ApprovalRequest", id));

        if (approval.getStatus() != ApprovalStatus.PENDING) {
            throw new BusinessException("Approval request is not pending");
        }

        approval.setStatus(ApprovalStatus.APPROVED);
        approval.setApproverId(approverId);
        approval.setApproverNotes(request.notes());

        approval = approvalRequestRepository.save(approval);

        notificationService.notifyAsync(approval.getRequesterId(), tenantId,
            "Approval Granted", "Your ticket #" + approval.getTicketId() + " was approved.");

        log.info("ApprovalRequest approved: id={}, approverId={}", id, approverId);
        return toResponse(approval);
    }

    public ApprovalResponse reject(Long id, RejectRequest request, Long approverId, Role approverRole) {
        if (approverRole != Role.MANAGER && approverRole != Role.SUPER_ADMIN) {
            throw new ForbiddenException("Only MANAGER can reject requests");
        }

        Long tenantId = TenantContext.getCurrentTenant();
        ApprovalRequest approval = approvalRequestRepository.findByIdAndTenantId(id, tenantId)
            .orElseThrow(() -> new ResourceNotFoundException("ApprovalRequest", id));

        if (approval.getStatus() != ApprovalStatus.PENDING) {
            throw new BusinessException("Approval request is not pending");
        }

        approval.setStatus(ApprovalStatus.REJECTED);
        approval.setApproverId(approverId);
        approval.setJustification(request.justification());

        approval = approvalRequestRepository.save(approval);

        notificationService.notifyAsync(approval.getRequesterId(), tenantId,
            "Approval Rejected", "Your ticket #" + approval.getTicketId() + " was rejected: " + request.justification());

        log.info("ApprovalRequest rejected: id={}, approverId={}", id, approverId);
        return toResponse(approval);
    }

    private ApprovalResponse toResponse(ApprovalRequest a) {
        return new ApprovalResponse(
            a.getId(), a.getTenantId(), a.getTicketId(),
            a.getTicket() != null ? a.getTicket().getTitle() : null,
            a.getRequesterId(),
            a.getRequester() != null ? a.getRequester().getName() : null,
            a.getApproverId(),
            a.getApprover() != null ? a.getApprover().getName() : null,
            a.getStatus(), a.getJustification(), a.getApproverNotes(),
            a.getCreatedAt(), a.getUpdatedAt()
        );
    }
}
