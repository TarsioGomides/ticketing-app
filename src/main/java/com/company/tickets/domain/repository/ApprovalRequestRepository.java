package com.company.tickets.domain.repository;

import com.company.tickets.domain.entity.ApprovalRequest;
import com.company.tickets.domain.enums.ApprovalStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface ApprovalRequestRepository extends JpaRepository<ApprovalRequest, Long> {
    Page<ApprovalRequest> findByTenantIdOrderByCreatedAtAsc(Long tenantId, Pageable pageable);
    Page<ApprovalRequest> findByTenantIdAndStatusOrderByCreatedAtAsc(Long tenantId, ApprovalStatus status, Pageable pageable);
    Optional<ApprovalRequest> findByIdAndTenantId(Long id, Long tenantId);
    boolean existsByTicketIdAndStatus(Long ticketId, ApprovalStatus status);
    Optional<ApprovalRequest> findByTicketIdAndStatus(Long ticketId, ApprovalStatus status);
}
