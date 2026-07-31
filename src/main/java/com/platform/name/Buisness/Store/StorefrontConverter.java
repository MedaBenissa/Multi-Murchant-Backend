package com.platform.name.Buisness.Store;

import com.platform.name.Domain.Store.Storefront;
import com.platform.name.Persistence.Entity.Store.StorefrontEntity;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class StorefrontConverter {

    public Storefront convertToStorefront(
            StorefrontEntity entity
    ) {
        if (entity == null) {
            return null;
        }

        return Storefront.builder()
                .id(entity.getId())
                .merchantId(entity.getMerchantId())
                .status(entity.getStatus())
                .setupStatus(entity.getSetupStatus())
                .layoutPreset(entity.getLayoutPreset())
                .themePreset(entity.getThemePreset())
                .draftThemeSettings(
                        copyOrEmpty(
                                entity.getDraftThemeSettings()
                        )
                )
                .publishedThemeSettings(
                        copyOrNull(
                                entity.getPublishedThemeSettings()
                        )
                )
                .schemaVersion(entity.getSchemaVersion())
                .setupCompletedAt(
                        entity.getSetupCompletedAt()
                )
                .publishedAt(entity.getPublishedAt())
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }

    private Map<String, Object> copyOrEmpty(
            Map<String, Object> source
    ) {
        return source == null
                ? new LinkedHashMap<>()
                : new LinkedHashMap<>(source);
    }

    private Map<String, Object> copyOrNull(
            Map<String, Object> source
    ) {
        return source == null
                ? null
                : new LinkedHashMap<>(source);
    }
}