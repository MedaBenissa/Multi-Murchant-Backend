package com.platform.name.Domain.Store.StorefrontRR;

import com.platform.name.Domain.Store.StorefrontPageType;

import java.util.List;
import java.util.Map;

public record SaveStorefrontDraftRequest(
        Map<String, Object> draftThemeSettings,
        List<PageDraft> pages
) {
    public record PageDraft(
            StorefrontPageType pageType,
            String slug,
            String title,
            Map<String, Object> draftContent
    ) {
    }
}
