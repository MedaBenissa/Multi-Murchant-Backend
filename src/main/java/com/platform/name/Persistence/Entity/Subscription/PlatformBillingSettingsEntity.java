package com.platform.name.Persistence.Entity.Subscription;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
@Entity
@Table(name = "platform_billing_settings")
public class PlatformBillingSettingsEntity {
    @Id
    private Long id;
    @Column(name = "bank_name", nullable = false, length = 160)
    private String bankName;
    @Column(name = "account_holder", nullable = false, length = 160)
    private String accountHolder;
    @Column(name = "account_number", nullable = false, length = 120)
    private String accountNumber;
    @Column(name = "iban", length = 120)
    private String iban;
    @Column(name = "instructions", length = 1000)
    private String instructions;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
    @Version @Column(name = "version", nullable = false)
    private Long version;
    @PrePersist void create() { if (updatedAt == null) updatedAt = Instant.now(); if (version == null) version = 0L; }
    @PreUpdate void update() { updatedAt = Instant.now(); }
}
