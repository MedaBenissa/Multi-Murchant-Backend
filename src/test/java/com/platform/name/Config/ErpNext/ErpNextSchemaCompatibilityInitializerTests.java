package com.platform.name.Config.ErpNext;

import org.junit.jupiter.api.Test;
import org.springframework.boot.ApplicationArguments;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ErpNextSchemaCompatibilityInitializerTests {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final ApplicationArguments arguments = mock(ApplicationArguments.class);

    @Test
    void replacesTheLegacyConstraintThatDoesNotAllowBilling() throws Exception {
        when(jdbc.queryForObject(any(String.class), eq(Boolean.class))).thenReturn(true);
        when(jdbc.query(any(String.class), any(org.springframework.jdbc.core.ResultSetExtractor.class), eq("erpnext_order_mappings_desired_action_check")))
                .thenReturn("CHECK (desired_action IN ('Create', 'Cancel'))");

        new ErpNextSchemaCompatibilityInitializer(jdbc).run(arguments);

        verify(jdbc).execute("alter table erpnext_order_mappings drop constraint if exists erpnext_order_mappings_desired_action_check");
        verify(jdbc).execute("alter table erpnext_order_mappings add constraint erpnext_order_mappings_desired_action_check check (desired_action in ('Create', 'Fulfill', 'Invoice', 'FulfillAndInvoice', 'Cancel'))");
    }

    @Test
    void leavesAnUpToDateConstraintUntouched() throws Exception {
        when(jdbc.queryForObject(any(String.class), eq(Boolean.class))).thenReturn(true);
        when(jdbc.query(any(String.class), any(org.springframework.jdbc.core.ResultSetExtractor.class), eq("erpnext_order_mappings_desired_action_check")))
                .thenReturn("CHECK (desired_action IN ('Create', 'Fulfill', 'Invoice', 'FulfillAndInvoice', 'Cancel'))");

        new ErpNextSchemaCompatibilityInitializer(jdbc).run(arguments);

        verify(jdbc).execute("alter table erpnext_order_mappings add column if not exists remote_sales_invoice_name varchar(255)");
        verify(jdbc).execute("create unique index if not exists uk_erpnext_order_sales_invoice on erpnext_order_mappings (connection_id, remote_sales_invoice_name) where remote_sales_invoice_name is not null");
        verify(jdbc).execute("alter table erpnext_connections add column if not exists selected_payment_mode varchar(255)");
        verify(jdbc).execute("alter table erpnext_connections add column if not exists selected_receiving_account varchar(255)");
        verify(jdbc).execute("alter table erpnext_connections add column if not exists selected_receiving_account_currency varchar(20)");
        verify(jdbc).execute("alter table erpnext_order_mappings add column if not exists remote_payment_entry_name varchar(255)");
        verify(jdbc).execute("create unique index if not exists uk_erpnext_order_payment_entry on erpnext_order_mappings (connection_id, remote_payment_entry_name) where remote_payment_entry_name is not null");
        verify(jdbc, never()).execute("alter table erpnext_order_mappings drop constraint if exists erpnext_order_mappings_desired_action_check");
    }
}
