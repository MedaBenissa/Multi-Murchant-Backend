package com.platform.erp;

import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ErpNextTest {
    private final tools.jackson.databind.ObjectMapper json=new tools.jackson.databind.ObjectMapper();
    private final com.platform.shared.ExportJournal.Order order=new com.platform.shared.ExportJournal.Order(
            java.util.UUID.randomUUID(),"EUR",json.readTree("""
            [{"productId":5,"name":"Cable","quantity":2,"price":5.50}]
            """),"READY",null);

    @Test void eachSkuNeedsAnExplicitMappingAndPricesComeFromTheOrder() {
        assertThrows(org.springframework.web.server.ResponseStatusException.class,() ->
                ErpNext.document(order,new ErpNext.Mapping("Shop","Company","Store",Map.of())));
        var doc=ErpNext.document(order,new ErpNext.Mapping("Shop","Company","Store",Map.of(5L,"CABLE")));
        assertEquals(order.reference().toString(),doc.get("po_no"));
        var item=json.valueToTree(doc).path("items").get(0);
        assertEquals("CABLE",item.path("item_code").asString());
        assertEquals(2,item.path("qty").asInt());
        assertEquals(5.5,item.path("rate").asDouble());
    }
}
