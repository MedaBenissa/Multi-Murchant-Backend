package com.platform.name.Buisness.Exceptions.Customer;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class CustomerAlreadyExistsException extends ResponseStatusException {
    public CustomerAlreadyExistsException(String message) {
        super(HttpStatus.BAD_REQUEST, message);
    }
}
