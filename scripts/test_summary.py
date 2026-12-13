"""Prints a short Markdown summary of JUnit XML results for the GitHub step summary."""
import glob
import os
import sys
import xml.etree.ElementTree as ET

root = sys.argv[1] if len(sys.argv) > 1 else "."
tests = fails = 0
failed = []
for path in glob.glob(os.path.join(root, "**", "*.xml"), recursive=True):
    suite = ET.parse(path).getroot()
    for case in suite.iter("testcase"):
        tests += 1
        if case.find("failure") is not None or case.find("error") is not None:
            fails += 1
            failed.append(f"{case.get('classname')}.{case.get('name')}")
print(f"### Unit tests: {tests - fails} of {tests} passed")
for f in failed:
    print(f"- failed: `{f}`")
