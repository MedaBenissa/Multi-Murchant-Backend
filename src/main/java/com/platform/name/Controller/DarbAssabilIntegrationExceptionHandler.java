package com.platform.name.Controller;

import com.platform.name.Buisness.Exceptions.Integration.DarbAssabilIntegrationException;
import com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR.DarbAssabilErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice(assignableTypes = DarbAssabilIntegrationController.class)
public class DarbAssabilIntegrationExceptionHandler {

    @ExceptionHandler(DarbAssabilIntegrationException.class)
    public ResponseEntity<Map<String, Object>> handleDarbAssabilFailure(
            DarbAssabilIntegrationException exception,
            HttpServletRequest request
    ) {
        HttpStatus status =
                HttpStatus.resolve(exception.getStatusCode().value());

        if (status == null) {
            status = HttpStatus.INTERNAL_SERVER_ERROR;
        }

        String message = exception.getReason();
        if (message == null || message.isBlank()) {
            message = "Darb Assabil could not complete the request";
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", Instant.now());
        body.put("status", status.value());
        body.put("error", status.getReasonPhrase());
        body.put("code", exception.getErrorCode());
        body.put("message", message);
        body.put("path", request.getRequestURI());

        return ResponseEntity.status(status).body(body);
    }
}