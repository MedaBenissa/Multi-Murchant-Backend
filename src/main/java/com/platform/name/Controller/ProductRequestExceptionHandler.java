package com.platform.name.Controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

/**
 * Product validation failures are safe, merchant-facing messages. Returning a
 * 400 lets the dashboard show a useful translated validation error instead of
 * treating an invalid product form as a server failure.
 */
@RestControllerAdvice(assignableTypes = {
        ProductController.class,
        DigitalProductCodeController.class,
        ProductImageController.class
})
public class ProductRequestExceptionHandler {

    @ExceptionHandler({IllegalArgumentException.class, IllegalStateException.class})
    public ResponseEntity<Map<String, String>> handleBadRequest(RuntimeException exception) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Map.of("message", exception.getMessage()));
    }
}
