package com.platform.erp;

import com.platform.shared.*;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.*;

@RestController
@RequestMapping("/internal/v1/erpnext/{merchant}/orders/{order}")
class ErpNext {
    private final ExportJournal journal;
    private final PartnerHttp http;
    private final ObjectMapper json;
    private final String url;
    private final String token;

    ErpNext(JdbcTemplate db,ObjectMapper json,PartnerHttp http,
            @Value("${erpnext.merchant:0}") long merchant,
            @Value("${erpnext.origin:}") String origin,
            @Value("${erpnext.token:}") String token) {
        this.journal=new ExportJournal(db,json,merchant);
        this.http=http;
        this.json=json;
        this.token=token;
        this.url=origin.isBlank() ? "" : PartnerHttp.origin(origin)+"/api/resource/Sales%20Order";
    }

    record Mapping(String customer,String company,String warehouse,Map<Long,String> itemCodes) {}

    @GetMapping
    ExportJournal.Order status(@PathVariable long merchant,@PathVariable long order) {
        return journal.read(merchant,order);
    }

    @PostMapping
    Map<String,String> export(@PathVariable long merchant,@PathVariable long order,@RequestBody Mapping mapping) {
        var row=status(merchant,order);
        if (row.remoteId()!=null) return Map.of("state","EXPORTED","remoteId",row.remoteId());
        var document=document(row,mapping);
        if (url.isBlank() || !token.matches("[^: ]+:[^: ]+"))
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        var headers=Map.of("Authorization","token "+token,"Content-Type","application/json");
        try {
            // Recover a lost create response by matching our immutable purchase order reference.
            String filters=json.writeValueAsString(List.of(List.of("po_no","=",row.reference().toString()),
                    List.of("company","=",mapping.company()),List.of("customer","=",mapping.customer())));
            var found=http.request("erpnext",url+"?limit_page_length=2&filters="+
                    URLEncoder.encode(filters,StandardCharsets.UTF_8),headers,null).path("data");
            if (!found.isArray() || found.size()>1) throw new ResponseStatusException(HttpStatus.CONFLICT);
            if ("READY".equals(row.state())) journal.begin(row);
            if (found.size()==1) return journal.finish(row,found.get(0).path("name").asString(""));
            if (!"READY".equals(row.state())) throw new ResponseStatusException(HttpStatus.CONFLICT);
            var created=http.request("erpnext",url,headers,json.writeValueAsString(document)).path("data");
            return journal.finish(row,created.path("name").asString(""));
        } catch (Exception e) { throw ExportJournal.unavailable(e); }
    }

    static Map<String,Object> document(ExportJournal.Order order,Mapping mapping) {
        var today=LocalDate.now(Clock.systemUTC());
        var rows=new ArrayList<Map<String,Object>>();
        if (mapping.itemCodes()==null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        for (var item:order.items()) {
            String code=mapping.itemCodes().get(item.path("productId").asLong());
            rows.add(Map.of("item_code",required(code),"qty",item.path("quantity").asInt(),
                    "rate",item.path("price").decimalValue(),"warehouse",required(mapping.warehouse()),
                    "delivery_date",today.plusDays(7).toString()));
        }
        return Map.of("customer",required(mapping.customer()),"company",required(mapping.company()),
                "po_no",order.reference().toString(),"transaction_date",today.toString(),
                "delivery_date",today.plusDays(7).toString(),"currency",order.currency(),"items",rows);
    }

    private static String required(String value) {
        if (value==null || value.isBlank() || value.length()>140) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        return value;
    }
}
