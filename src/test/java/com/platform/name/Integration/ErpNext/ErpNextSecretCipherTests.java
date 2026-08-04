package com.platform.name.Integration.ErpNext;

import com.platform.name.Buisness.Exceptions.Integration.ErpNextIntegrationException;
import com.platform.name.Config.ErpNext.ErpNextIntegrationProperties;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ErpNextSecretCipherTests {
    @Test
    void encryptsWithRandomNoncesAndRequiresMatchingAssociatedData() {
        ErpNextIntegrationProperties properties = new ErpNextIntegrationProperties();
        properties.setEncryptionKey(Base64.getEncoder().encodeToString(
                "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8)
        ));
        ErpNextSecretCipher cipher = new ErpNextSecretCipher(properties);

        String first = cipher.encrypt("access-token", "erpnext:42:access-token");
        String second = cipher.encrypt("access-token", "erpnext:42:access-token");

        assertNotEquals(first, second);
        assertEquals("access-token", cipher.decrypt(first, "erpnext:42:access-token"));
        assertThrows(
                ErpNextIntegrationException.class,
                () -> cipher.decrypt(first, "erpnext:43:access-token")
        );
    }

    @Test
    void refusesToEncryptWithoutAConfiguredMasterKey() {
        ErpNextSecretCipher cipher = new ErpNextSecretCipher(new ErpNextIntegrationProperties());

        assertThrows(
                ErpNextIntegrationException.class,
                () -> cipher.encrypt("access-token", "erpnext:42:access-token")
        );
    }
}
