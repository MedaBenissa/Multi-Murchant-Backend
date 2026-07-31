package com.platform.name.Buisness.Store;

import com.platform.name.Domain.Store.StorefrontPage;

import com.platform.name.Persistence.Entity.Store.page.StorefrontPageEntity;
import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

@Component
@RequiredArgsConstructor
public class StorefrontPageConverter {

    private final ObjectMapper objectMapper;

    public StorefrontPage convertToStorefrontPage(StorefrontPageEntity entity) {
        Objects.requireNonNull(entity, "Storefront page entity cannot be null");

        return StorefrontPage.builder()
                .id(entity.getId())
                .storefrontId(entity.getStorefrontId())
                .pageType(entity.getPageType())
                .slug(entity.getSlug())
                .title(entity.getTitle())
                .draftContent(deepCopyOrEmpty(entity.getDraftContent()))
                .publishedContent(deepCopyNullable(entity.getPublishedContent()))
                .schemaVersion(entity.getSchemaVersion())
                .publishedAt(entity.getPublishedAt())
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }

    public StorefrontPageEntity convertToEntity(StorefrontPage storefrontPage) {
        Objects.requireNonNull(storefrontPage, "Storefront page cannot be null");

        return StorefrontPageEntity.builder()
                .id(storefrontPage.getId())
                .storefrontId(storefrontPage.getStorefrontId())
                .pageType(storefrontPage.getPageType())
                .slug(storefrontPage.getSlug())
                .title(storefrontPage.getTitle())
                .draftContent(deepCopyOrEmpty(storefrontPage.getDraftContent()))
                .publishedContent(deepCopyNullable(storefrontPage.getPublishedContent()))
                .schemaVersion(storefrontPage.getSchemaVersion())
                .publishedAt(storefrontPage.getPublishedAt())
                .createdAt(storefrontPage.getCreatedAt())
                .updatedAt(storefrontPage.getUpdatedAt())
                .build();
    }

    private Map<String, Object> deepCopyOrEmpty(Map<String, Object> source) {
        if (source == null) {
            return new LinkedHashMap<>();
        }

        return deepCopy(source);
    }

    private Map<String, Object> deepCopyNullable(Map<String, Object> source) {
        if (source == null) {
            return null;
        }

        return deepCopy(source);
    }

    private Map<String, Object> deepCopy(Map<String, Object> source) {
        return objectMapper.convertValue(source, new TypeReference<LinkedHashMap<String, Object>>() {});
    }
}
