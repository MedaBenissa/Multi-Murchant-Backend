package com.platform.name.Persistence.Entity.Subscription;

import com.platform.name.Domain.Subscription.SubscriptionPlanCode;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface SubscriptionPlanRepository extends JpaRepository<SubscriptionPlanEntity, Long> {
    Optional<SubscriptionPlanEntity> findByCode(SubscriptionPlanCode code);
}
