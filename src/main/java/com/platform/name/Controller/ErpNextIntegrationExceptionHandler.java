package com.platform.name.Controller;

import com.platform.name.Buisness.Exceptions.Integration.ErpNextIntegrationException;
import com.platform.name.Domain.Integration.ErpNext.RR.ErpNextErrorResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;

@RestControllerAdvice(assignableTypes = ErpNextIntegrationController.class)
public class ErpNextIntegrationExceptionHandler {
    @ExceptionHandler(ErpNextIntegrationException.class)
    public ResponseEntity<ErpNextErrorResponse> handleIntegrationFailure(
            ErpNextIntegrationException exception
    ) {
        HttpStatus status = HttpStatus.resolve(exception.getStatusCode().value());
        if (status == null) {
            status = HttpStatus.INTERNAL_SERVER_ERROR;
        }

        return ResponseEntity.status(status).body(new ErpNextErrorResponse(
                exception.getErrorCode(),
                exception.getReason(),
                status.value(),
                Instant.now()
        ));
    }
}
