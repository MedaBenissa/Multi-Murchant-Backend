package com.platform.shipping;

import com.platform.shared.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
class Shipping implements EventHandler {
    private final JdbcTemplate db;
    Shipping(JdbcTemplate db) { this.db=db; }

    @Override public void accept(JsonNode body) {
        var event=OrderEvent.read(body);
        ExportJournal.record(db,event,body.path("data").path("items"));
        db.update("""
                insert into shipments(merchant_id,order_id,tracking_reference,status) values (?,?,?,'READY')
                on conflict (merchant_id,order_id) do nothing
                """,event.merchant(),event.order(),tracking(event));
    }

    static String tracking(OrderEvent event) {
        if (!event.type().equals("order.confirmed.v1")) throw new IllegalArgumentException();
        return "DEMO-"+event.merchant()+"-"+event.order();
    }

    @PutMapping("/api/v1/shipments/{merchant}/{order}/dispatch")
    Map<String,Object> dispatch(@PathVariable long merchant,@PathVariable long order) {
        return db.queryForList("""
                update shipments set status='DISPATCHED' where merchant_id=? and order_id=? returning *
                """,merchant,order).stream().findFirst().orElseThrow(() ->
                new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND));
    }

    @GetMapping("/api/v1/shipments")
    List<Map<String,Object>> list(@RequestParam long merchantId,@RequestParam long orderId) {
        return db.queryForList("select * from shipments where merchant_id=? and order_id=?",merchantId,orderId);
    }
}
