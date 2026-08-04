package com.platform.name.Integration.ErpNext;

import com.platform.name.Config.ErpNext.ErpNextIntegrationProperties;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.net.http.HttpClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class ErpNextClientDeliveryNoteTests {
    @Test
    void copiesCommercialAndLinkageFieldsFromSalesOrder() throws Exception {
        ObjectMapper objectMapper = new ObjectMapper();
        ErpNextClient client = new ErpNextClient(
                mock(HttpClient.class),
                objectMapper,
                mock(ErpNextSiteValidator.class),
                new ErpNextIntegrationProperties()
        );
        ObjectNode salesOrder = (ObjectNode) objectMapper.readTree("""
                {
                  "customer": "Funny Gang",
                  "company": "Wasl-link (Demo)",
                  "currency": "LYD",
                  "conversion_rate": 1,
                  "selling_price_list": "Standard Selling",
                  "price_list_currency": "LYD",
                  "plc_conversion_rate": 1,
                  "items": [{
                    "name": "fddmp6lhjm",
                    "item_code": "SKU009",
                    "item_name": "Headphones",
                    "description": "Headphones",
                    "qty": 1,
                    "delivered_qty": 0,
                    "warehouse": "Finished Goods - WLD",
                    "uom": "Nos",
                    "stock_uom": "Nos",
                    "conversion_factor": 1,
                    "rate": 300,
                    "price_list_rate": 800
                  }]
                }
                """);

        ObjectNode delivery = client.deliveryNoteFromSalesOrder(
                salesOrder, "SAL-ORD-2026-00007", "PLATFORM-10-8"
        );

        assertThat(delivery.path("currency").asText()).isEqualTo("LYD");
        assertThat(delivery.has("posting_date")).isFalse();
        assertThat(delivery.path("items").path(0).path("rate").decimalValue())
                .isEqualByComparingTo("300.00");
        assertThat(delivery.path("items").path(0).path("price_list_rate").decimalValue())
                .isEqualByComparingTo("800.00");
        assertThat(delivery.path("items").path(0).path("uom").asText()).isEqualTo("Nos");
        assertThat(delivery.path("items").path(0).path("against_sales_order").asText())
                .isEqualTo("SAL-ORD-2026-00007");
        assertThat(delivery.path("items").path(0).path("so_detail").asText())
                .isEqualTo("fddmp6lhjm");
    }

    @Test
    void preparesMappedPaymentForTheValidatedReceivingAccount() throws Exception {
        ObjectMapper objectMapper = new ObjectMapper();
        ErpNextClient client = new ErpNextClient(
                mock(HttpClient.class),
                objectMapper,
                mock(ErpNextSiteValidator.class),
                new ErpNextIntegrationProperties()
        );
        ObjectNode mapped = (ObjectNode) objectMapper.readTree("""
                {
                  "name": "new-payment-entry-1",
                  "doctype": "Payment Entry",
                  "docstatus": 0,
                  "payment_type": "Receive",
                  "paid_amount": 200,
                  "received_amount": 200,
                  "references": [{
                    "name": "new-reference-1",
                    "reference_doctype": "Sales Invoice",
                    "reference_name": "ACC-SINV-2026-00003",
                    "allocated_amount": 200
                  }]
                }
                """);

        ObjectNode payment = client.paymentEntryFromMapped(
                mapped, "Cash", "Cash - WLD", "LYD", "PLATFORM-10-9"
        );

        assertThat(payment.has("name")).isFalse();
        assertThat(payment.path("references").path(0).has("name")).isFalse();
        assertThat(payment.path("references").path(0).path("reference_name").asText())
                .isEqualTo("ACC-SINV-2026-00003");
        assertThat(payment.path("mode_of_payment").asText()).isEqualTo("Cash");
        assertThat(payment.path("paid_to").asText()).isEqualTo("Cash - WLD");
        assertThat(payment.path("paid_to_account_currency").asText()).isEqualTo("LYD");
        assertThat(payment.path("reference_no").asText()).isEqualTo("PLATFORM-10-9");
    }
}
