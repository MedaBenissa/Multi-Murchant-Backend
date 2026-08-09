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
        assertThrows(ErpNextIntegrationException.class, () -> validator.normalizeAndValidate("https://100.64.0.1"));
        assertThrows(ErpNextIntegrationException.class, () -> validator.normalizeAndValidate("https://192.0.2.1"));
        assertThrows(ErpNextIntegrationException.class, () -> validator.normalizeAndValidate("https://198.18.0.1"));
        assertThrows(ErpNextIntegrationException.class, () -> validator.normalizeAndValidate("https://[fc00::1]"));
        assertThrows(ErpNextIntegrationException.class, () -> validator.normalizeAndValidate("https://[2001:db8::1]"));
    }
}
