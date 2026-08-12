package com.platform.name.Buisness.Exceptions.Store;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** A safe, user-facing failure for the Cloudflare for SaaS control plane. */
public class StorefrontDomainProviderException extends ResponseStatusException {
    public StorefrontDomainProviderException(HttpStatus status, String message) {
        super(status, message);
    }
}
