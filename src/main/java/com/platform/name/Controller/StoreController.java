package com.platform.name.Controller;


import com.platform.name.Buisness.Store.StorefrontAssetService;
import com.platform.name.Buisness.Store.StorefrontService;
import com.platform.name.Domain.Store.Storefront;
import com.platform.name.Domain.Store.StorefrontRR.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/v1/merchants/{merchantId}/storefront")
@RequiredArgsConstructor
@CrossOrigin(origins = "http://localhost:5173")
public class StoreController {
    private final StorefrontService storefrontService;
    private final StorefrontAssetService storefrontAssetService;

    @PostMapping("/setup/start")
    public ResponseEntity<Storefront> startSetup(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId) {
        return ResponseEntity.ok(storefrontService.startSetup(merchantId, jwt.getSubject()));
    }

    @GetMapping
    public ResponseEntity<Storefront> getStorefront(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId) {
        return ResponseEntity.ok(storefrontService.getStorefront(merchantId, jwt.getSubject()));
    }

    @PatchMapping("/setup")
    public ResponseEntity<Storefront> updateSetupSelection(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId, @RequestBody UpdateStorefrontSetupRequest request) {
        return ResponseEntity.ok(storefrontService.updateSetupSelection(merchantId, jwt.getSubject(), request.layoutPreset(), request.themePreset()));
    }

    @PostMapping("/setup/complete")
    public ResponseEntity<Storefront> completeSetup(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId,
            @RequestBody(required = false) SaveStorefrontDraftRequest request
    ) {
        return ResponseEntity.ok(
                storefrontService.completeSetup(
                        merchantId,
                        jwt.getSubject(),
                        request
                )
        );
    }

    @PostMapping("/setup/restart")
    public ResponseEntity<Storefront> restartSetup(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId) {
        return ResponseEntity.ok(
                storefrontService.restartSetup(
                        merchantId,
                        jwt.getSubject()
                )
        );
    }

    @GetMapping("/preview")
    public ResponseEntity<StorefrontPreviewResponse> getPreview(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId) {
        return ResponseEntity.ok(storefrontService.getPreview(merchantId, jwt.getSubject()));
    }

    @GetMapping("/editor")
    public ResponseEntity<StorefrontEditorResponse> getEditor(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId) {
        return ResponseEntity.ok(storefrontService.getEditor(merchantId, jwt.getSubject()));
    }

    @PutMapping("/draft")
    public ResponseEntity<StorefrontEditorResponse> saveDraft(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId, @RequestBody SaveStorefrontDraftRequest request) {
        return ResponseEntity.ok(storefrontService.saveDraft(merchantId, jwt.getSubject(), request)
        );
    }

    @PostMapping("/publish")
    public ResponseEntity<Storefront> publish(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId) {
        return ResponseEntity.ok(storefrontService.publish(merchantId, jwt.getSubject()));
    }

    @PostMapping("/unpublish")
    public ResponseEntity<Storefront> unpublish(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId) {
        return ResponseEntity.ok(storefrontService.unpublish(merchantId, jwt.getSubject()));
    }

    @PostMapping(
            value = "/assets/images",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public ResponseEntity<UploadStorefrontImageResponse> uploadImage(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId,
            @RequestPart("file") MultipartFile file
    ) {
        StorefrontAssetService.UploadedStorefrontImage result =
                storefrontAssetService.uploadImage(
                        merchantId,
                        jwt.getSubject(),
                        file
                );

        return ResponseEntity.ok(
                new UploadStorefrontImageResponse(
                        result.url(),
                        result.width(),
                        result.height()
                )
        );
    }

    @GetMapping("/products")
    public ResponseEntity<List<StorefrontProductResponse>> getStorefrontProducts(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId) {
        return ResponseEntity.ok(storefrontService.getStorefrontProducts(merchantId, jwt.getSubject())
        );
    }

    public record UploadStorefrontImageResponse(
            String url,
            Integer width,
            Integer height
    ) {
    }

}