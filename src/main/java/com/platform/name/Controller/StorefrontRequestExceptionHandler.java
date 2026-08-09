package com.platform.name.Controller;

import com.platform.name.Buisness.Exceptions.Store.InvalidStorefrontRequestException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

/**
 * Storefront validation messages are intentional, safe guidance for the
 * authenticated merchant. Returning only these messages preserves the global
 * rule that unexpected server errors never disclose implementation details.
 */
@RestControllerAdvice
public class StorefrontRequestExceptionHandler {

    @ExceptionHandler(InvalidStorefrontRequestException.class)
    public ResponseEntity<Map<String, String>> handle(
            InvalidStorefrontRequestException exception
    ) {
        return ResponseEntity.status(exception.getStatusCode())
                .body(Map.of("message", exception.getReason()));
    }
}
