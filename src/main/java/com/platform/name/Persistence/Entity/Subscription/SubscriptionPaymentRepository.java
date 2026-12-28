package com.platform.name.Persistence.Entity.Subscription;

import com.platform.name.Domain.Subscription.SubscriptionPaymentStatus;
import com.platform.name.Domain.Subscription.SubscriptionPaymentMethod;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.util.*;

public interface SubscriptionPaymentRepository extends JpaRepository<SubscriptionPaymentEntity, Long> {
    boolean existsByMerchantIdAndPaymentMethodAndStatus(Long merchantId, SubscriptionPaymentMethod method,
                                                       SubscriptionPaymentStatus status);
    List<SubscriptionPaymentEntity> findByMerchantIdOrderByCreatedAtDesc(Long merchantId);
    List<SubscriptionPaymentEntity> findByStatusOrderByCreatedAtAsc(SubscriptionPaymentStatus status);
    @Query("select payment from SubscriptionPaymentEntity payment where not (payment.paymentMethod = :paymentMethod and payment.status = :paymentStatus)")
    Page<SubscriptionPaymentEntity> findAdminPaymentHistory(
            @Param("paymentMethod") SubscriptionPaymentMethod paymentMethod,
            @Param("paymentStatus") SubscriptionPaymentStatus paymentStatus,
            Pageable pageable
    );
    Optional<SubscriptionPaymentEntity> findByReference(String reference);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select payment from SubscriptionPaymentEntity payment where payment.id = :id")
    Optional<SubscriptionPaymentEntity> findByIdForUpdate(@Param("id") Long id);
}
