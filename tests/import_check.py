"""Use isolated CI schemas. Never connect to the original database or import a live backup."""
import os
from pathlib import Path
import uuid
import psycopg
from infrastructure.migrate import SOURCES, transfer

if os.getenv("GITHUB_ACTIONS") != "true":
    raise SystemExit("Requires the disposable CI database")
args = dict(host="127.0.0.1", dbname="commerce", user=os.environ["SPRING_DATASOURCE_USERNAME"],
            password=os.environ["SPRING_DATASOURCE_PASSWORD"])
fixture = """
create table merchants as select 77::bigint id, 'demo' slug,'Demo' name,'EUR' currency_code,'Active' merchant_status;
create table products as select 11 id,77 merchant_id,'Headphones' name,10.00 price,5 stock_quantity,
    'Active' product_status,'Physical' product_type;
create table product_colors(product_id bigint);
create table orders as select 3 id,77 merchant_id,'Completed' order_status,'Paid' payment_status,10.00 total_amount;
create table ezone_pay_payments as select 4 id,77 merchant_id,3 order_id,10.00 amount,'EUR' currency,'Paid' status;
create table darb_assabil_shipments as select 5 id,77 merchant_id,3 order_id,'Created' status;
create table erpnext_order_mappings as select 6 id,77 merchant_id,3 order_id,'Synced' sync_status;
create table merchant_notifications as select 7 id,77 merchant_id,3 order_id,'ORDER_RECEIVED' type;
"""
prefix = "test_" + uuid.uuid4().hex
with psycopg.connect(**args, autocommit=True) as db:
    db.execute(f"create schema {prefix}")
    db.execute(f"set search_path to {prefix}")
    db.execute(fixture)
    for service, (table, _, _) in SOURCES.items():
        dest = prefix + "_" + service
        db.execute(f"create schema {dest}")
        db.execute(f"set search_path to {dest}")
        for migration in sorted(Path(f"services/{service}/src/main/resources/db/migration").glob("*.sql")):
            db.execute(migration.read_text())
        for first in (True, False):
            with psycopg.connect(**args, options="-c search_path="+prefix) as source, \
                    psycopg.connect(**args, options="-c search_path="+dest) as target:
                try:
                    assert transfer(service, source, target) == 1
                    assert first
                except ValueError as exc:
                    assert not first and "must be empty" in str(exc)
                    target.rollback()
        assert db.execute(f"select count(*) from {table}").fetchone()[0] == 1
        print("Import and overwrite guard passed", service)
        db.execute(f"drop schema {dest} cascade")
    db.execute(f"drop schema {prefix} cascade")
