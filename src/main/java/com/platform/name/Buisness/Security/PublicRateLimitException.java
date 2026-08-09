package com.platform.name.Buisness.Security;

public class PublicRateLimitException extends RuntimeException {
    public PublicRateLimitException() {
        super("Too many requests. Please try again shortly.");
    }
}
