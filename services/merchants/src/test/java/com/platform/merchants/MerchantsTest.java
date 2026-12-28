package com.platform.merchants;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MerchantsTest {
    @Test void shopIsAddressableAndHasOneCurrency() {
        assertDoesNotThrow(() -> new Merchants.Shop("shop-1","One","EUR"));
        assertThrows(IllegalArgumentException.class, () -> new Merchants.Shop("../","One","EUR"));
        assertThrows(IllegalArgumentException.class, () -> new Merchants.Shop("shop-1","One","eu"));
    }
}
