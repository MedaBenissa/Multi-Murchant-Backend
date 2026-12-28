package com.platform.shared;

import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.*;

/** Local to each exporting service. An uncertain third-party POST must never be replayed blindly. */
public class ExportJournal {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final long merchant;

    public ExportJournal(JdbcTemplate db,ObjectMapper json,long merchant) {
        this.db=db;
        this.json=json;
        this.merchant=merchant;
    }

    public record Order(UUID reference, String currency, JsonNode items, String state, String remoteId) {}

    public static void record(JdbcTemplate db,OrderEvent event,JsonNode items) {
        if (!event.type().equals("order.confirmed.v1") || !items.isArray() || items.isEmpty()) return;
        db.update("""
                insert into partner_exports(merchant_id,order_id,currency,items,reference)
                values (?,?,?,?,?) on conflict (merchant_id,order_id) do nothing
                """,event.merchant(),event.order(),event.currency(),items.toString(),event.operation());
    }

    public Order read(long shop,long order) {
        if (shop<=0 || merchant!=shop) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return db.query("""
                select * from partner_exports where merchant_id=? and order_id=?
                """,(rs,n) -> new Order(rs.getObject("reference",UUID.class),rs.getString("currency"),
                json.readTree(rs.getString("items")),rs.getString("state"),rs.getString("remote_id")),shop,order)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    // Commit the guard before remote I/O. If the process crashes, an operator checks the partner record.
    public void begin(Order row) {
        if (db.update("""
                update partner_exports set state='REVIEW',updated_at=now()
                where reference=? and state='READY'
                """,row.reference())!=1) throw new ResponseStatusException(HttpStatus.CONFLICT);
    }

    public Map<String,String> finish(Order row,String id) {
        if (id==null || id.isBlank() || id.length()>200) throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
        if (db.update("""
                update partner_exports set state='EXPORTED',remote_id=?,updated_at=now()
                where reference=? and state='REVIEW'
                """,id,row.reference())!=1) throw new ResponseStatusException(HttpStatus.CONFLICT);
        return Map.of("state","EXPORTED","remoteId",id);
    }

    public static ResponseStatusException unavailable(Exception error) {
        if (error instanceof InterruptedException) Thread.currentThread().interrupt();
        if (error instanceof ResponseStatusException status) return status;
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY);
    }
}
