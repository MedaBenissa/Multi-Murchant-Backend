package com.platform.shared;

import tools.jackson.databind.JsonNode;

@FunctionalInterface
public interface EventHandler {
    void accept(JsonNode event);
}
