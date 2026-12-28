"""One-time offline copy after stopping writers. Requires psycopg 3, never run on startup."""
import os
import psycopg
from psycopg import sql

TABLES = (
    "merchant_payment_settings", "order_payment_proofs", "ezone_pay_connections",
    "ezone_pay_payments", "ezone_pay_webhook_events", "platform_billing_settings",
    "subscription_payments", "subscription_ezone_payment_intents",
)


def count(db, table):
    return db.execute(sql.SQL("select count(*) from {}").format(sql.Identifier(table))).fetchone()[0]


def migrate():
    with psycopg.connect(os.environ["OFFLINE_SOURCE"]) as source, psycopg.connect(os.environ["OFFLINE_TARGET"]) as target:
        source.execute("set transaction isolation level repeatable read read only")
        target.execute("set local lock_timeout='3s'")
        if count(target, "operations"):
            raise RuntimeError("Run before accepting any payment commands")
        for table in TABLES:
            name = sql.Identifier(table)
            target.execute(sql.SQL("lock table {} in access exclusive mode").format(name))
            if count(target, table):
                raise RuntimeError(f"Destination must be empty: {table}")
            columns = [column.name for column in target.execute(sql.SQL("select * from {} limit 0").format(name)).description]
            fields = sql.SQL(",").join(map(sql.Identifier,columns))
            read = sql.SQL("copy (select {} from {}) to stdout").format(fields,name)
            write = sql.SQL("copy {} ({}) from stdin").format(name,fields)
            with source.cursor().copy(read) as reader, target.cursor().copy(write) as writer:
                for block in reader:
                    writer.write(block)
            expected = count(source, table)
            if count(target, table) != expected:
                raise RuntimeError(f"Count mismatch: {table}")
            serial = target.execute("select pg_get_serial_sequence(%s,'id')", (table,)).fetchone()[0] if "id" in columns else None
            if serial and expected:
                target.execute(sql.SQL("select setval(%s::regclass,max(id),true) from {}").format(name), (serial,))
            print(table, expected)
        # Historical links never become executable commands. Reconcile outstanding references separately.
        print("Pending provider references:",target.execute(
            "select count(*) from ezone_pay_payments where status in ('Creating','AwaitingPayment','VerificationRequired')"
        ).fetchone()[0])


if __name__ == "__main__":
    migrate()
