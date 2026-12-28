package com.platform.payments;

import com.platform.shared.PartnerHttp;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.*;
import static org.junit.jupiter.api.Assertions.*;

class StripeCheckoutTest {
    private final ObjectMapper json=new ObjectMapper();
    private final UUID key=UUID.randomUUID();
    private final Operation capture=new Operation(1,key,"CAPTURE","ORDER",3,key,BigDecimal.TEN,"EUR",key);
    private final Operation refund=new Operation(1,UUID.randomUUID(),"REFUND","ORDER",3,key,BigDecimal.ONE,"EUR",key);

    private JsonNode session(String status,String payment) {
        return json.valueToTree(Map.of("livemode",false,"id","cs_test_abc","amount_total",1000,
                "currency","eur","status",status,"payment_status",payment,"payment_intent","pi_123",
                "metadata",Map.of("operation",key.toString(),"merchant","1")));
    }

    @Test void hostedCheckoutRequiresVerifiedPaymentAndMatchingMoney() {
        assertEquals("WAITING",StripeCheckout.outcome(capture,session("open","unpaid"),null));
        assertEquals("UNKNOWN",StripeCheckout.outcome(capture,session("complete","unpaid"),null));
        assertEquals("DECLINED",StripeCheckout.outcome(capture,session("expired","unpaid"),null));
        var paid=session("complete","paid");
        assertEquals("SUCCEEDED",StripeCheckout.outcome(capture,paid,null));
        var wrong=(tools.jackson.databind.node.ObjectNode)paid;
        wrong.put("amount_total",999);
        assertEquals("REVIEW",StripeCheckout.outcome(capture,wrong,null));
        assertTrue(StripeCheckout.form(capture,null,12,"https://shop.example/return").contains("=1000"));
        assertThrows(IllegalArgumentException.class,() -> new StripeCheckout(null,null,"stripe","invalid","http://localhost:8080"));
    }

    @Test void refundsAreTiedToTheExactCapturedIntent() {
        JsonNode result=json.valueToTree(Map.of("livemode",false,"id","re_123","amount",100,
                "currency","eur","status","succeeded","payment_intent","pi_123",
                "metadata",Map.of("operation",refund.operationId().toString(),"merchant","1")));
        assertEquals("SUCCEEDED",StripeCheckout.outcome(refund,result,"pi_123"));
        assertEquals("REVIEW",StripeCheckout.outcome(refund,result,"pi_999"));
        assertTrue(StripeCheckout.form(refund,"pi_123",1,"").contains("payment_intent=pi_123"));
    }

    @Test void lookupAfterLostReplyCannotRepeatAnExpiredKey() throws Exception {
        var calls=new ArrayList<String>();
        var http=new PartnerHttp(null,json) {
            @Override public JsonNode request(String circuit,String url,Map<String,String> headers,String body) {
                assertNull(body);
                assertFalse(headers.containsKey("Idempotency-Key"));
                calls.add(url);
                return json.valueToTree(Map.of("data",List.of(),"has_more",false));
            }
        };
        var db=new JdbcTemplate() {
            @Override public Map<String,Object> queryForMap(String sql,Object... args) {
                return Map.of("started",1L,"intent","pi_123");
            }
        };
        var client=new StripeCheckout(http,db,"stripe","sk_test_fixture","http://localhost:8080");
        assertEquals("REVIEW",client.process(new Ledger.Work(refund,UUID.randomUUID(),2,"stripe")));
        assertEquals(1,calls.size());
    }
}
