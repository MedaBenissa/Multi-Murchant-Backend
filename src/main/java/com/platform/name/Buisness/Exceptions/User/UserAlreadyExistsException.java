package com.platform.name.Buisness.Exceptions.User;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class UserAlreadyExistsException extends ResponseStatusException {
    public UserAlreadyExistsException(String errorMessage) {
        super(HttpStatus.BAD_REQUEST, errorMessage);
    }
}
