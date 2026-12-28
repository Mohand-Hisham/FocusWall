"""Turns failed tests and lint errors into annotations, so they can be read without downloading logs."""
import glob
import json
import re
import xml.etree.ElementTree as ET


def error(title, text):
    text = text[:3000].replace("%", "%25").replace("\r", "").replace("\n", "%0A")
    print(f"::error title={title}::{text}")


for path in glob.glob("**/build/**/TEST-*.xml", recursive=True):
    for case in ET.parse(path).getroot().iter("testcase"):
        for kind in ("failure", "error"):
            found = case.find(kind)
            if found is not None:
                name = re.sub(r"[,:]", " ", f"{case.get('classname')} {case.get('name')}")
                error(name, found.text or found.get("message", ""))

for path in glob.glob("**/build/reports/lint-results-*.sarif", recursive=True):
    for run in json.load(open(path, encoding="utf-8"))["runs"]:
        for result in run["results"]:
            if result.get("level") == "error":
                error("Lint " + result["ruleId"], result["message"]["text"])
