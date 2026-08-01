package com.platform.name.Controller;

import com.platform.name.Buisness.Customer.CustomerService;
import com.platform.name.Domain.Customer.Customer;
import com.platform.name.Domain.Customer.CustomerRR.CreateCustomerRequest;
import com.platform.name.Domain.Customer.CustomerRR.CustomerPageResponse;
import com.platform.name.Domain.Customer.CustomerRR.UpdateCustomerRequest;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/merchants/{merchantId}/customers")
@RequiredArgsConstructor
@CrossOrigin(origins = "http://localhost:5173")
public class CustomerController {

    private final CustomerService customerService;

    @PostMapping
    public ResponseEntity<Customer> createCustomer(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId, @RequestBody CreateCustomerRequest request) {
        Customer customer = customerService.createCustomer(merchantId, jwt.getSubject(), request);

        return ResponseEntity.status(HttpStatus.CREATED).body(customer);
    }

    @GetMapping("/{customerId}")
    public ResponseEntity<Customer> getCustomer(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId, @PathVariable Long customerId) {
        return ResponseEntity.ok(customerService.getCustomer(merchantId, customerId, jwt.getSubject())
        );
    }

    @GetMapping
    public ResponseEntity<CustomerPageResponse> getCustomers(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size, @RequestParam(required = false) String search) {
        return ResponseEntity.ok(customerService.getCustomers(merchantId, jwt.getSubject(), page, size, search)
        );
    }

    @PatchMapping("/{customerId}")
    public ResponseEntity<Customer> updateCustomer(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId, @PathVariable Long customerId, @RequestBody UpdateCustomerRequest request) {
        return ResponseEntity.ok(customerService.updateCustomer(merchantId, customerId, jwt.getSubject(), request));
    }

    @DeleteMapping("/{customerId}")
    public ResponseEntity<Void> deleteCustomer(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId, @PathVariable Long customerId) {
        customerService.deleteCustomer(merchantId, customerId, jwt.getSubject());

        return ResponseEntity.noContent().build();
    }
}