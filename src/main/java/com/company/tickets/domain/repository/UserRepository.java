package com.company.tickets.domain.repository;

import com.company.tickets.domain.entity.User;
import com.company.tickets.domain.enums.Role;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long>, JpaSpecificationExecutor<User> {

    Optional<User> findByEmailAndTenantIdAndDeletedFalse(String email, Long tenantId);
    Optional<User> findByEmailAndDeletedFalse(String email);
    Optional<User> findByIdAndTenantIdAndDeletedFalse(Long id, Long tenantId);
    Optional<User> findByPasswordResetToken(String token);

    boolean existsByEmailAndTenantIdAndDeletedFalse(String email, Long tenantId);
    boolean existsByCpfAndTenantIdAndDeletedFalse(String cpf, Long tenantId);

    Page<User> findByTenantIdAndDeletedFalse(Long tenantId, Pageable pageable);

    @Query("SELECT u FROM User u WHERE u.tenantId = :tenantId AND u.deleted = false " +
           "AND (LOWER(u.name) LIKE LOWER(CONCAT('%', :term, '%')) OR LOWER(u.email) LIKE LOWER(CONCAT('%', :term, '%')))")
    Page<User> searchByTerm(@Param("tenantId") Long tenantId, @Param("term") String term, Pageable pageable);

    long countByTenantIdAndRoleAndDeletedFalse(Long tenantId, Role role);
}
