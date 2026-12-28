"""Local-only provider. Its SQLite ledger survives lost replies and process restarts."""
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import hmac
import json
import os
import sqlite3
import time
from contextlib import closing

DATABASE = os.getenv("LEDGER_FILE", "/data/provider.db")
TOKEN = os.environ["PROVIDER_TOKEN"]


def initialize():
    with closing(sqlite3.connect(DATABASE)) as db:
        db.execute("create table if not exists records (ref text primary key, operation text, state text)")
        db.execute("create table if not exists simulation (mode text)")


def execute(ref, operation=None):
    with closing(sqlite3.connect(DATABASE, isolation_level=None)) as db:
        db.execute("begin immediate")
        mode = (db.execute("select mode from simulation").fetchone() or ["success"])[0]
        if mode == "down":
            return 503, {}, False
        existing = db.execute("select operation,state from records where ref=?", (ref,)).fetchone()
        if existing:
            saved, state = existing
            if operation is not None and json.loads(saved) != operation:
                return 409, {}, False
            return 200, dict(operation=json.loads(saved), state=state), False
        if operation is None:
            return 200, dict(state="ABSENT"), False
        state = "DECLINED" if mode == "decline" else "SUCCEEDED"
        db.execute("insert into records values(?,?,?)", (ref, json.dumps(operation), state))
        db.commit()
        return 200, dict(operation=operation, state=state), mode == "timeout"


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def reply(self, status, body):
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.end_headers()
        try:
            self.wfile.write(json.dumps(body).encode())
        except (BrokenPipeError, ConnectionResetError):
            pass

    def do_GET(self):
        if self.path == "/health":
            return self.reply(200, {})
        if not hmac.compare_digest(self.headers.get("Authorization", ""), "Bearer " + TOKEN):
            return self.reply(401, {})
        if self.path == "/mode" and self.command == "POST":
            mode = self.headers.get("Mode")
            if mode not in ("success", "down", "timeout", "decline"):
                return self.reply(400, {})
            with closing(sqlite3.connect(DATABASE)) as db:
                db.execute("delete from simulation")
                db.execute("insert into simulation values (?)", (mode,))
                db.commit()
            return self.reply(200, {"mode": mode})
        if self.path == "/count":
            with closing(sqlite3.connect(DATABASE)) as db:
                return self.reply(200, {"count": db.execute("select count(*) from records").fetchone()[0]})
        parts = self.path.split("/")
        if len(parts) != 4 or parts[1] != "v1" or self.headers.get("Idempotency-Key") != parts[3]:
            return self.reply(400, {})
        op = None
        if self.command == "POST":
            op = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
            if str(op["merchantId"]) != parts[2] or op["operationId"] != parts[3]:
                return self.reply(409, {})
        status, body, delay = execute(self.path, op)
        if delay:
            time.sleep(5)
        self.reply(status, body)

    do_POST = do_GET


if __name__ == "__main__":
    initialize()
    ThreadingHTTPServer(("0.0.0.0", 8090), Handler).serve_forever()
