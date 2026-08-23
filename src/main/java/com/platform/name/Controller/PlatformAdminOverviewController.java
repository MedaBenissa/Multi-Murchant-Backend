package com.platform.name.Controller;

import com.platform.name.Buisness.PlatformAdmin.PlatformAdminOverviewService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Platform-only operational health endpoint. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/platform-admin/overview")
@PreAuthorize("isAuthenticated()")
public class PlatformAdminOverviewController {
    private final PlatformAdminOverviewService overviewService;

    @GetMapping
    public ResponseEntity<PlatformAdminOverviewService.OverviewResponse> overview(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(overviewService.getOverview(jwt.getSubject(), page, size));
    }
}
