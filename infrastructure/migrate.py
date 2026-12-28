"""Offline one-owner import. Writers must be stopped throughout all seven runs."""
import os
import sys
import psycopg
from psycopg import sql

# Explicit projections exclude customer details, provider tokens, webhook payloads and private proofs.
SOURCES = {
    "merchants": ("merchants", "id,slug,name,currency,active", """
        select id,slug,name,currency_code,merchant_status='Active' from merchants"""),
    "catalog": ("products", "id,merchant_id,name,price,stock", """
        select p.id,p.merchant_id,p.name,p.price,p.stock_quantity from products p
        where p.product_status='Active' and p.product_type='Physical'
        and not exists (select 1 from product_colors c where c.product_id=p.id)"""),
    "orders": ("legacy_orders", "id,merchant_id,order_status,payment_status,total", """
        select id,merchant_id,order_status,payment_status,total_amount from orders"""),
    "payments": ("legacy_payments", "id,merchant_id,order_id,amount,currency,status", """
        select id,merchant_id,order_id,amount,currency,status from ezone_pay_payments"""),
    "shipping": ("legacy_shipments", "id,merchant_id,order_id,status", """
        select id,merchant_id,order_id,status from darb_assabil_shipments"""),
    "erp": ("legacy_mappings", "id,merchant_id,order_id,sync_status", """
        select id,merchant_id,order_id,sync_status from erpnext_order_mappings"""),
    "notifications": ("legacy_notifications", "id,merchant_id,order_id,kind", """
        select id,merchant_id,order_id,type from merchant_notifications""")
}


def transfer(owner, source, target):
    table, fields, projection = SOURCES[owner]
    source.execute("set transaction isolation level repeatable read read only")
    target.execute("set local lock_timeout='3s'")
    name = sql.Identifier(table)
    target.execute(sql.SQL("lock table {} in access exclusive mode").format(name))
    count = sql.SQL("select count(*) from {}").format(name)
    if target.execute(count).fetchone()[0]:
        raise ValueError(f"{table} must be empty")
    expected = source.execute(f"select count(*) from ({projection}) selected").fetchone()[0]
    with source.cursor().copy(f"copy ({projection}) to stdout") as reader, \
            target.cursor().copy(f"copy {table} ({fields}) from stdin") as writer:
        for chunk in reader:
            writer.write(chunk)
    if target.execute(count).fetchone()[0] != expected:
        raise ValueError("Row count mismatch")
    if owner in ("catalog", "merchants") and expected:
        target.execute(sql.SQL("select setval(pg_get_serial_sequence(%s,'id'),max(id),true) from {}")
                       .format(name), (table,))
    return expected


if __name__ == "__main__":
    with psycopg.connect(os.environ["OFFLINE_SOURCE"]) as read, \
            psycopg.connect(os.environ["OFFLINE_TARGET"]) as write:
        print(sys.argv[1], transfer(sys.argv[1], read, write))
