package com.platform.name.Controller;

import com.platform.name.Buisness.Security.PublicRateLimitException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

@RestControllerAdvice
public class PublicRateLimitExceptionHandler {
    @ExceptionHandler(PublicRateLimitException.class)
    public ResponseEntity<Map<String, String>> tooManyRequests(PublicRateLimitException exception) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.RETRY_AFTER, "60");
        return new ResponseEntity<>(Map.of("message", exception.getMessage()), headers, HttpStatus.TOO_MANY_REQUESTS);
    }
}
