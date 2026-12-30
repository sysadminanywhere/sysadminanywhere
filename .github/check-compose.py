"""Check the production deployment with optional database and cron settings cleared."""
import json
import os
from pathlib import Path
import subprocess

root = Path(__file__).resolve().parents[1]
version = (root / "VERSION").read_text().strip()
env = dict(os.environ, DB_NAME="", INVENTORY_SCAN_CRON="", WEF_SCAN_CRON="")
services = json.loads(subprocess.check_output(
    ["docker", "compose", "--env-file", ".env.example", "config", "--format", "json"],
    cwd=root / "docker/prod", env=env,
))["services"]

assert services["db"]["environment"]["POSTGRES_DB"] == "sysadminanywhere"
assert services["sysadminanywhere"]["environment"]["DB_BASE"] == "sysadminanywhere"
assert services["n8n"]["depends_on"]["db"]["condition"] == "service_healthy"
for name in ("inventory", "incident"):
    assert services[name]["environment"]["SCAN_CRON"] == "0 0 0 * * *", name
for name in ("directory", "inventory", "incident", "sysadminanywhere"):
    assert services[name]["image"] == f"sysadminanywhere/{name}:{version}", name
