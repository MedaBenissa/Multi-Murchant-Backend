package com.platform.name.Buisness.Exceptions;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class MerchantNotFoundException extends ResponseStatusException {
    public MerchantNotFoundException(String errorMessage) {
        super(HttpStatus.BAD_REQUEST, errorMessage);
    }
}
