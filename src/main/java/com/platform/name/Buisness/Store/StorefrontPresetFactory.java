package com.platform.name.Buisness.Store;

import com.platform.name.Domain.Store.StorefrontThemePreset;

import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class StorefrontPresetFactory {

    public Map<String, Object> createThemeSettings(
            StorefrontThemePreset themePreset
    ) {
        if (themePreset == null) {
            throw new IllegalArgumentException(
                    "Storefront theme preset is required"
            );
        }

        return switch (themePreset) {
            case ModernLight -> createTheme(
                    "light",
                    "#7C3AED",
                    "#0F172A",
                    "#FFFFFF",
                    "#F8FAFC",
                    "#0F172A",
                    "#64748B",
                    "Inter",
                    "Inter",
                    700,
                    "12px",
                    "comfortable",
                    "filled",
                    "rounded",
                    "modern",
                    "square"
            );

            case ModernDark -> createTheme(
                    "dark",
                    "#8B5CF6",
                    "#334155",
                    "#020617",
                    "#0F172A",
                    "#F8FAFC",
                    "#94A3B8",
                    "Inter",
                    "Inter",
                    700,
                    "12px",
                    "comfortable",
                    "filled",
                    "rounded",
                    "modern",
                    "square"
            );

            case MinimalLight -> createTheme(
                    "light",
                    "#111827",
                    "#6B7280",
                    "#FFFFFF",
                    "#F9FAFB",
                    "#111827",
                    "#6B7280",
                    "Inter",
                    "Inter",
                    600,
                    "4px",
                    "compact",
                    "outline",
                    "slightly-rounded",
                    "minimal",
                    "portrait"
            );

            case MinimalDark -> createTheme(
                    "dark",
                    "#F9FAFB",
                    "#9CA3AF",
                    "#030712",
                    "#111827",
                    "#F9FAFB",
                    "#9CA3AF",
                    "Inter",
                    "Inter",
                    600,
                    "4px",
                    "compact",
                    "outline",
                    "slightly-rounded",
                    "minimal",
                    "portrait"
            );

            case LuxuryLight -> createTheme(
                    "light",
                    "#9A7B4F",
                    "#292524",
                    "#FAF7F2",
                    "#FFFFFF",
                    "#292524",
                    "#78716C",
                    "Playfair Display",
                    "Inter",
                    600,
                    "2px",
                    "large",
                    "outline",
                    "square",
                    "editorial",
                    "portrait"
            );

            case LuxuryDark -> createTheme(
                    "dark",
                    "#C4A66A",
                    "#D6D3D1",
                    "#0C0A09",
                    "#1C1917",
                    "#FAFAF9",
                    "#A8A29E",
                    "Playfair Display",
                    "Inter",
                    600,
                    "2px",
                    "large",
                    "outline",
                    "square",
                    "editorial",
                    "portrait"
            );

            case BoldLight -> createTheme(
                    "light",
                    "#DC2626",
                    "#111827",
                    "#FFFFFF",
                    "#F3F4F6",
                    "#111827",
                    "#4B5563",
                    "Poppins",
                    "Inter",
                    800,
                    "0px",
                    "large",
                    "filled",
                    "square",
                    "bold",
                    "landscape"
            );

            case BoldDark -> createTheme(
                    "dark",
                    "#F43F5E",
                    "#F8FAFC",
                    "#09090B",
                    "#18181B",
                    "#FAFAFA",
                    "#A1A1AA",
                    "Poppins",
                    "Inter",
                    800,
                    "0px",
                    "large",
                    "filled",
                    "square",
                    "bold",
                    "landscape"
            );

            case FriendlyLight -> createTheme(
                    "light",
                    "#F97316",
                    "#0EA5E9",
                    "#FFF7ED",
                    "#FFFFFF",
                    "#1F2937",
                    "#6B7280",
                    "Poppins",
                    "Inter",
                    700,
                    "20px",
                    "comfortable",
                    "filled",
                    "pill",
                    "friendly",
                    "square"
            );

            case FriendlyDark -> createTheme(
                    "dark",
                    "#FB923C",
                    "#38BDF8",
                    "#0F172A",
                    "#1E293B",
                    "#F8FAFC",
                    "#94A3B8",
                    "Poppins",
                    "Inter",
                    700,
                    "20px",
                    "comfortable",
                    "filled",
                    "pill",
                    "friendly",
                    "square"
            );
        };
    }

    private Map<String, Object> createTheme(
            String mode,
            String primary,
            String secondary,
            String background,
            String surface,
            String text,
            String mutedText,
            String headingFont,
            String bodyFont,
            int headingWeight,
            String borderRadius,
            String sectionSpacing,
            String buttonStyle,
            String buttonShape,
            String productCardVariant,
            String productImageRatio
    ) {
        Map<String, Object> colors =
                new LinkedHashMap<>();

        colors.put("primary", primary);
        colors.put("secondary", secondary);
        colors.put("background", background);
        colors.put("surface", surface);
        colors.put("text", text);
        colors.put("mutedText", mutedText);

        Map<String, Object> typography =
                new LinkedHashMap<>();

        typography.put(
                "headingFont",
                headingFont
        );

        typography.put(
                "bodyFont",
                bodyFont
        );

        typography.put(
                "headingWeight",
                headingWeight
        );

        Map<String, Object> layout =
                new LinkedHashMap<>();

        layout.put(
                "contentWidth",
                "1280px"
        );

        layout.put(
                "borderRadius",
                borderRadius
        );

        layout.put(
                "sectionSpacing",
                sectionSpacing
        );

        Map<String, Object> buttons =
                new LinkedHashMap<>();

        buttons.put(
                "style",
                buttonStyle
        );

        buttons.put(
                "shape",
                buttonShape
        );

        Map<String, Object> productCards =
                new LinkedHashMap<>();

        productCards.put(
                "variant",
                productCardVariant
        );

        productCards.put(
                "imageRatio",
                productImageRatio
        );

        productCards.put(
                "showQuickAdd",
                true
        );

        Map<String, Object> settings =
                new LinkedHashMap<>();

        settings.put("mode", mode);
        settings.put("colors", colors);
        settings.put(
                "typography",
                typography
        );
        settings.put("layout", layout);
        settings.put("buttons", buttons);
        settings.put(
                "productCards",
                productCards
        );

        return settings;
    }
}
