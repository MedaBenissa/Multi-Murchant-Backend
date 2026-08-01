package com.platform.name.Buisness.Exceptions.Store;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class StorefrontNotFoundException extends ResponseStatusException {
    public StorefrontNotFoundException(String message) {
        super(HttpStatus.NOT_FOUND, message);
    }
}
