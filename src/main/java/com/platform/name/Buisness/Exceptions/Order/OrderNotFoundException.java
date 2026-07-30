package com.platform.name.Buisness.Exceptions.Order;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class OrderNotFoundException extends ResponseStatusException {
    public OrderNotFoundException(String message) {
        super(HttpStatus.BAD_REQUEST, message);
    }
}
