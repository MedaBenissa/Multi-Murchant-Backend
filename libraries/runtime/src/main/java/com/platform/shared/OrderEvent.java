package com.platform.shared;

import java.math.BigDecimal;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/** Published contract. Validation failures follow the same retry/dead-letter path as handler failures. */
public record OrderEvent(String type,UUID operation,long merchant,long order,BigDecimal amount,String currency) {
    public static OrderEvent read(JsonNode body) {
        var data=body.path("data");
        long merchant=data.path("merchantId").asLong(0);
        long order=data.path("orderId").asLong(0);
        if (merchant<1 || order<1) throw new IllegalArgumentException("Invalid order reference");
        return new OrderEvent(body.path("type").asString(""),
                UUID.fromString(body.path("correlationId").asString("")),merchant,order,
                data.path("amount").isNumber()?data.get("amount").decimalValue():null,
                data.path("currency").asString(""));
    }
}
