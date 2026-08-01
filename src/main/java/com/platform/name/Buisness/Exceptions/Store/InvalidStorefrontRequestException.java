package com.platform.name.Buisness.Exceptions.Store;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class InvalidStorefrontRequestException extends ResponseStatusException {
    public InvalidStorefrontRequestException(String message) {
        super(HttpStatus.BAD_REQUEST, message);
    }
}
