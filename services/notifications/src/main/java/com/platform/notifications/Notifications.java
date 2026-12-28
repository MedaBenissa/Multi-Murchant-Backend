package com.platform.notifications;

import com.platform.shared.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
class Notifications implements EventHandler {
    private final JdbcTemplate db;
    Notifications(JdbcTemplate db) { this.db=db; }

    @Override public void accept(JsonNode body) {
        var event=OrderEvent.read(body);
        // Local mailbox. No PII on the broker and no mail leaves the demo.
        db.update("""
                insert into emails(operation,merchant_id,order_id,recipient,subject)
                values (?,?,?,?,?) on conflict (operation) do nothing
                """,event.operation(),event.merchant(),event.order(),"buyer-"+event.order()+"@example.invalid",
                subject(event.type())+" #"+event.order());
    }

    static String subject(String type) {
        return switch(type) {
            case "order.confirmed.v1" -> "Order confirmed";
            case "order.cancelled.v1" -> "Order cancelled";
            case "refund.succeeded.v1" -> "Refund confirmed";
            case "refund.declined.v1" -> "Refund declined";
            default -> throw new IllegalArgumentException();
        };
    }

    @GetMapping("/api/v1/emails")
    List<Map<String,Object>> list(@RequestParam long merchantId,@RequestParam long orderId) {
        return db.queryForList("select * from emails where merchant_id=? and order_id=?",merchantId,orderId);
    }
}
