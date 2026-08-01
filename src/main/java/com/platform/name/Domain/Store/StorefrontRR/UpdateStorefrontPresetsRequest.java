package com.platform.name.Domain.Store.StorefrontRR;


import com.platform.name.Domain.Store.StorefrontLayoutPreset;
import com.platform.name.Domain.Store.StorefrontThemePreset;

public record UpdateStorefrontPresetsRequest(
        StorefrontLayoutPreset layoutPreset,
        StorefrontThemePreset themePreset
) {
}

