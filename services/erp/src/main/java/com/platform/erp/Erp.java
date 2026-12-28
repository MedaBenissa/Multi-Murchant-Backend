package com.platform.erp;

import com.platform.shared.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
class Erp implements EventHandler {
    private final JdbcTemplate db;
    Erp(JdbcTemplate db) { this.db=db; }

    @Override public void accept(JsonNode body) {
        var event=OrderEvent.read(body);
        ExportJournal.record(db,event,body.path("data").path("items"));
        // A credit may arrive before the invoice. Preserve both under their independent operation IDs.
        db.update("""
                insert into entries(operation,merchant_id,order_id,document_type,amount,currency)
                values (?,?,?,?,?,?) on conflict (operation) do nothing
                """,event.operation(),event.merchant(),event.order(),document(event.type()),event.amount(),event.currency());
    }

    static String document(String type) {
        return switch(type) {
            case "order.confirmed.v1" -> "INVOICE";
            case "refund.succeeded.v1" -> "CREDIT";
            default -> throw new IllegalArgumentException();
        };
    }

    @GetMapping("/api/v1/entries")
    List<Map<String,Object>> list(@RequestParam long merchantId,@RequestParam long orderId) {
        return db.queryForList("select * from entries where merchant_id=? and order_id=?",merchantId,orderId);
    }
}
