"""Start the release JARs on a disposable PostgreSQL database and test API isolation."""

from contextlib import ExitStack
from pathlib import Path
import os
import subprocess
import tempfile
import time
from urllib.error import HTTPError
from urllib.request import urlopen


def stop(process):
    process.terminate()
    try:
        process.wait(timeout=15)
    except subprocess.TimeoutExpired:
        process.kill()
        process.wait()


def status(path):
    try:
        with urlopen("http://127.0.0.1:18080" + path, timeout=5) as response:
            return response.status
    except HTTPError as error:
        return error.code


def main():
    if not os.environ["SPRING_DATASOURCE_URL"].startswith("jdbc:postgresql://127.0.0.1:"):
        raise ValueError("Use an isolated local test database")
    env = dict(os.environ, SPRING_PROFILES_ACTIVE="production", PORT="18080",
               CLERK_ISSUER="https://auth.test.invalid",
               CLERK_JWK_SET_URI="https://auth.test.invalid/.well-known/jwks.json",
               CLOUDFLARE_R2_ENDPOINT="https://r2.test.invalid",
               CLOUDFLARE_R2_ACCESS_KEY_ID="test-access",
               CLOUDFLARE_R2_SECRET_ACCESS_KEY="test-secret",
               CLOUDFLARE_R2_PUBLIC_BASE_URL="https://cdn.test.invalid",
               CLOUDFLARE_R2_BUCKET_NAME="test-public",
               CLOUDFLARE_R2_PRIVATE_BUCKET="test-private")
    with tempfile.TemporaryDirectory() as tmp, ExitStack() as stack:
        processes = {}
        for role in ("api", "orders", "billing", "erp"):
            jar = Path(f"services/{role}/build/libs/multi-merchant-{role}.jar").resolve(strict=True)
            log = Path(tmp, role + ".log")
            output = stack.enter_context(log.open("wb"))
            process = subprocess.Popen(
                ["java", "-Xmx384m", "-jar", str(jar), "--server.address=127.0.0.1"],
                cwd=tmp, env=env, stdout=output, stderr=subprocess.STDOUT)
            stack.callback(stop, process)
            processes[role] = (process, log)
            for _ in range(120):
                lines = log.read_text(errors="replace")
                if process.poll() is not None or "Started " in lines:
                    break
                time.sleep(1)
            if process.poll() is not None or "Started " not in lines:
                raise RuntimeError(f"{role} startup failed\n{lines[-8000:]}")
            if role == "api":
                for path, expected in (("/actuator/health", 200), ("/api/v1/merchants", 401)):
                    actual = status(path)
                    if actual != expected:
                        raise RuntimeError(f"{path} returned {actual}, expected {expected}")
            else:
                if "Tomcat started" in lines or "DbMigrate" in lines:
                    raise RuntimeError(f"{role} started an HTTP listener or ran migrations")
            print(f"{role} started", flush=True)

        time.sleep(3)
        for role, (process, log) in processes.items():
            lines = log.read_text(errors="replace")
            if process.poll() is not None or " ERROR " in lines:
                raise RuntimeError(f"{role} failed\n{lines[-6000:]}")


if __name__ == "__main__":
    main()
    if os.getenv("GITHUB_ACTIONS") == "true":
        subprocess.run(["./gradlew", ":payment-service:test", "--rerun"], check=True,
                       env=dict(os.environ, LEDGER_TEST_URL=os.environ["SPRING_DATASOURCE_URL"],
                                PGUSER=os.environ["SPRING_DATASOURCE_USERNAME"],
                                PGPASSWORD=os.environ["SPRING_DATASOURCE_PASSWORD"]))

        os.environ["COMPOSE_PROJECT_NAME"] = "payments-ci-" + os.environ["GITHUB_RUN_ID"]
        subprocess.run(["python3","tests/test_fake_provider.py"],check=True)
        try:
            subprocess.run(["docker", "compose","up","--build","-d"], check=True)
            subprocess.run(["python3","tests/payments_demo.py"],check=True)
        except subprocess.CalledProcessError:
            subprocess.run(["docker","compose","logs","--tail","40","payments","commerce",
                            "payments-relay","commerce-relay","db"])
            raise
        finally:
            subprocess.run(["docker","compose","down","-v"])
