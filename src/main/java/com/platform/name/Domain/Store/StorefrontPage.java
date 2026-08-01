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
@AllArgsConstructor
@NoArgsConstructor
public class StorefrontPage {

    private Long id;

    private Long storefrontId;

    private StorefrontPageType pageType;

    private String slug;

    private String title;

    @Builder.Default
    private Map<String, Object> draftContent = new HashMap<>();

    private Map<String, Object> publishedContent;

    @Builder.Default
    private Integer schemaVersion = 1;

    private Instant publishedAt;

    private Instant createdAt;

    private Instant updatedAt;
}

