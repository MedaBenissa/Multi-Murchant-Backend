package com.platform.name.Persistence.Entity.Customer;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface CustomerRepository extends JpaRepository<CustomerEntity, Long> {
    Optional<CustomerEntity> findByIdAndMerchantIdAndDeletedAtIsNull(Long id, Long merchantId);

    Optional<CustomerEntity> findByMerchantIdAndEmailIgnoreCase(Long merchantId, String email);

    Page<CustomerEntity> findAllByMerchantIdAndDeletedAtIsNull(Long merchantId, Pageable pageable);

    @Query("""
            select customer
            from CustomerEntity customer
            where customer.merchantId = :merchantId
              and customer.deletedAt is null
              and (
                    lower(customer.name) like lower(concat('%', :search, '%'))
                 or lower(customer.email) like lower(concat('%', :search, '%'))
                 or lower(coalesce(customer.phone, '')) like lower(concat('%', :search, '%'))
              )
            """)
    Page<CustomerEntity> searchActiveCustomers(@Param("merchantId") Long merchantId, @Param("search") String search, Pageable pageable);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update CustomerEntity customer
               set customer.orderCount = customer.orderCount + 1
             where customer.id = :customerId
               and customer.merchantId = :merchantId
            """)
    int incrementOrderCount(@Param("customerId") Long customerId, @Param("merchantId") Long merchantId);
}
