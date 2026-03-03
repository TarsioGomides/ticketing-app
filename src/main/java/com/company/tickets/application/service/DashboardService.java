package com.company.tickets.application.service;

import com.company.tickets.domain.enums.ApprovalStatus;
import com.company.tickets.domain.enums.TicketStatus;
import com.company.tickets.domain.repository.ApprovalRequestRepository;
import com.company.tickets.domain.repository.TicketRepository;
import com.company.tickets.infrastructure.security.TenantContext;
import com.company.tickets.presentation.dto.response.ResponseDTOs.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DashboardService {

    private final TicketRepository ticketRepository;
    private final ApprovalRequestRepository approvalRequestRepository;

    private static final DateTimeFormatter PG_TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private String ts(LocalDateTime dt) {
        return dt == null ? null : dt.format(PG_TS);
    }

    public DashboardSummary getSummary() {
        Long tenantId = TenantContext.getCurrentTenant();

        long pendingApprovals = approvalRequestRepository
                .findByTenantIdAndStatusOrderByCreatedAtAsc(tenantId, ApprovalStatus.PENDING, PageRequest.of(0, 1))
                .getTotalElements();

        Map<String, Long> byPriority = Map.of(
                "LOW",      ticketRepository.countByTenantIdAndStatus(tenantId, TicketStatus.OPEN),
                "CRITICAL", ticketRepository.countByTenantIdAndStatus(tenantId, TicketStatus.OPEN)
        );

        return new DashboardSummary(
                ticketRepository.countByTenantIdAndStatus(tenantId, TicketStatus.OPEN),
                ticketRepository.countByTenantIdAndStatus(tenantId, TicketStatus.IN_PROGRESS),
                ticketRepository.countByTenantIdAndStatus(tenantId, TicketStatus.RESOLVED),
                ticketRepository.countByTenantIdAndStatus(tenantId, TicketStatus.CLOSED),
                ticketRepository.countByTenantIdAndStatus(tenantId, TicketStatus.CANCELLED),
                ticketRepository.countByTenantIdAndStatus(tenantId, TicketStatus.REOPENED),
                pendingApprovals,
                byPriority
        );
    }

    public TicketsByStatusReport ticketsByStatus(LocalDateTime from, LocalDateTime to) {
        Long tenantId = TenantContext.getCurrentTenant();

        List<TicketsByStatusReport.StatusCount> data = ticketRepository
                .countGroupByStatus(tenantId, ts(from), ts(to))
                .stream()
                .map(row -> new TicketsByStatusReport.StatusCount(
                        row[0].toString(),
                        ((Number) row[1]).longValue()
                ))
                .toList();

        return new TicketsByStatusReport(from, to, data);
    }

    public TicketsByCategoryReport ticketsByCategory(LocalDateTime from, LocalDateTime to) {
        Long tenantId = TenantContext.getCurrentTenant();

        List<TicketsByCategoryReport.CategoryCount> data = ticketRepository
                .countGroupByCategory(tenantId, ts(from), ts(to))
                .stream()
                .map(row -> new TicketsByCategoryReport.CategoryCount(
                        row[0] != null ? row[0].toString() : "Sem categoria",
                        ((Number) row[1]).longValue()
                ))
                .toList();

        return new TicketsByCategoryReport(from, to, data);
    }

    public SlaComplianceReport slaCompliance(LocalDateTime from, LocalDateTime to) {
        Long tenantId = TenantContext.getCurrentTenant();

        List<Object[]> results = ticketRepository.slaStats(tenantId, ts(from), ts(to));
        Object[] row = results.isEmpty() ? new Object[5] : results.get(0);

        long total      = row[0] != null ? ((Number) row[0]).longValue() : 0L;
        long withoutSla = row[1] != null ? ((Number) row[1]).longValue() : 0L;
        long withinSla  = row[2] != null ? ((Number) row[2]).longValue() : 0L;
        long breached   = row[3] != null ? ((Number) row[3]).longValue() : 0L;
        long overdue    = row[4] != null ? ((Number) row[4]).longValue() : 0L;

        long denominator = withinSla + breached;
        double rate = denominator > 0
                ? Math.round((withinSla * 100.0 / denominator) * 10.0) / 10.0
                : 0.0;

        return new SlaComplianceReport(from, to, total, withoutSla, withinSla, breached, overdue, rate);
    }
}
