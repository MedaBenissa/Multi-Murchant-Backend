package com.platform.name.Buisness.Exceptions.Merchant;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class MerchantAlreadyExistsException extends ResponseStatusException {
    public MerchantAlreadyExistsException(String errorMessage) {
        super(HttpStatus.BAD_REQUEST, errorMessage);
    }
}
