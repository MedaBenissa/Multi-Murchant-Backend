package com.platform.name.Persistence.Entity.Integration.ErpNext.EzonePay;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface EzonePayConnectionRepository extends JpaRepository<EzonePayConnectionEntity, Long> {
    Optional<EzonePayConnectionEntity> findByMerchantId(Long merchantId);
    Optional<EzonePayConnectionEntity> findByWebhookCallbackToken(String webhookCallbackToken);
    void deleteByMerchantId(Long merchantId);
}
