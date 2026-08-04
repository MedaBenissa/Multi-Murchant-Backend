package com.platform.name.Buisness.Exceptions.Integration;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class DarbAssabilIntegrationException extends ResponseStatusException {
    private final String errorCode;

    public DarbAssabilIntegrationException(HttpStatus status, String errorCode, String message) {
        super(status, message);
        this.errorCode = errorCode;
    }

    public String getErrorCode() {
        return errorCode;
    }
}
