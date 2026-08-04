package com.platform.name.Integration.ErpNext;

import com.platform.name.Buisness.Exceptions.Integration.ErpNextIntegrationException;
import com.platform.name.Config.ErpNext.ErpNextIntegrationProperties;
import org.junit.jupiter.api.Test;

import java.net.URI;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ErpNextSiteValidatorTests {
    private final ErpNextIntegrationProperties properties = new ErpNextIntegrationProperties();
    private final ErpNextSiteValidator validator = new ErpNextSiteValidator(properties);

    @Test
    void acceptsOnlyNormalizedPublicHttpsOrigins() {
        URI result = validator.normalizeAndValidate("https://8.8.8.8/");
        assertEquals("https://8.8.8.8", result.toString());
    }

    @Test
    void rejectsHttpCredentialsPathsAndPrivateNetworks() {
        assertThrows(
                ErpNextIntegrationException.class,
                () -> validator.normalizeAndValidate("http://erp.example.com")
        );
        assertThrows(
                ErpNextIntegrationException.class,
                () -> validator.normalizeAndValidate("https://user:password@erp.example.com")
        );
        assertThrows(
                ErpNextIntegrationException.class,
                () -> validator.normalizeAndValidate("https://erp.example.com/api/resource/Item")
        );
        assertThrows(
                ErpNextIntegrationException.class,
                () -> validator.normalizeAndValidate("https://127.0.0.1")
        );
        assertThrows(
                ErpNextIntegrationException.class,
                () -> validator.normalizeAndValidate("https://169.254.169.254")
        );
    }
}
