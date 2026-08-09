package com.platform.name.Persistence.Entity.Payment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "merchant_payment_settings")
public class MerchantPaymentSettingsEntity {
    @Id
    @Column(name = "merchant_id", nullable = false)
    private Long merchantId;

    @Column(name = "cash_enabled", nullable = false)
    @Builder.Default
    private boolean cashEnabled = true;

    @Column(name = "bank_transfer_enabled", nullable = false)
    @Builder.Default
    private boolean bankTransferEnabled = false;

    @Column(name = "bank_name", length = 120)
    private String bankName;

    @Column(name = "account_holder_name", length = 160)
    private String accountHolderName;

    @Column(name = "account_number", length = 80)
    private String accountNumber;

    @Column(name = "iban", length = 80)
    private String iban;

    @Column(name = "transfer_instructions", length = 1000)
    private String transferInstructions;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    @PreUpdate
    protected void touch() {
        updatedAt = Instant.now();
    }
}
