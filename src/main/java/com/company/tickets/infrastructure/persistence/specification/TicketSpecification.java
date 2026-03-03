package com.company.tickets.infrastructure.persistence.specification;

import com.company.tickets.domain.entity.Ticket;
import com.company.tickets.domain.enums.TicketPriority;
import com.company.tickets.domain.enums.TicketStatus;
import com.company.tickets.infrastructure.security.TenantContext;
import jakarta.persistence.criteria.Expression;
import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDateTime;

public class TicketSpecification {

    public static Specification<Ticket> forCurrentTenant() {
        return (root, query, cb) ->
                cb.equal(root.get("tenantId"), TenantContext.getCurrentTenant());
    }

    public static Specification<Ticket> hasStatus(TicketStatus status) {
        return status == null ? null :
                (root, query, cb) -> cb.equal(root.get("status"), status);
    }

    public static Specification<Ticket> hasPriority(TicketPriority priority) {
        return priority == null ? null :
                (root, query, cb) -> cb.equal(root.get("priority"), priority);
    }

    public static Specification<Ticket> hasCategoryId(Long categoryId) {
        return categoryId == null ? null :
                (root, query, cb) -> cb.equal(root.get("categoryId"), categoryId);
    }

    public static Specification<Ticket> hasAgentId(Long agentId) {
        return agentId == null ? null :
                (root, query, cb) -> cb.equal(root.get("agentId"), agentId);
    }

    public static Specification<Ticket> createdAfter(LocalDateTime date) {
        return date == null ? null :
                (root, query, cb) -> cb.greaterThanOrEqualTo(root.get("createdAt"), date);
    }

    public static Specification<Ticket> createdBefore(LocalDateTime date) {
        return date == null ? null :
                (root, query, cb) -> cb.lessThanOrEqualTo(root.get("createdAt"), date);
    }

    public static Specification<Ticket> forCustomer(Long customerId) {
        return customerId == null ? null :
                (root, query, cb) -> cb.equal(root.get("customerId"), customerId);
    }

    public static Specification<Ticket> orderByPriorityDesc() {
        return (root, query, cb) -> {
            if (query != null) {
                Expression<Integer> priorityOrder = cb.<Integer>selectCase()
                        .when(cb.equal(root.get("priority"), TicketPriority.CRITICAL), 4)
                        .when(cb.equal(root.get("priority"), TicketPriority.HIGH),     3)
                        .when(cb.equal(root.get("priority"), TicketPriority.MEDIUM),   2)
                        .when(cb.equal(root.get("priority"), TicketPriority.LOW),      1)
                        .otherwise(0);
                query.orderBy(cb.desc(priorityOrder));
            }
            return cb.conjunction();
        };
    }
}
