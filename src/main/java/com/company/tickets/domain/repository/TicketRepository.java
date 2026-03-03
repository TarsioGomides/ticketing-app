package com.company.tickets.domain.repository;

import com.company.tickets.domain.entity.Ticket;
import com.company.tickets.domain.enums.TicketStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface TicketRepository extends JpaRepository<Ticket, Long>, JpaSpecificationExecutor<Ticket> {

    Optional<Ticket> findByIdAndTenantId(Long id, Long tenantId);
    Page<Ticket> findByCustomerIdAndTenantId(Long customerId, Long tenantId, Pageable pageable);

    @Query("SELECT t.status as status, COUNT(t) as total FROM Ticket t " +
            "WHERE t.tenantId = :tenantId GROUP BY t.status")
    List<Object[]> countByStatusForTenant(@Param("tenantId") Long tenantId);

    long countByTenantIdAndStatus(Long tenantId, TicketStatus status);

    @Query(nativeQuery = true, value =
            "SELECT t.status, COUNT(t.id) AS total " +
                    "FROM public.tickets t " +
                    "WHERE t.tenant_id = :tenantId " +
                    "AND (CAST(:from AS TIMESTAMP) IS NULL OR t.created_at >= CAST(:from AS TIMESTAMP)) " +
                    "AND (CAST(:to AS TIMESTAMP) IS NULL OR t.created_at <= CAST(:to AS TIMESTAMP)) " +
                    "GROUP BY t.status ORDER BY t.status")
    List<Object[]> countGroupByStatus(
            @Param("tenantId") Long tenantId,
            @Param("from") String from,
            @Param("to")   String to);

    @Query(nativeQuery = true, value =
            "SELECT COALESCE(c.name, 'Sem categoria') AS category, COUNT(t.id) AS total " +
                    "FROM public.tickets t " +
                    "LEFT JOIN public.categories c ON c.id = t.category_id " +
                    "WHERE t.tenant_id = :tenantId " +
                    "AND (CAST(:from AS TIMESTAMP) IS NULL OR t.created_at >= CAST(:from AS TIMESTAMP)) " +
                    "AND (CAST(:to AS TIMESTAMP) IS NULL OR t.created_at <= CAST(:to AS TIMESTAMP)) " +
                    "GROUP BY c.name ORDER BY total DESC")
    List<Object[]> countGroupByCategory(
            @Param("tenantId") Long tenantId,
            @Param("from") String from,
            @Param("to")   String to);

    @Query(nativeQuery = true, value =
            "SELECT " +
                    "  COUNT(t.id), " +
                    "  SUM(CASE WHEN t.sla_deadline IS NULL THEN 1 ELSE 0 END), " +
                    "  SUM(CASE WHEN t.sla_deadline IS NOT NULL AND (t.resolved_at IS NULL OR t.resolved_at <= t.sla_deadline) AND t.status <> 'CANCELLED' THEN 1 ELSE 0 END), " +
                    "  SUM(CASE WHEN t.sla_deadline IS NOT NULL AND t.resolved_at IS NOT NULL AND t.resolved_at > t.sla_deadline THEN 1 ELSE 0 END), " +
                    "  SUM(CASE WHEN t.sla_deadline IS NOT NULL AND t.resolved_at IS NULL AND t.sla_deadline < NOW() AND t.status NOT IN ('RESOLVED','CLOSED','CANCELLED') THEN 1 ELSE 0 END) " +
                    "FROM public.tickets t " +
                    "WHERE t.tenant_id = :tenantId " +
                    "AND (CAST(:from AS TIMESTAMP) IS NULL OR t.created_at >= CAST(:from AS TIMESTAMP)) " +
                    "AND (CAST(:to AS TIMESTAMP) IS NULL OR t.created_at <= CAST(:to AS TIMESTAMP))")
    List<Object[]> slaStats(
            @Param("tenantId") Long tenantId,
            @Param("from") String from,
            @Param("to")   String to);
}
