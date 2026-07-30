package com.platform.name.Buisness.Exceptions.Merchant;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class MerchantAccessDeniedException extends ResponseStatusException {
    public MerchantAccessDeniedException(String message) {
        super(HttpStatus.FORBIDDEN, message);
    }
}
