package com.platform.name.Persistence.Entity.Product;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;

/** Stores the small, bounded per-variant image gallery as JSON in product_colors. */
@Converter
public class StringListJsonConverter implements AttributeConverter<List<String>, String> {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() { };

    @Override
    public String convertToDatabaseColumn(List<String> value) {
        try {
            return JSON.writeValueAsString(value == null ? List.of() : value);
        } catch (Exception exception) {
            throw new IllegalArgumentException("Unable to store variant images", exception);
        }
    }

    @Override
    public List<String> convertToEntityAttribute(String value) {
        if (value == null || value.isBlank()) return new ArrayList<>();
        try {
            List<String> decoded = JSON.readValue(value, STRING_LIST);
            return decoded == null ? new ArrayList<>() : new ArrayList<>(decoded);
        } catch (Exception exception) {
            throw new IllegalArgumentException("Unable to read variant images", exception);
        }
    }
}
