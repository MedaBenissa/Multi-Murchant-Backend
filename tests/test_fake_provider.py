import os
import sys
import tempfile
import unittest
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from unittest.mock import patch

sys.path.insert(0,str(Path(__file__).resolve().parents[1] / "simulators" / "payment-provider"))
with patch.dict(os.environ, PROVIDER_TOKEN="test-only"):
    import server


class ProviderTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        server.DATABASE = str(Path(temp.name)/"test.db")
        server.initialize()

    def test_timeout_after_commit_and_restart(self):
        with server.closing(server.sqlite3.connect(server.DATABASE)) as db:
            db.execute("insert into simulation values ('timeout')")
            db.commit()
        self.assertTrue(server.execute("same", {"amount": 99})[2])
        server.initialize()
        self.assertEqual(server.execute("same")[1]["state"],"SUCCEEDED")
        self.assertEqual(server.execute("same", {"amount": 100})[0],409)

    def test_concurrent_replays(self):
        with ThreadPoolExecutor(8) as pool:
            replies = list(pool.map(lambda i: server.execute("same", {"amount": 99}),range(16)))
        self.assertTrue(all(r[0] == 200 for r in replies))
        with server.closing(server.sqlite3.connect(server.DATABASE)) as db:
            self.assertEqual(db.execute("select count(*) from records").fetchone()[0],1)


if __name__ == "__main__":
    unittest.main()
