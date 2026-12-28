"""Exercise the same Compose network used by developers in a disposable CI project."""
import os
import subprocess as sp

if os.getenv("GITHUB_ACTIONS") != "true":
    raise SystemExit("Run python tests/demo.py against a local demo instead")
os.environ["COMPOSE_PROJECT_NAME"] = "checkout-ci-" + os.environ["GITHUB_RUN_ID"]
sp.run(["./gradlew", ":payments:test", "--rerun"], check=True,
       env=dict(os.environ, LEDGER_TEST_URL=os.environ["SPRING_DATASOURCE_URL"],
                PGUSER=os.environ["SPRING_DATASOURCE_USERNAME"],
                PGPASSWORD=os.environ["SPRING_DATASOURCE_PASSWORD"]))
try:
    sp.run(["docker", "compose", "up", "--build", "-d"], check=True)
    sp.run(["python3", "tests/demo.py"], check=True)
except sp.CalledProcessError:
    sp.run(["docker", "compose", "logs", "--tail", "60"])
    raise
finally:
    sp.run(["docker", "compose", "down", "-v"])
