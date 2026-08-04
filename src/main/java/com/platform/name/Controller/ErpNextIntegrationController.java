package com.platform.name.Controller;

import com.platform.name.Domain.Integration.ErpNext.RR.CompleteErpNextOAuthRequest;
import com.platform.name.Domain.Integration.ErpNext.RR.ErpNextConnectionResponse;
import com.platform.name.Domain.Integration.ErpNext.RR.ErpNextProductPreviewResponse;
import com.platform.name.Domain.Integration.ErpNext.RR.ErpNextOrderSyncResponse;
import com.platform.name.Domain.Integration.ErpNext.RR.ImportErpNextProductsRequest;
import com.platform.name.Domain.Integration.ErpNext.RR.ImportErpNextProductsResponse;
import com.platform.name.Domain.Integration.ErpNext.RR.ErpNextConfigurationOptionsResponse;
import com.platform.name.Domain.Integration.ErpNext.RR.UpdateErpNextConfigurationRequest;
import com.platform.name.Domain.Integration.ErpNext.RR.StartErpNextOAuthRequest;
import com.platform.name.Domain.Integration.ErpNext.RR.StartErpNextOAuthResponse;
import com.platform.name.Integration.ErpNext.ErpNextOAuthService;
import com.platform.name.Integration.ErpNext.ErpNextProductPreviewService;
import com.platform.name.Integration.ErpNext.ErpNextProductSyncService;
import com.platform.name.Integration.ErpNext.ErpNextOrderSyncService;
import com.platform.name.Integration.ErpNext.ErpNextConfigurationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/merchants/{merchantId}/integrations/erpnext")
@RequiredArgsConstructor
@CrossOrigin(origins = "http://localhost:5173")
public class ErpNextIntegrationController {
    private final ErpNextOAuthService oauthService;
    private final ErpNextProductPreviewService productPreviewService;
    private final ErpNextProductSyncService productSyncService;
    private final ErpNextOrderSyncService orderSyncService;
    private final ErpNextConfigurationService configurationService;

    @PostMapping("/oauth/start")
    public ResponseEntity<StartErpNextOAuthResponse> startOAuth(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId,
            @Valid @RequestBody StartErpNextOAuthRequest request
    ) {
        return ResponseEntity.ok(oauthService.start(merchantId, jwt.getSubject(), request));
    }

    @PostMapping("/oauth/complete")
    public ResponseEntity<ErpNextConnectionResponse> completeOAuth(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId,
            @Valid @RequestBody CompleteErpNextOAuthRequest request
    ) {
        return ResponseEntity.ok(oauthService.complete(merchantId, jwt.getSubject(), request));
    }

    @GetMapping("/connection")
    public ResponseEntity<ErpNextConnectionResponse> getConnection(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId
    ) {
        return ResponseEntity.ok(oauthService.getConnection(merchantId, jwt.getSubject()));
    }

    @DeleteMapping("/connection")
    public ResponseEntity<Void> disconnect(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId
    ) {
        oauthService.disconnect(merchantId, jwt.getSubject());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/products/preview")
    public ResponseEntity<ErpNextProductPreviewResponse> previewProducts(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId,
            @RequestParam(defaultValue = "0") int offset,
            @RequestParam(defaultValue = "50") int limit
    ) {
        return ResponseEntity.ok(productPreviewService.preview(
                merchantId,
                jwt.getSubject(),
                offset,
                limit
        ));
    }

    @PostMapping("/products/import")
    public ResponseEntity<ImportErpNextProductsResponse> importProducts(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId,
            @Valid @RequestBody ImportErpNextProductsRequest request
    ) {
        return ResponseEntity.ok(productSyncService.importProducts(
                merchantId,
                jwt.getSubject(),
                request
        ));
    }

    @GetMapping("/configuration/options")
    public ResponseEntity<ErpNextConfigurationOptionsResponse> getConfigurationOptions(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId
    ) {
        return ResponseEntity.ok(configurationService.options(merchantId, jwt.getSubject()));
    }

    @PutMapping("/configuration")
    public ResponseEntity<ErpNextConnectionResponse> updateConfiguration(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId,
            @Valid @RequestBody UpdateErpNextConfigurationRequest request
    ) {
        return ResponseEntity.ok(configurationService.update(merchantId, jwt.getSubject(), request));
    }

    @GetMapping("/orders/{orderId}/sync")
    public ResponseEntity<ErpNextOrderSyncResponse> getOrderSync(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId,
            @PathVariable Long orderId
    ) {
        return ResponseEntity.ok(orderSyncService.status(merchantId, orderId, jwt.getSubject()));
    }

    @PostMapping("/orders/{orderId}/sync/retry")
    public ResponseEntity<ErpNextOrderSyncResponse> retryOrderSync(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId,
            @PathVariable Long orderId
    ) {
        return ResponseEntity.ok(orderSyncService.retry(merchantId, orderId, jwt.getSubject()));
    }
}
