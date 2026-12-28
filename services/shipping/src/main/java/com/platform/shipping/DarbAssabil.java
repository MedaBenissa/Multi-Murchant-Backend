package com.platform.shipping;

import com.platform.shared.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.*;

@RestController
@RequestMapping("/internal/v1/darb/{merchant}/orders/{order}")
class DarbAssabil {
    private final ExportJournal journal;
    private final PartnerHttp http;
    private final ObjectMapper json;
    private final String origin;
    private final String ordersToken;
    private final Map<String,String> headers;

    DarbAssabil(JdbcTemplate db,ObjectMapper json,PartnerHttp http,
                @Value("${orders}") String ordersToken,
                @Value("${darb.merchant:0}") long merchant,
                @Value("${darb.origin:https://v2.sabil.ly}") String origin,
                @Value("${darb.account:}") String account,
                @Value("${darb.key:}") String key,
                @Value("${darb.version:1.0.0}") String version) {
        this.journal=new ExportJournal(db,json,merchant);
        this.http=http;
        this.json=json;
        this.ordersToken=ordersToken;
        this.origin=PartnerHttp.origin(origin);
        this.headers=account.isBlank() || key.isBlank() ? Map.of() : Map.of("Authorization","apikey "+key,
                "X-API-VERSION",version,"X-ACCOUNT-ID",account,"Content-Type","application/json");
    }

    record Parcel(String service,String countryCode,int widthCM,int heightCM,int lengthCM) {}

    @GetMapping
    ExportJournal.Order status(@PathVariable long merchant,@PathVariable long order) {
        return journal.read(merchant,order);
    }

    @PostMapping
    Map<String,String> ship(@PathVariable long merchant,@PathVariable long order,@RequestBody Parcel parcel) {
        var row=status(merchant,order);
        if (row.remoteId()!=null) return Map.of("state","EXPORTED","remoteId",row.remoteId());
        if (!"READY".equals(row.state())) throw new ResponseStatusException(HttpStatus.CONFLICT);
        if (headers.isEmpty()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        try {
            var delivery=http.request("orders","http://orders:8080/internal/v1/delivery/"+merchant+"/"+order,
                    Map.of("Authorization","Bearer "+ordersToken,"X-Correlation-Id",row.reference().toString()),null);
            String phone=delivery.path("phone").asString("").replaceAll("[\\s().-]","");
            if (!phone.matches("^\\+[1-9]\\d{7,14}$")) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            var shipment=payload(row,delivery,parcel);
            call("/api/wallet/metadata",null);
            journal.begin(row);
            var contact=call("/api/contacts",Map.of("name",delivery.path("name").asString(),"phone",phone));
            String id=contact.path("_id").asString("");
            if (id.isBlank()) throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
            shipment.put("contacts",List.of(id));
            var remote=call("/api/local/shipments",shipment);
            return journal.finish(row,remote.path("_id").asString(""));
        } catch (Exception e) { throw ExportJournal.unavailable(e); }
    }

    @GetMapping("/tracking")
    Map<String,String> track(@PathVariable long merchant,@PathVariable long order) {
        var row=status(merchant,order);
        if (row.remoteId()==null || !row.remoteId().matches("[A-Za-z0-9_-]+") || headers.isEmpty())
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        try {
            var data=call("/api/local/shipments/"+row.remoteId()+"?includeTotalCount=true",null);
            var results=data.path("results").isArray() ? data.path("results") : json.createArrayNode().add(data);
            for (var item:results) {
                if (row.remoteId().equals(item.path("_id").asString("")))
                    return Map.of("reference",item.path("reference").asString(""),"status",item.path("status").asString(""));
            }
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        } catch (Exception e) { throw ExportJournal.unavailable(e); }
    }

    private JsonNode call(String path,Object body) throws Exception {
        var response=http.request("darb",origin+path,headers,body==null ? null : json.writeValueAsString(body));
        if (!response.path("status").asBoolean(false)) throw new ResponseStatusException(HttpStatus.BAD_GATEWAY);
        return response.path("data");
    }

    static Map<String,Object> payload(ExportJournal.Order order,JsonNode delivery,Parcel parcel) {
        if (parcel.service()==null || parcel.service().isBlank() || parcel.countryCode()==null
                || !parcel.countryCode().matches("[A-Za-z]{3}") || parcel.widthCM()<=0
                || parcel.heightCM()<=0 || parcel.lengthCM()<=0)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var products=new ArrayList<Map<String,Object>>();
        for (var line:order.items()) {
            var p=new LinkedHashMap<String,Object>();
            p.put("title",line.path("name").asString());
            p.put("quantity",line.path("quantity").asInt());
            p.put("amount",line.path("price").decimalValue());
            p.put("currency",order.currency().toLowerCase(Locale.ROOT));
            p.put("widthCM",parcel.widthCM());
            p.put("heightCM",parcel.heightCM());
            p.put("lengthCM",parcel.lengthCM());
            for (var flag:List.of("allowInspection","allowTesting","isFragile","isChargeable")) p.put(flag,false);
            products.add(p);
        }
        var to=Map.of("countryCode",parcel.countryCode().toLowerCase(Locale.ROOT),
                "city",delivery.path("city").asString(),"area",delivery.path("area").asString(),
                "address",delivery.path("address").asString());
        var payload=new LinkedHashMap<String,Object>();
        payload.put("service",parcel.service());
        payload.put("to",to);
        payload.put("products",products);
        payload.put("tags",List.of(order.reference().toString()));
        payload.put("paymentBy","receiver");
        payload.put("allowSplitting",false);
        payload.put("isPickup",false);
        payload.put("allowCardPayment",false);
        return payload;
    }
}
