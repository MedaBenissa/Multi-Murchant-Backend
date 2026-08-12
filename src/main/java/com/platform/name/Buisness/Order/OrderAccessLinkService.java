package com.platform.name.Buisness.Order;

import com.platform.name.Buisness.ProductService.Digital.DigitalProductCodeCipher;
import com.platform.name.Config.CustomerDelivery.CustomerDeliveryProperties;
import com.platform.name.Persistence.Entity.Order.OrderEntity;
import org.springframework.stereotype.Service;

import java.time.Instant;

/** Issues an additional opaque customer link without invalidating the checkout link already in use. */
@Service
public class OrderAccessLinkService {
    private final DigitalProductCodeCipher cipher;
    private final CustomerDeliveryProperties properties;

    public OrderAccessLinkService(DigitalProductCodeCipher cipher, CustomerDeliveryProperties properties) {
        this.cipher = cipher;
        this.properties = properties;
    }

    public String issue(OrderEntity order) {
        String token = cipher.newPublicToken();
        // The original public-access token can still be open in the customer's browser after
        // checkout or a hosted-payment redirect. Keep it valid and use the separately stored
        // delivery-link slot for lifecycle email instead.
        order.setDigitalDeliveryAccessTokenHash(cipher.sha256(token));
        order.setDigitalDeliveryAccessTokenExpiresAt(Instant.now().plus(properties.getAccessLinkTtl()));
        return token;
    }
}
