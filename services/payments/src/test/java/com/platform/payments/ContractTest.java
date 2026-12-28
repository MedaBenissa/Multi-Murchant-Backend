package com.platform.payments;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import static org.junit.jupiter.api.Assertions.*;

class ContractTest {
    @Test void commandAndOutcomePreserveIdentityAndMoney() {
        var mapper = new ObjectMapper();
        var command = mapper.readValue("""
             {"type":"payment.request.v1","eventId":"e81ca1d1-1bcb-4874-acf3-2b9c9b633430",
              "operation":{"merchantId":7,"operationId":"0c895ad5-14a1-4482-bd48-f9f34f3edc97",
              "subject":"ORDER","subjectId":91,"kind":"CAPTURE","amount":12.30,"currency":"LYD",
              "correlationId":"300b28d1-cf19-467c-9c22-4599e58d9c2c",
              "captureId":"0c895ad5-14a1-4482-bd48-f9f34f3edc97"}}
             """, PaymentApi.Command.class);
        assertEquals("payment.request.v1",command.type());
        assertEquals(new BigDecimal("12.30"),command.operation().amount());
        var result = new Ledger.Outcome(java.util.UUID.randomUUID(),"payment.outcome.v1",
                command.operation(),"SUCCEEDED",BigDecimal.ZERO);
        var outcome = mapper.readTree(mapper.writeValueAsBytes(result));
        assertEquals("payment.outcome.v1",outcome.path("type").asString());
        assertEquals(command.operation(),mapper.treeToValue(outcome.path("operation"),Operation.class));
    }
}
