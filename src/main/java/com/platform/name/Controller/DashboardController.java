package com.platform.name.Controller;


import com.platform.name.Buisness.Dashboard.DashboardService;
import com.platform.name.Domain.Dashboard.DashboardSummaryResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/merchants/{merchantId}/dashboard")
@CrossOrigin(origins = "http://localhost:5173")
public class DashboardController {
    private final DashboardService dashboardService;

    @GetMapping("/summary")
    public ResponseEntity<DashboardSummaryResponse> getSummary(@AuthenticationPrincipal Jwt jwt, @PathVariable Long merchantId, @RequestParam(defaultValue = "30") int days) {
        return ResponseEntity.ok(dashboardService.getSummary(merchantId, jwt.getSubject(), days));
    }
}
