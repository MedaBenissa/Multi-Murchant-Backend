package com.platform.shipping;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DarbAssabilTest {
    private final tools.jackson.databind.ObjectMapper json=new tools.jackson.databind.ObjectMapper();
    private final com.platform.shared.ExportJournal.Order order=new com.platform.shared.ExportJournal.Order(
            java.util.UUID.randomUUID(),"EUR",json.readTree("""
            [{"productId":5,"name":"Cable","quantity":2,"price":5.50}]
            """),"READY",null);

    @Test void shipmentUsesTheSnapshotAndDoesNotChargeForPrepaidItems() {
        var address=json.readTree("""
                {"city":"Example","area":"West","address":"Example street"}
                """);
        var payload=DarbAssabil.payload(order,address,new DarbAssabil.Parcel("service","LBY",10,8,7));
        var data=json.valueToTree(payload);
        assertEquals("lby",data.path("to").path("countryCode").asString());
        var item=data.path("products").get(0);
        assertFalse(item.path("isChargeable").asBoolean(true));
        assertEquals("eur",item.path("currency").asString());
        assertEquals(2,item.path("quantity").asInt());
        assertEquals("receiver",data.path("paymentBy").asString());
        assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> DarbAssabil.payload(order,address,new DarbAssabil.Parcel("service","LBY",10,0,7)));
    }
}
