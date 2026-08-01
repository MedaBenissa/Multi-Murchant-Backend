package com.platform.name.Domain.Store.StorefrontRR;

import com.platform.name.Domain.Store.Storefront;
import com.platform.name.Domain.Store.StorefrontPage;

import java.util.List;

public record StorefrontEditorResponse(
        Storefront storefront,
        List<StorefrontPage> pages,
        List<StorefrontProductResponse> products
) {
}