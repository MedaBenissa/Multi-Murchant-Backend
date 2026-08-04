package com.platform.name.Controller;

import com.platform.name.Buisness.Notification.MerchantNotificationService;
import com.platform.name.Domain.Notification.MerchantNotificationListResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RequiredArgsConstructor
@RestController
@RequestMapping("/api/v1/merchants/{merchantId}/notifications")
@CrossOrigin(origins = "http://localhost:5173")
public class MerchantNotificationController {
    private final MerchantNotificationService notificationService;

    @GetMapping
    public ResponseEntity<MerchantNotificationListResponse> getNotifications(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId,
            @RequestParam(defaultValue = "20") int limit
    ) {
        return ResponseEntity.ok(
                notificationService.getNotifications(
                        merchantId,
                        jwt.getSubject(),
                        limit
                )
        );
    }

    @PostMapping("/{notificationId}/read")
    public ResponseEntity<Void> markRead(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId,
            @PathVariable Long notificationId
    ) {
        notificationService.markRead(
                merchantId,
                notificationId,
                jwt.getSubject()
        );

        return ResponseEntity.noContent().build();
    }

    @PostMapping("/read-all")
    public ResponseEntity<Void> markAllRead(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long merchantId
    ) {
        notificationService.markAllRead(
                merchantId,
                jwt.getSubject()
        );

        return ResponseEntity.noContent().build();
    }
}
