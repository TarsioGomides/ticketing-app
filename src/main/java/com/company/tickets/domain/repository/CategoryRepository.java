package com.company.tickets.domain.repository;

import com.company.tickets.domain.entity.Category;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface CategoryRepository extends JpaRepository<Category, Long> {
    List<Category> findByTenantIdAndActiveTrue(Long tenantId);
    Optional<Category> findByIdAndTenantId(Long id, Long tenantId);
}
