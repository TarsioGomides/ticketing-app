package com.company.tickets.application.service;

import com.company.tickets.domain.entity.Category;
import com.company.tickets.domain.repository.CategoryRepository;
import com.company.tickets.infrastructure.security.TenantContext;
import com.company.tickets.presentation.dto.response.ResponseDTOs.CategoryResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CategoryService {

    private final CategoryRepository categoryRepository;

    public List<CategoryResponse> findAll() {
        Long tenantId = TenantContext.getCurrentTenant();
        return categoryRepository.findByTenantIdAndActiveTrue(tenantId)
            .stream().map(this::toResponse).toList();
    }

    private CategoryResponse toResponse(Category c) {
        return new CategoryResponse(c.getId(), c.getTenantId(), c.getName(),
            c.getDescription(), c.getSlaHours(), c.isActive());
    }
}
