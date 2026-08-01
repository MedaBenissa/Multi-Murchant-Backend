package com.platform.name.Buisness.Customer;

import com.platform.name.Buisness.Exceptions.Customer.CustomerAlreadyExistsException;
import com.platform.name.Buisness.Exceptions.Customer.CustomerNotFoundException;
import com.platform.name.Buisness.Exceptions.Customer.InvalidCustomerRequestException;
import com.platform.name.Buisness.Exceptions.Merchant.MerchantAccessDeniedException;
import com.platform.name.Buisness.Exceptions.User.UserNotFoundException;
import com.platform.name.Domain.Customer.Customer;
import com.platform.name.Domain.Customer.CustomerRR.CreateCustomerRequest;
import com.platform.name.Domain.Customer.CustomerRR.CustomerPageResponse;
import com.platform.name.Domain.Customer.CustomerRR.UpdateCustomerRequest;
import com.platform.name.Domain.Merchant.MembershipStatus;
import com.platform.name.Persistence.Entity.Customer.CustomerEntity;
import com.platform.name.Persistence.Entity.Customer.CustomerRepository;
import com.platform.name.Persistence.Entity.Merchant.Membership.MembershipRepository;
import com.platform.name.Persistence.Entity.UserEntity;
import com.platform.name.Persistence.Entity.UserRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class CustomerService {

    private static final int MAX_PAGE_SIZE = 100;

    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    private final CustomerRepository customerRepository;
    private final UserRepository userRepository;
    private final MembershipRepository membershipRepository;

    @Transactional
    public Customer createCustomer(Long merchantId, String authProviderId, CreateCustomerRequest request) {
        validateMerchantAccess(merchantId, authProviderId);

        if (request == null) {
            throw new InvalidCustomerRequestException("Customer request is required");
        }

        String name = normalizeRequiredName(request.name());
        String email = normalizeEmail(request.email());
        String phone = normalizeOptional(request.phone(), 40, "Customer phone");
        String notes = normalizeOptional(request.notes(), 2000, "Customer notes");

        Optional<CustomerEntity> existing = customerRepository.findByMerchantIdAndEmailIgnoreCase(merchantId, email);

        if (existing.isPresent()) {
            CustomerEntity customer = existing.get();

            if (customer.getDeletedAt() == null) {
                throw new CustomerAlreadyExistsException("A customer with this email already exists");
            }

            // Reuse the historical customer so previous orders remain linked.
            customer.setDeletedAt(null);
            customer.setName(name);
            customer.setEmail(email);
            customer.setPhone(phone);
            customer.setNotes(notes);

            return CustomerConverter.convertToCustomer(customerRepository.save(customer));
        }

        CustomerEntity customer = CustomerEntity.builder()
                        .merchantId(merchantId)
                        .name(name)
                        .email(email)
                        .phone(phone)
                        .notes(notes)
                        .orderCount(0L)
                        .build();

        return CustomerConverter.convertToCustomer(customerRepository.save(customer));
    }

    @Transactional(readOnly = true)
    public Customer getCustomer(Long merchantId, Long customerId, String authProviderId) {
        validateMerchantAccess(merchantId, authProviderId);

        return CustomerConverter.convertToCustomer(findActiveCustomer(merchantId, customerId));
    }

    @Transactional(readOnly = true)
    public CustomerPageResponse getCustomers(Long merchantId, String authProviderId, int page, int size, String search) {
        validateMerchantAccess(merchantId, authProviderId);
        validatePagination(page, size);

        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));

        String normalizedSearch = search == null ? "" : search.trim();

        Page<CustomerEntity> entities = normalizedSearch.isEmpty() ? customerRepository.findAllByMerchantIdAndDeletedAtIsNull(merchantId, pageable) : customerRepository
                        .searchActiveCustomers(merchantId, normalizedSearch, pageable);

        Page<Customer> customers =
                entities.map(
                        CustomerConverter::convertToCustomer
                );

        return CustomerPageResponse.from(customers);
    }

    @Transactional
    public Customer updateCustomer(Long merchantId, Long customerId, String authProviderId, UpdateCustomerRequest request) {
        validateMerchantAccess(merchantId, authProviderId);

        if (request == null) {
            throw new InvalidCustomerRequestException("Customer request is required");
        }

        CustomerEntity customer = findActiveCustomer(merchantId, customerId);

        if (request.name() != null) {
            customer.setName(normalizeRequiredName(request.name()));
        }

        if (request.email() != null) {
            String email = normalizeEmail(request.email());

            customerRepository.findByMerchantIdAndEmailIgnoreCase(merchantId, email)
                    .filter(existing -> !existing.getId().equals(customerId))
                    .ifPresent(existing -> {
                        throw new CustomerAlreadyExistsException("A customer with this email already exists");
                    });

            customer.setEmail(email);
        }

        if (request.phone() != null) {
            customer.setPhone(normalizeOptional(request.phone(), 40, "Customer phone"));
        }

        if (request.notes() != null) {
            customer.setNotes(normalizeOptional(request.notes(), 2000, "Customer notes"));
        }

        return CustomerConverter.convertToCustomer(customerRepository.save(customer));
    }

    @Transactional
    public void deleteCustomer(Long merchantId, Long customerId, String authProviderId) {
        validateMerchantAccess(merchantId, authProviderId);

        CustomerEntity customer = findActiveCustomer(merchantId, customerId);

        customer.setDeletedAt(Instant.now());
        customerRepository.save(customer);
    }

    @Transactional
    public CustomerEntity findOrCreateForOrder(Long merchantId, String name, String email, String phone) {
        String normalizedName = normalizeRequiredName(name);
        String normalizedEmail = normalizeEmail(email);
        String normalizedPhone = normalizeOptional(phone, 40, "Customer phone");

        CustomerEntity customer = customerRepository.findByMerchantIdAndEmailIgnoreCase(merchantId, normalizedEmail)
                        .orElseGet(() ->
                                CustomerEntity.builder()
                                        .merchantId(merchantId)
                                        .name(normalizedName)
                                        .email(normalizedEmail)
                                        .phone(normalizedPhone)
                                        .orderCount(0L)
                                        .build()
                        );

        customer.setDeletedAt(null);
        customer.setName(normalizedName);
        customer.setPhone(normalizedPhone);

        return customerRepository.save(customer);
    }

    @Transactional
    public void recordOrder(Long merchantId, Long customerId) {
        int affectedRows = customerRepository.incrementOrderCount(customerId, merchantId);

        if (affectedRows != 1) {
            throw new CustomerNotFoundException("Customer not found");
        }
    }

    private CustomerEntity findActiveCustomer(Long merchantId, Long customerId) {
        if (customerId == null || customerId <= 0) {
            throw new InvalidCustomerRequestException("A valid customer ID is required");
        }

        return customerRepository.findByIdAndMerchantIdAndDeletedAtIsNull(customerId, merchantId)
                .orElseThrow(() ->
                        new CustomerNotFoundException("Customer not found")
                );
    }

    private void validatePagination(int page, int size) {
        if (page < 0) {
            throw new InvalidCustomerRequestException("Page cannot be negative");
        }

        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new InvalidCustomerRequestException("Page size must be between 1 and " + MAX_PAGE_SIZE);
        }
    }

    private String normalizeRequiredName(String value) {
        if (value == null) {
            throw new InvalidCustomerRequestException("Customer name is required");
        }

        String normalized = value.trim();

        if (normalized.isEmpty()) {
            throw new InvalidCustomerRequestException("Customer name is required");
        }

        if (normalized.length() > 160) {
            throw new InvalidCustomerRequestException("Customer name cannot exceed 160 characters");
        }

        return normalized;
    }

    private String normalizeEmail(String value) {
        if (value == null) {
            throw new InvalidCustomerRequestException("Customer email is required");
        }

        String normalized = value.trim().toLowerCase(Locale.ROOT);

        if (normalized.isEmpty() || normalized.length() > 254 || !EMAIL_PATTERN.matcher(normalized).matches()) {
            throw new InvalidCustomerRequestException("A valid customer email is required");
        }

        return normalized;
    }

    private String normalizeOptional(String value, int maximumLength, String fieldName) {
        if (value == null) {
            return null;
        }

        String normalized = value.trim();

        if (normalized.isEmpty()) {
            return null;
        }

        if (normalized.length() > maximumLength) {
            throw new InvalidCustomerRequestException(fieldName + " cannot exceed " + maximumLength + " characters");
        }

        return normalized;
    }

    private void validateMerchantAccess(Long merchantId, String authProviderId) {
        UserEntity user = userRepository.findByAuthProviderId(authProviderId)
                        .orElseThrow(() -> new UserNotFoundException("User not found"));

        boolean hasAccess = membershipRepository.existsByUserIdAndMerchantIdAndStatus(user.getId(), merchantId, MembershipStatus.Active);

        if (!hasAccess) {
            throw new MerchantAccessDeniedException("You do not have access to this merchant");
        }
    }
}