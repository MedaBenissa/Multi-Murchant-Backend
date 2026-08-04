package com.platform.name.Integration.ErpNext;

import com.platform.name.Persistence.Entity.Product.ProductEntity;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

final class ErpNextProductSnapshot {
    private ErpNextProductSnapshot() {
    }

    static String platform(ProductEntity product) {
        return hash(String.join("\u001f",
                normalize(product.getName()),
                normalize(product.getDescription()),
                money(product.getPrice())
        ));
    }

    static String remote(ErpNextRemoteProduct product) {
        return hash(String.join("\u001f",
                normalize(product.itemName()),
                normalize(product.description()),
                money(product.standardRate())
        ));
    }

    private static String money(BigDecimal value) {
        return value == null ? "0.00" : value.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim();
    }

    private static String hash(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }
}
