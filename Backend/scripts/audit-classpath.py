"""Check Maven coordinates from a verified build against OSV. No source or secrets are sent."""
import json
import os
from pathlib import Path
import urllib.request
import xml.etree.ElementTree as ET
import zipfile
import argparse

parser = argparse.ArgumentParser()
parser.add_argument("--fail-on-high", action="store_true")
options = parser.parse_args()

root = Path(__file__).resolve().parents[1]
report = next((root / "target/surefire-reports").glob("TEST-*.xml"))
classpath = ET.parse(report).find(".//property[@name='java.class.path']").get("value")
with zipfile.ZipFile(next((root / "target").glob("*.jar"))) as jar:
    packaged = {Path(p).name for p in jar.namelist() if p.startswith("BOOT-INF/lib/") and p.endswith(".jar")}

repository = Path(os.environ.get("QA_MAVEN_REPO", root / ".local/repository")).resolve()
paths = {Path(p) for p in classpath.split(os.pathsep) if p.endswith(".jar")}
packages = {}
# Spring Boot's packager embeds this helper directly from its plugin.
embedded = {n for n in packaged if n.startswith("spring-boot-jarmode-tools-")}
for name in embedded:
    version = name.removeprefix("spring-boot-jarmode-tools-").removesuffix(".jar")
    packages["org.springframework.boot:spring-boot-jarmode-tools", version] = "runtime"
missing = packaged - embedded - {p.name for p in paths}
paths.update(p for p in repository.rglob("*.jar") if p.name in missing)
if packaged - embedded - {p.name for p in paths}:
    raise RuntimeError("Could not identify all packaged JARs")
for path in sorted(paths):
    if not path.is_relative_to(repository):
        continue
    parts = path.relative_to(repository).parts
    name = ".".join(parts[:-3]) + ":" + parts[-3]
    packages[name, parts[-2]] = "runtime" if path.name in packaged else "test"
queries = [{"version": v, "package": {"name": n, "ecosystem": "Maven"}} for n, v in packages]
request = urllib.request.Request("https://api.osv.dev/v1/querybatch", data=json.dumps({"queries": queries}).encode(),
                                 headers={"Content-Type": "application/json"})
with urllib.request.urlopen(request, timeout=45) as response:
    results = json.load(response)["results"]
findings = [{"name": n, "version": v, "scope": scope, "ids": [x["id"] for x in result["vulns"]]}
            for ((n, v), scope), result in zip(packages.items(), results, strict=True) if result.get("vulns")]
severities = {}
for finding in findings:
    for identifier in finding["ids"]:
        if identifier not in severities:
            with urllib.request.urlopen("https://api.osv.dev/v1/vulns/" + identifier, timeout=30) as response:
                severities[identifier] = json.load(response).get("database_specific", {}).get("severity", "UNKNOWN")
    finding["severities"] = {identifier: severities[identifier] for identifier in finding["ids"]}
print(json.dumps({"coordinates": len(packages), "packagedJars": len(packaged), "findings": findings}, indent=2))
if options.fail_on_high and any(value in ("HIGH", "CRITICAL", "UNKNOWN") for value in severities.values()):
    raise SystemExit(1)
