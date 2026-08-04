package com.platform.name.Domain.Integration.ErpNext.DarbAssabil.RR;

import tools.jackson.databind.JsonNode;

public record DarbAssabilApiResponse(
        boolean status,
        JsonNode data,
        JsonNode messages,
        JsonNode metadata
) {
}
