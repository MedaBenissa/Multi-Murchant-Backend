package com.platform.name.Controller;

import com.platform.name.Buisness.Store.Public.PublicStorefrontService;

import com.platform.name.Domain.Store.Public.PublicStorefrontResponse;
import lombok.RequiredArgsConstructor;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.concurrent.TimeUnit;

@RestController
@RequestMapping("/api/public/storefronts")
@RequiredArgsConstructor
@CrossOrigin(origins = "http://localhost:5173")
public class PublicStorefrontController {

    private final PublicStorefrontService publicStorefrontService;

    @GetMapping("/{merchantSlug}")
    public ResponseEntity<PublicStorefrontResponse> getPublishedStorefront(@PathVariable String merchantSlug) {
        PublicStorefrontResponse response = publicStorefrontService.getPublishedStorefront(merchantSlug);

        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(30, TimeUnit.SECONDS).cachePublic())
                .body(response);
    }
}