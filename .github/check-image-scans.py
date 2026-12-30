"""Fail closed on missing Trivy reports, missing scans or release-blocking findings."""
import json
import sys
from pathlib import Path

directory = Path(sys.argv[1])
blocked = False
for module in ("directory", "inventory", "incident", "main"):
    report = json.loads((directory / f"{module}.json").read_bytes())
    results = report["Results"]
    classes = {result["Class"] for result in results}
    if not {"os-pkgs", "lang-pkgs"} <= classes:
        raise SystemExit(f"{module} missing OS or application package scan")
    findings = [
        item for result in results for item in result.get("Vulnerabilities", [])
        if item["Severity"] in {"CRITICAL", "HIGH"}
    ]
    print(f"{module} HIGH/CRITICAL findings: {len(findings)}")
    for item in findings:
        print(item["Severity"], item["VulnerabilityID"], item["PkgName"], item["InstalledVersion"])
    blocked |= bool(findings)
sys.exit(int(blocked))
