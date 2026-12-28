"""Run against the isolated local Compose project. Never prints access tokens."""
import json
import os
import subprocess
import time
import uuid
from urllib.request import Request, urlopen
from urllib.error import HTTPError

URL = "http://127.0.0.1:18081"


def compose(*args):
    return subprocess.check_output(["docker", "compose", *args], text=True, timeout=90).strip()


def sql(db, query):
    return compose("exec", "-T", "db", "psql", "-XAt", "-U", "postgres", "-d", db,
                   "-v", "ON_ERROR_STOP=1", "-c", query)


def wait(check, timeout=120):
    end = time.monotonic() + timeout
    while time.monotonic() < end:
        try:
            if check():
                return
        except (OSError, subprocess.CalledProcessError):
            pass
        time.sleep(2)
    raise AssertionError("Timeout waiting for " + str(check))


def provider(mode):
    compose("exec","-T","provider","python","-c",
            "from urllib.request import Request,urlopen; " +
            "urlopen(Request('http://localhost:8090/mode',data=b'',headers={" +
            "'Authorization':'Bearer '+open('/keys/token').read(),'Mode':'" + mode + "'}))")


def checkout(key, quantity=1):
    body = dict(customerName="Demo",customerEmail="shopper@example.invalid",customerPhone="+218910000000",
                paymentMethod="EzonePay",items=[dict(productId=10001,quantity=quantity)])
    req = Request(URL + "/api/public/storefronts/demo/orders", data=json.dumps(body).encode(),
                  headers={"Content-Type":"application/json","Idempotency-Key":key})
    with urlopen(req, timeout=10) as r:
        assert r.status == 201
        return json.load(r)


def state(key):
    return sql("commerce", f"select state from checkout_receipts where request_key='{key}'")


def stock():
    return int(sql("commerce","select stock_quantity from products where id=10001"))


def main():
    wait(lambda: urlopen(URL+"/actuator/health",timeout=3).status == 200)
    wait(lambda: sql("payments","select count(*) from operations") != "")
    if os.getenv("GITHUB_ACTIONS") == "true":
        compose("-f","compose.yaml","-f","tests/ci-import.yaml","run","--build","--rm","import-check")
        assert sql("payments","select count(*) from platform_billing_settings") == "1"
    key = str(uuid.uuid4())
    provider("timeout")
    before = stock()
    print("1. Stop RabbitMQ and submit the same checkout twice", flush=True)
    compose("stop","rabbit")
    try:
        order = checkout(key)
        assert checkout(key) == order
        try:
            checkout(key,2)
            raise AssertionError("key reused with different body")
        except HTTPError as e:
            assert e.code == 409
        assert stock() == before-1 and state(key) == "PENDING"
        event = str(uuid.UUID(sql("commerce",f"select event_id from payment_outbox where correlation_id='{key}' and sent_at is null")))
        print("2. Restart producer with unsent event", event, flush=True)
        compose("restart","commerce")
        wait(lambda: urlopen(URL+"/actuator/health",timeout=3).status == 200)
    finally:
        compose("start","rabbit")
    print("3. Reconcile a committed payment after the provider drops its reply",flush=True)
    wait(lambda: state(key) == "SUCCEEDED",180)
    assert int(sql("payments",f"select attempts from operations where operation_id='{key}'")) >= 2
    assert sql("payments",f"select count(*) from payment_inbox where event_id='{event}'") == "1"
    assert sql("commerce",f"select payment_status from orders where id={int(order['id'])}") == "Paid"
    # Recreate the confirm-before-sent crash window using only the current test event.
    sql("commerce",f"update payment_outbox set sent_at=null,next_attempt=now() where event_id='{event}'")
    wait(lambda: sql("commerce",f"select count(*) from payment_outbox where event_id='{event}' and sent_at is not null") == "1")
    assert sql("payments",f"select count(*) from operations where operation_id='{key}'") == "1"
    assert stock() == before-1
    print("4. Verify definitive decline releases stock",flush=True)
    provider("decline")
    declined = str(uuid.uuid4())
    checkout(declined)
    wait(lambda: state(declined) == "DECLINED")
    assert stock() == before-1
    provider("down")
    pending = str(uuid.uuid4())
    checkout(pending)
    wait(lambda: sql("payments",f"select state from operations where operation_id='{pending}'") == "UNKNOWN")
    assert state(pending) == "PENDING" and stock() == before-2
    provider("success")
    wait(lambda: state(pending) == "SUCCEEDED")
    for command in (key,declined,pending):
        for sender,receiver in (("commerce","payments"),("payments","commerce")):
            event_id = str(uuid.UUID(sql(sender,f"select event_id from payment_outbox where correlation_id='{command}'")))
            wait(lambda: sql(receiver,f"select count(*) from payment_inbox where event_id='{event_id}'") == "1")
            wait(lambda: sql(sender,f"select count(*) from payment_outbox where event_id='{event_id}' and sent_at is null") == "0")
    print("PASS: persisted event, replay, timeout, decline, dependency recovery",flush=True)


if __name__ == "__main__":
    try:
        main()
    finally:
        provider("success")
