package com.platform.catalog;

import java.math.BigDecimal;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

@RestController
@RequestMapping("/internal/v1/reservations")
class Reservations {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    Reservations(JdbcTemplate db,ObjectMapper json) { this.db=db; this.json=json; }

    record Line(long productId,int quantity) {}
    record Request(long merchantId,List<Line> items) {}
    record Hold(String state,BigDecimal total,String snapshot) {}

    static SortedMap<Long,Integer> combine(Request request) {
        if (request.merchantId<=0 || request.items==null || request.items.isEmpty() || request.items.size()>50)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        SortedMap<Long,Integer> basket=new TreeMap<>();
        for (Line item:request.items) {
            if (item==null || item.productId<=0 || item.quantity<1 || item.quantity>1000
                    || basket.merge(item.productId,item.quantity,Integer::sum)>1000)
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return basket;
    }

    @Transactional
    @PutMapping("/{id}")
    public Hold reserve(@PathVariable UUID id, @RequestBody Request request) {
        var items=combine(request);
        String canonical=json.writeValueAsString(items);
        db.queryForList("select pg_advisory_xact_lock(hashtextextended(?,0))",id.toString());
        var previous=db.queryForList("select * from reservations where id=? for update",id);
        if (!previous.isEmpty()) {
            var row=previous.getFirst();
            if (!row.get("merchant_id").equals(request.merchantId) || !canonical.equals(row.get("lines")))
                throw new ResponseStatusException(HttpStatus.CONFLICT);
            return new Hold((String)row.get("state"),(BigDecimal)row.get("total"),(String)row.get("snapshot"));
        }
        // Every basket acquires product locks in the same order. Check ALL balances before the batch.
        var args=new ArrayList<Object>();
        args.add(request.merchantId);
        args.addAll(items.keySet());
        String placeholders=String.join(",", Collections.nCopies(items.size(),"?"));
        var products=db.queryForList("select id,name,price,stock from products where merchant_id=? and id in ("
                +placeholders+") order by id for update",args.toArray());
        if (products.size()!=items.size()) throw new ResponseStatusException(HttpStatus.CONFLICT);
        var lines = new ArrayList<Map<String,Object>>();
        BigDecimal total=BigDecimal.ZERO;
        for (var product:products) {
            int quantity=items.get((long)product.get("id"));
            if ((int)product.get("stock")<quantity) throw new ResponseStatusException(HttpStatus.CONFLICT);
            lines.add(Map.of("productId",product.get("id"),"name",product.get("name"),
                    "price",product.get("price"),"quantity",quantity));
            total=total.add(((BigDecimal)product.get("price")).multiply(BigDecimal.valueOf(quantity)));
        }
        String snapshot = json.writeValueAsString(lines);
        changeStock(items,-1);
        db.update("insert into reservations(id,merchant_id,state,total,lines,snapshot) values (?,?,'HELD',?,?,?)",
                id,request.merchantId,total,canonical,snapshot);
        return new Hold("HELD",total,snapshot);
    }

    private void changeStock(SortedMap<Long,Integer> basket,int direction) {
        db.batchUpdate("update products set stock=stock+? where id=?",basket.entrySet().stream()
                .map(e -> new Object[]{direction*e.getValue(),e.getKey()}).toList());
    }

    @Transactional
    @PutMapping("/{id}/{action}")
    public Hold transition(@PathVariable UUID id,@PathVariable String action) {
        var row=db.queryForList("select *,expires_at<=now() as expired from reservations where id=? for update",id)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        String state=(String)row.get("state");
        String next=next(state,action,(boolean)row.get("expired"));
        if (!next.equals(state)) {
            if ("EXPIRED".equals(next) || "RELEASED".equals(next)) {
                var lines=new TreeMap<Long,Integer>();
                json.readTree((String)row.get("lines")).properties().forEach(e ->
                        lines.put(Long.valueOf(e.getKey()),e.getValue().asInt()));
                changeStock(lines,1);
            }
            db.update("update reservations set state=? where id=?",next,id);
        }
        return new Hold(next,(BigDecimal)row.get("total"),(String)row.get("snapshot"));
    }

    static String next(String state,String action,boolean expired) {
        if (state.equals("HELD") && expired) return "EXPIRED";
        if (action.equals("lock") && state.equals("HELD")) return "LOCKED";
        if (action.equals("confirm") && state.equals("LOCKED")) return "COMMITTED";
        if (action.equals("release") && Set.of("HELD","LOCKED").contains(state)) return "RELEASED";
        if (!Set.of("lock","confirm","release","expire").contains(action))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        return state;
    }

    // Only pre-payment holds expire. UNKNOWN payments keep their locked units until reconciled.
    @Scheduled(fixedDelay=2000)
    @Transactional
    public void expire() {
        db.queryForList("""
                select id from reservations where state='HELD' and expires_at<=now()
                order by expires_at limit 20 for update skip locked
                """,UUID.class).forEach(id -> transition(id,"expire"));
    }
}
