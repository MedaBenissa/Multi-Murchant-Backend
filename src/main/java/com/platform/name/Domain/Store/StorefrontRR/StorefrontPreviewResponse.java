package com.platform.name.Domain.Store.StorefrontRR;

import com.platform.name.Domain.Store.Storefront;
import com.platform.name.Domain.Store.StorefrontPage;

public record StorefrontPreviewResponse(
        Storefront storefront,
        StorefrontPage homePage
) {
}
