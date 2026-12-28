"""End-to-end acceptance suite. Only run against a disposable local Compose stack."""
from concurrent.futures import ThreadPoolExecutor
import json
import os
import subprocess as sp
import time
from urllib.request import Request, urlopen
from urllib.error import HTTPError
import uuid

PORT = dict(orders=18081, merchants=18082, catalog=18083, payments=18084,
            shipping=18085, erp=18086, notifications=18087)
TOKEN = ""


def compose(*args):
    return sp.check_output(["docker", "compose", *args], text=True, timeout=100).strip()


def sql(db, query):
    return compose("exec", "-T", "db", "psql", "-XAt", "-U", "postgres", "-d", db,
                   "-v", "ON_ERROR_STOP=1", "-c", query)


def mode(name):
    assert name in ("down", "success", "decline", "timeout")
    compose("exec", "-T", "provider", "sh", "-ec", "echo " + name + " >/data/mode")


def wait(description, fn, seconds=120):
    end = time.monotonic() + seconds
    while time.monotonic() < end:
        try:
            if fn():
                return
        except (OSError, sp.CalledProcessError):
            pass
        time.sleep(1)
    raise RuntimeError("Timed out waiting for " + description)


def api(service, path, body=None, key=None, token=None, method=None):
    headers = {"Content-Type": "application/json", "Authorization": "Bearer " + (TOKEN if token is None else token)}
    if key:
        headers["Idempotency-Key"] = key
    url = f"http://127.0.0.1:{PORT[service]}" + path
    req = Request(url, None if body is None else json.dumps(body).encode(), headers, method=method)
    try:
        with urlopen(req, timeout=20) as response:
            return response.status, json.loads(response.read() or b"{}")
    except HTTPError as error:
        return error.code, json.loads(error.read() or b"{}")


def order(key, quantity=1, product=1, merchant=1):
    return api("orders", "/api/v1/orders", dict(merchantId=merchant,
               items=[dict(productId=product, quantity=quantity)]), key)


def status(key):
    return api("orders", "/api/v1/operations/" + key)[1]


def settled(key, expected):
    wait(expected, lambda: status(key).get("state") == expected)
    return status(key)["id"]


def stock():
    return int(sql("catalog", "select stock from products where id=1"))


def key():
    return str(uuid.uuid4())


def main():
    global TOKEN
    if compose("exec","-T","payments","printenv","PAYMENTS_MODE") != "simulator":
        raise SystemExit("The outage demo requires a disposable simulator stack")
    for service in PORT:
        wait(service, lambda: api(service, "/actuator/health")[0] == 200, 200)
    TOKEN = compose("exec", "-T", "orders", "cat", "/keys/operator")
    wait("broker connection", lambda: all(api(s, "/api/v1/monitor")[1]["deadLetters"] >= 0 for s in PORT))
    assert api("orders", "/api/v1/sagas", token="wrong")[0] == 401
    assert api("catalog", "/internal/v1/reservations/" + key(), {}, method="PUT")[0] == 401
    assert order(None)[0] == 400
    assert order("bad")[0] == 400
    before = stock()
    print("1. Stop RabbitMQ, race duplicate checkouts and restart the order producer", flush=True)
    capture = key()
    mode("success")
    compose("stop", "rabbit")
    try:
        with ThreadPoolExecutor(4) as pool:
            receipts = list(pool.map(lambda _: order(capture), range(4)))
        assert all(r == receipts[0] for r in receipts) and receipts[0][0] in (201, 202)
        assert order(capture, 2)[0] == 409
        order_id = settled(capture, "CONFIRMED")
        assert stock() == before-1
        assert sql("orders", f"select count(*) from checkouts where request_key='{capture}' and due is null") == "1"
        pending = sql("orders", f"select count(*) from event_outbox where correlation_id='{capture}' and sent_at is null")
        assert pending == "3", pending
        compose("restart", "orders")
        wait("order restart", lambda: api("orders", "/actuator/health")[0] == 200)
        assert order(capture) == receipts[0]
    finally:
        compose("start", "rabbit")

    def delivered(service, path):
        return api(service, f"/api/v1/{path}?merchantId=1&orderId={order_id}")[1]

    targets = {"shipping": "shipments", "notifications": "emails", "erp": "entries"}
    for service, path in targets.items():
        wait(service + " delivery", lambda: len(delivered(service, path)) == 1)
    wait("outbox confirms", lambda: sql("orders", f"select count(*) from event_outbox where correlation_id='{capture}' and sent_at is null") == "0")
    event = str(uuid.UUID(sql("orders", f"select distinct event_id from event_outbox where correlation_id='{capture}'")))
    print("2. Simulate lost publisher confirmations for", event, flush=True)
    sql("orders", f"update event_outbox set sent_at=null,next_attempt=now() where event_id='{event}'")
    wait("replay", lambda: sql("orders", f"select count(*) from event_outbox where event_id='{event}' and sent_at is null") == "0")
    for service, path in targets.items():
        assert sql(service, f"select count(*) from event_inbox where event_id='{event}'") == "1"
        assert len(delivered(service, path)) == 1

    print("3. Concurrent partial refunds and idempotent receipt replay", flush=True)
    a, b = key(), key()

    def refund(k, amount=60):
        return api("orders", f"/api/v1/orders/{order_id}/refunds", {"amount": amount}, k)

    with ThreadPoolExecutor(2) as pool:
        results = list(pool.map(refund, [a, b]))
    wait("refund cap", lambda: {status(a)["state"],status(b)["state"]} == {"REFUNDED","REFUND_DECLINED"})
    assert refund(a) == results[0] and refund(a, 50)[0] == 409
    wait("credit", lambda: len(delivered("erp", "entries")) == 2)

    print("4. Lost response after capture, definitive decline and cross-merchant isolation", flush=True)
    mode("timeout")
    lost = key()
    order(lost)
    settled(lost, "CONFIRMED")
    assert int(sql("payments", f"select attempts from operations where operation_id='{lost}'")) >= 2
    mode("decline")
    declined = key()
    order(declined)
    settled(declined, "CANCELLED")
    wrong = key()
    order(wrong, merchant=2)
    settled(wrong, "CANCELLED")
    assert stock() == before-2

    print("5. Crash during an unresolved payment and check reservation expiry", flush=True)
    mode("down")
    unknown = key()
    order(unknown)
    wait("unknown", lambda: sql("payments", f"select state from operations where operation_id='{unknown}'") == "UNKNOWN")
    assert stock() == before-3
    compose("kill", "-s", "SIGKILL", "orders")
    try:
        sql("catalog", f"update reservations set expires_at=now()-interval '1 minute' where id='{unknown}'")
        time.sleep(3)
        assert sql("catalog", f"select state from reservations where id='{unknown}'") == "LOCKED"
        mode("success")
    finally:
        compose("start", "orders")
    settled(unknown,"CONFIRMED")
    assert stock() == before-3

    print("6. Expire an abandoned hold and race for the last unit", flush=True)
    code, product = api("catalog","/api/v1/merchants/1/products",dict(name="Last unit",price=5,stock=1))
    assert code == 201
    pid = product["id"]
    hold = key()
    catalog_token = compose("exec", "-T", "orders", "cat", "/keys/catalog")
    assert api("catalog","/internal/v1/reservations/"+hold,
               dict(merchantId=1,items=[dict(productId=pid, quantity=1)]),
               token=catalog_token,method="PUT")[0] == 200
    sql("catalog", f"update reservations set expires_at=now()-interval '1 minute' where id='{hold}'")
    wait("abandoned expiry", lambda: sql("catalog", f"select stock from products where id={int(pid)}") == "1")
    ids = [key(),key()]
    with ThreadPoolExecutor(2) as pool:
        list(pool.map(lambda k: order(k, product=pid), ids))
    wait("one sale", lambda: {status(k)["state"] for k in ids} == {"CONFIRMED","CANCELLED"})
    assert sql("catalog", f"select stock from products where id={int(pid)}") == "0"
    if os.getenv("GITHUB_ACTIONS") == "true":
        check_dead_letters_and_recovery()
        check_circuits()
    print("PASS: seven services, outage, replay, refund cap, reconciliation, crash and stock race",flush=True)


def check_circuits():
    print("8. Verify isolated circuit states, Actuator metrics and recovery", flush=True)
    path = "/actuator/metrics/resilience4j.circuitbreaker.state"
    assert api("orders",path)[0] == 401
    internal = compose("exec","-T","orders","cat","/keys/inbound")
    assert api("orders",path,token=internal)[0] == 200
    before = stock()

    def circuits():
        return api("orders","/api/v1/sagas")[1]["dependencies"]

    compose("stop","merchants")
    ids = [key() for _ in range(4)]
    try:
        for operation in ids:
            assert order(operation)[0] == 202
        wait("merchant circuit opens",lambda: circuits()["merchants"] == "OPEN",20)
        assert circuits()["catalog"] == circuits()["payments"] == "CLOSED"
        assert stock() == before
    finally:
        compose("start","merchants")
    for operation in ids:
        settled(operation,"CONFIRMED")
    assert circuits()["merchants"] == "CLOSED" and stock() == before-4


def check_dead_letters_and_recovery():
    print("7. Verify retries, manual reconciliation and dead-letter routing", flush=True)
    # Force one unsupported contract through an isolated CI stack, never a user's local mailbox.
    bad = key()
    payload = json.dumps(dict(eventId=bad, type="unsupported.v2", correlationId=bad,
                              data={"merchantId":1, "orderId":1}))
    sql("orders", f"""insert into event_outbox(event_id,target,correlation_id,payload)
        values ('{bad}','notifications','{bad}','{payload}')""")
    mode("down")
    review = key()
    order(review)
    wait("provider lookup", lambda: sql("payments",
        f"select state from operations where operation_id='{review}' and claim is null") == "UNKNOWN")
    sql("payments", f"update operations set attempts=11,next_attempt=now() where operation_id='{review}'")
    settled(review,"REVIEW")
    assert sql("catalog",f"select state from reservations where id='{review}'") == "LOCKED"
    mode("success")
    auth = compose("exec","-T","orders","cat","/keys/payments")
    path = "/internal/v1/operations/1/" + review + "/reconcile"
    assert api("payments",path,token=auth,method="PUT")[0] == 202
    wait("manual payment lookup", lambda: sql("payments",
        f"select state from operations where operation_id='{review}'") == "SUCCEEDED")
    settled(review,"CONFIRMED")
    wait("dead letter",lambda: api("notifications","/api/v1/monitor")[1]["deadLetters"] == 1)
    assert sql("notifications",f"select count(*) from event_inbox where event_id='{bad}'") == "0"


if __name__ == "__main__":
    try:
        main()
    finally:
        mode("success")
