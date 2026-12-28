package com.platform.shared;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.*;
import tools.jackson.databind.ObjectMapper;

@Component
public class Events {
    private final JdbcTemplate db;
    private final ObjectMapper json;

    public Events(JdbcTemplate db, ObjectMapper json) {
        this.db = db;
        this.json = json;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void send(String type, UUID correlation, Map<String, ?> data, String... destinations) {
        UUID id = UUID.randomUUID();
        var body = json.writeValueAsString(Map.of("eventId",id,"type",type,
                "correlationId",correlation,"data",data));
        db.batchUpdate("insert into event_outbox(event_id,target,correlation_id,payload) values (?,?,?,?)",
                Arrays.stream(destinations).map(d -> new Object[]{id,d,correlation,body}).toList());
    }
}
