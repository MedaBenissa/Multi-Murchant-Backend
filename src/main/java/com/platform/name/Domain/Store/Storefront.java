package com.platform.name.Domain.Store;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Storefront {

    private Long id;
    private Long merchantId;
    @Builder.Default
    private StorefrontStatus status = StorefrontStatus.Draft;
    @Builder.Default
    private StorefrontSetupStatus setupStatus = StorefrontSetupStatus.InProgress;
    private StorefrontLayoutPreset layoutPreset;
    private StorefrontThemePreset themePreset;
    @Builder.Default
    private Map<String, Object> draftThemeSettings = new HashMap<>();

    private Map<String, Object> publishedThemeSettings;
    @Builder.Default
    private Integer schemaVersion = 1;
    private Instant setupCompletedAt;
    private Instant publishedAt;
    private Instant createdAt;
    private Instant updatedAt;
}