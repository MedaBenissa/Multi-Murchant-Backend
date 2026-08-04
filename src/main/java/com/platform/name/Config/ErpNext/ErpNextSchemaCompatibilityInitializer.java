package com.platform.name.Config.ErpNext;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Keeps databases originally created by Hibernate compatible with the current
 * ERPNext order workflow. Flyway V5 applies the same constraint for databases
 * that are already managed by Flyway.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@ConditionalOnProperty(
        name = "platform.integrations.erpnext.schema-compatibility-enabled",
        havingValue = "true",
        matchIfMissing = true
)
public class ErpNextSchemaCompatibilityInitializer implements ApplicationRunner {
    private static final String CONSTRAINT_NAME = "erpnext_order_mappings_desired_action_check";

    private final JdbcTemplate jdbc;

    public ErpNextSchemaCompatibilityInitializer(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        Boolean tableExists = jdbc.queryForObject(
                "select to_regclass('public.erpnext_order_mappings') is not null",
                Boolean.class
        );
        if (!Boolean.TRUE.equals(tableExists)) {
            return;
        }

        jdbc.execute("alter table erpnext_connections"
                + " add column if not exists selected_payment_mode varchar(255)");
        jdbc.execute("alter table erpnext_connections"
                + " add column if not exists selected_receiving_account varchar(255)");
        jdbc.execute("alter table erpnext_connections"
                + " add column if not exists selected_receiving_account_currency varchar(20)");

        jdbc.execute("alter table erpnext_order_mappings"
                + " add column if not exists remote_sales_invoice_name varchar(255)");
        jdbc.execute("create unique index if not exists uk_erpnext_order_sales_invoice"
                + " on erpnext_order_mappings (connection_id, remote_sales_invoice_name)"
                + " where remote_sales_invoice_name is not null");
        jdbc.execute("alter table erpnext_order_mappings"
                + " add column if not exists remote_payment_entry_name varchar(255)");
        jdbc.execute("create unique index if not exists uk_erpnext_order_payment_entry"
                + " on erpnext_order_mappings (connection_id, remote_payment_entry_name)"
                + " where remote_payment_entry_name is not null");

        String definition = jdbc.query(
                "select pg_get_constraintdef(oid) from pg_constraint where conname = ?",
                resultSet -> resultSet.next() ? resultSet.getString(1) : null,
                CONSTRAINT_NAME
        );
        if (definition != null
                && definition.contains("'Invoice'")
                && definition.contains("'FulfillAndInvoice'")) {
            return;
        }

        jdbc.execute("alter table erpnext_order_mappings drop constraint if exists " + CONSTRAINT_NAME);
        jdbc.execute("alter table erpnext_order_mappings add constraint " + CONSTRAINT_NAME
                + " check (desired_action in ('Create', 'Fulfill', 'Invoice', 'FulfillAndInvoice', 'Cancel'))");
    }
}
