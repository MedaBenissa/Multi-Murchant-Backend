"""Exercise the same Compose network used by developers in a disposable CI project."""
import os
import subprocess as sp
import tempfile

if os.getenv("GITHUB_ACTIONS") != "true":
    raise SystemExit("Run python tests/demo.py against a local demo instead")
os.environ["COMPOSE_PROJECT_NAME"] = "checkout-ci-" + os.environ["GITHUB_RUN_ID"]
sp.run(["./gradlew", ":payments:test", "--rerun"], check=True,
       env=dict(os.environ, LEDGER_TEST_URL=os.environ["SPRING_DATASOURCE_URL"],
                PGUSER=os.environ["SPRING_DATASOURCE_USERNAME"],
                PGPASSWORD=os.environ["SPRING_DATASOURCE_PASSWORD"]))
with tempfile.TemporaryDirectory() as env:
    sp.run(["python3","-m","venv",env],check=True)
    python = env+"/bin/python"
    sp.run([python,"-m","pip","install","psycopg[binary]==3.3.11"],check=True)
    sp.run([python,"-m","tests.import_check"],check=True)
try:
    sp.run(["docker", "compose", "up", "--build", "-d"], check=True)
    sp.run(["python3", "tests/demo.py"], check=True)
    with tempfile.TemporaryDirectory() as env:
        sp.run(["python3","-m","venv",env],check=True)
        python=env+"/bin/python"
        sp.run([python,"-m","pip","install","playwright==1.56.0"],check=True)
        sp.run([python,"tests/storefront.py"],check=True)
except sp.CalledProcessError:
    sp.run(["docker", "compose", "logs", "--tail", "60"])
    raise
finally:
    sp.run(["docker", "compose", "down", "-v"])
