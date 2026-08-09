package com.platform.name.Integration.ErpNext.EzonePay;

import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

final class EzonePayJson {
    private EzonePayJson() {
    }

    static JsonNode unwrap(JsonNode root) {
        if (root == null || root.isNull() || root.isMissingNode()) return root;
        for (String field : new String[]{"data", "Data", "result", "Result", "value", "Value"}) {
            JsonNode child = root.get(field);
            if (child != null && !child.isNull() && !child.isMissingNode()) return child;
        }
        return root;
    }

    static List<JsonNode> items(JsonNode root) {
        JsonNode value = unwrap(root);
        if (value == null || value.isNull() || value.isMissingNode()) return List.of();
        if (value.isArray()) {
            List<JsonNode> result = new ArrayList<>();
            value.forEach(result::add);
            return result;
        }
        for (String field : new String[]{"items", "Items", "content", "Content", "transactions", "Transactions"}) {
            JsonNode list = value.get(field);
            if (list != null && list.isArray()) {
                List<JsonNode> result = new ArrayList<>();
                list.forEach(result::add);
                return result;
            }
        }
        return List.of();
    }

    static String text(JsonNode node, String... fields) {
        if (node == null || node.isNull() || node.isMissingNode()) return null;
        for (String field : fields) {
            JsonNode value = node.get(field);
            if (value == null || value.isNull() || value.isMissingNode()) continue;
            String result = value.isTextual() ? value.asText() : value.isNumber() ? value.toString() : null;
            if (result != null && !result.isBlank()) return result.trim();
        }
        return null;
    }

    static Long longValue(JsonNode node, String... fields) {
        if (node == null || node.isNull() || node.isMissingNode()) return null;
        for (String field : fields) {
            JsonNode value = node.get(field);
            if (value == null || value.isNull() || value.isMissingNode()) continue;
            if (value.isIntegralNumber()) return value.asLong();
            if (value.isTextual()) {
                try {
                    return Long.parseLong(value.asText().trim());
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return null;
    }

    static Integer intValue(JsonNode node, String... fields) {
        Long value = longValue(node, fields);
        if (value == null || value > Integer.MAX_VALUE || value < Integer.MIN_VALUE) return null;
        return value.intValue();
    }

    static BigDecimal decimal(JsonNode node, String... fields) {
        if (node == null || node.isNull() || node.isMissingNode()) return null;
        for (String field : fields) {
            JsonNode value = node.get(field);
            if (value == null || value.isNull() || value.isMissingNode()) continue;
            try {
                if (value.isNumber()) return value.decimalValue();
                if (value.isTextual()) return new BigDecimal(value.asText().trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return null;
    }

    static Boolean bool(JsonNode node, String... fields) {
        if (node == null || node.isNull() || node.isMissingNode()) return null;
        for (String field : fields) {
            JsonNode value = node.get(field);
            if (value == null || value.isNull() || value.isMissingNode()) continue;
            if (value.isBoolean()) return value.asBoolean();
            if (value.isTextual()) {
                String text = value.asText().trim();
                if (text.equalsIgnoreCase("true")) return true;
                if (text.equalsIgnoreCase("false")) return false;
            }
        }
        return null;
    }

    static Instant instant(JsonNode node, String... fields) {
        String value = text(node, fields);
        if (value == null) return null;
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException ignored) {
            return null;
        }
    }
}
