"""One instance per database owner. The AMQP relay never connects to a peer database."""
import json
import os
from pathlib import Path
import random
import time
from urllib.request import Request, urlopen
import uuid
import pika
import psycopg

OWNER = os.environ["OWNER"]
INCOMING = "payment.request.v1" if OWNER == "payments" else "payment.outcome.v1"
OUTGOING = "payment.outcome.v1" if OWNER == "payments" else "payment.request.v1"
TARGET = "http://payments:8080/internal/v1/operations" if OWNER == "payments" else "http://commerce:8080/internal/v1/payment-outcomes"


def secret(name):
    return Path("/keys", name).read_text().strip()


def log(event, **fields):
    print(json.dumps(dict(owner=OWNER, event=event, **fields)))


def topology(ch):
    for route in (INCOMING, OUTGOING):
        ch.queue_declare(queue=route+".dead", durable=True)
        ch.queue_declare(queue=route, durable=True, arguments={
            "x-dead-letter-exchange": "", "x-dead-letter-routing-key": route+".dead"})
        for seconds in (2, 8, 30):
            ch.queue_declare(queue=route+f".retry.{seconds}", durable=True, arguments={
                "x-message-ttl": seconds*1000, "x-dead-letter-exchange": "",
                "x-dead-letter-routing-key": route})
    ch.confirm_delivery()


def publish(ch, route, payload, event_id, trace, attempts=0):
    # BlockingChannel raises NackError / UnroutableError in confirm mode.
    ch.basic_publish(exchange="", routing_key=route, body=payload, mandatory=True,
                     properties=pika.BasicProperties(delivery_mode=2, content_type="application/json",
                         message_id=str(event_id), correlation_id=str(trace), headers={"attempts": attempts}))


def forward(db, ch):
    claim = uuid.uuid4()
    row = db.execute("""
        with due as (select event_id from payment_outbox where sent_at is null
          and next_attempt <= now() order by next_attempt limit 1 for update skip locked)
        update payment_outbox o set claim=%s, attempts=attempts+1,
          next_attempt=now()+interval '10 seconds' from due where o.event_id=due.event_id
        returning o.event_id, o.correlation_id, o.payload
        """, (claim,)).fetchone()
    if not row:
        return
    event_id, trace, payload = row
    publish(ch, OUTGOING, payload, event_id, trace)
    db.execute("update payment_outbox set sent_at=now() where event_id=%s and claim=%s", (event_id, claim))
    log("confirmed", eventId=str(event_id), correlationId=str(trace))


class ReceiverBreaker:
    """The loop is single threaded, so only one probe runs after cooldown."""
    def __init__(self):
        self.failures = 0
        self.until = 0

    def success(self):
        self.failures = 0
        self.until = 0

    def failure(self):
        self.failures += 1
        if self.failures >= 3:
            self.until = time.monotonic() + 5


receiver = ReceiverBreaker()


def consume(ch):
    if time.monotonic() < receiver.until:
        return
    method, props, body = ch.basic_get(INCOMING, auto_ack=False)
    if not method:
        return
    try:
        envelope = json.loads(body)
        if envelope["type"] != INCOMING or envelope["eventId"] != props.message_id:
            raise ValueError("envelope mismatch")
        headers = {"Content-Type": "application/json", "Authorization": "Bearer " + secret("inbound"),
                   "Idempotency-Key": envelope["operation"]["operationId"],
                   "X-Correlation-Id": props.correlation_id}
        with urlopen(Request(TARGET, data=body, headers=headers), timeout=5) as response:
            if response.status not in (202, 204):
                raise ValueError("consumer did not commit")
        receiver.success()
    except Exception as error:
        receiver.failure()
        attempt = int((props.headers or {}).get("attempts", 0))
        destination = INCOMING + (f".retry.{(2, 8, 30)[attempt]}" if attempt < 3 else ".dead")
        log("deferred", reason=type(error).__name__, route=destination, eventId=props.message_id)
        publish(ch, destination, body, props.message_id, props.correlation_id, attempt+1)
    # A connection loss before this ack redelivers the event to the transactional inbox.
    ch.basic_ack(method.delivery_tag)


def run():
    delay = 1
    while True:
        broker = None
        try:
            broker = pika.BlockingConnection(pika.ConnectionParameters("rabbit", heartbeat=20,
                credentials=pika.PlainCredentials("relay", secret("broker")),
                blocked_connection_timeout=8, socket_timeout=3, stack_timeout=6))
            ch = broker.channel()
            topology(ch)
            with psycopg.connect(host="db", dbname=OWNER, user=OWNER, password=secret("db"),
                                 connect_timeout=3, autocommit=True, options="-c statement_timeout=5000") as db:
                report = 0
                while True:
                    forward(db, ch)
                    consume(ch)
                    if time.monotonic() >= report:
                        backlog, age = db.execute("""select count(*), coalesce(extract(epoch from
                           now()-min(created_at)),0)::int from payment_outbox where sent_at is null""").fetchone()
                        dead = ch.queue_declare(queue=INCOMING+".dead", passive=True).method.message_count
                        log("health", backlog=backlog, oldestSeconds=age, deadLetters=dead)
                        report = time.monotonic()+15
                    delay = 1
                    broker.sleep(0.15)
        except Exception as error:
            log("reconnect", reason=type(error).__name__)
            if broker and broker.is_open:
                try:
                    broker.close()
                except Exception:
                    pass
            time.sleep(random.uniform(0.5, delay))
            delay = min(delay*2, 15)


if __name__ == "__main__":
    run()
