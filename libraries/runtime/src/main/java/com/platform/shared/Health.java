package com.platform.shared;

import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
class Health {
    private final JdbcTemplate db;
    private final Delivery delivery;

    Health(JdbcTemplate db, Delivery delivery) {
        this.db = db;
        this.delivery = delivery;
    }

    @GetMapping("/api/v1/monitor")
    Map<String,Object> monitor() {
        return Map.of("broker",delivery.status(), "deadLetters",delivery.deadLetters(),
                "unsent",db.queryForMap("""
                select count(*) as count, min(created_at) as oldest from event_outbox where sent_at is null
                """));
    }
}
