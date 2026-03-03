package com.company.tickets.domain.entity;

import com.company.tickets.domain.enums.Role;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(
    name = "users",
    uniqueConstraints = {

        @UniqueConstraint(name = "uq_users_tenant_email", columnNames = {"tenant_id", "email"}),
        @UniqueConstraint(name = "uq_users_tenant_cpf",   columnNames = {"tenant_id", "cpf"})
    }
)
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String email;

    private String phone;

    private String cpf;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Role role;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tenant_id", insertable = false, updatable = false)
    private Tenant tenant;

    @Builder.Default
    private boolean active = true;

    @Column(name = "first_access")
    @Builder.Default
    private boolean firstAccess = true;

    @Builder.Default
    private boolean deleted = false;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Column(name = "password_reset_token")
    private String passwordResetToken;

    @Column(name = "password_reset_token_expiry")
    private LocalDateTime passwordResetTokenExpiry;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
        updatedAt = LocalDateTime.now();
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public void softDelete() {
        this.deleted = true;
        this.active = false;
        this.deletedAt = LocalDateTime.now();
    }
}
