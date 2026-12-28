"""Generate demo secrets once per named volume. Each application mounts only its own files."""
import base64
import os
from pathlib import Path
import secrets


def key(directory, name, shared=None):
    f = Path("/keys", directory, name)
    if not f.exists():
        f.write_text(shared or secrets.token_hex(32))
        f.chmod(0o444)
    return f.read_text()


key("db", "admin")
for owner in ("payments", "commerce"):
    key(owner, "db", key("db", owner))
    key(owner, "inbound")
    key(owner, "broker", key("rabbit", "broker"))
key("payments", "provider", key("provider", "token"))
key("commerce", "digital", base64.b64encode(os.urandom(32)).decode())

key("commerce", "storage")
