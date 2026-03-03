package com.company.tickets.infrastructure.persistence.specification;

import com.company.tickets.domain.entity.User;
import com.company.tickets.domain.enums.Role;
import com.company.tickets.infrastructure.security.TenantContext;
import org.springframework.data.jpa.domain.Specification;

public class UserSpecification {

    public static Specification<User> forCurrentTenant() {
        return (root, query, cb) -> cb.and(
                cb.equal(root.get("tenantId"), TenantContext.getCurrentTenant()),
                cb.equal(root.get("deleted"), false)
        );
    }

    public static Specification<User> hasRole(Role role) {
        return role == null ? null :
                (root, query, cb) -> cb.equal(root.get("role"), role);
    }

    public static Specification<User> isActive(Boolean active) {
        return active == null ? null :
                (root, query, cb) -> cb.equal(root.get("active"), active);
    }

    public static Specification<User> nameLike(String name) {
        return name == null || name.isBlank() ? null :
                (root, query, cb) -> cb.like(cb.lower(root.get("name")), "%" + name.toLowerCase() + "%");
    }

    public static Specification<User> emailLike(String email) {
        return email == null || email.isBlank() ? null :
                (root, query, cb) -> cb.like(cb.lower(root.get("email")), "%" + email.toLowerCase() + "%");
    }

    public static Specification<User> searchTerm(String term) {
        return term == null || term.isBlank() ? null :
                (root, query, cb) -> cb.or(
                        cb.like(cb.lower(root.get("name")),  "%" + term.toLowerCase() + "%"),
                        cb.like(cb.lower(root.get("email")), "%" + term.toLowerCase() + "%")
                );
    }
}
