"""Drop UI nodes that sit under SONARA's floating glass bars from a uiautomator dump.

With the glass look, lists run full height and scroll underneath the frosted mini player and tab bar.
Those rows are in the UI tree but covered, so a tap on them would land on the bars. Removing them
gives the test the same view a person has. The bars carry the test tag "glass_bars".
Does nothing when the glass look is off (no such node).
"""
import re
import sys
import xml.etree.ElementTree as ET

path = sys.argv[1]
tree = ET.parse(path)
root = tree.getroot()


def bounds(n):
    return list(map(int, re.findall(r"\d+", n.get("bounds") or "[0,0][0,0]")))


bars = next((n for n in root.iter("node") if (n.get("resource-id") or "").endswith("glass_bars")), None)
if bars is None:
    sys.exit(0)
top = bounds(bars)[1]
parent = {c: p for p in root.iter() for c in p}
keep = set(bars.iter())
n = bars
while n in parent:  # never drop the containers that hold the bars
    n = parent[n]
    keep.add(n)
gone = 0
for n in list(root.iter("node")):
    if n in keep or n not in parent:
        continue
    x1, y1, x2, y2 = bounds(n)
    if (y1 + y2) // 2 >= top:
        parent[n].remove(n)
        gone += 1
tree.write(path, encoding="utf-8", xml_declaration=True)
print(f"hid {gone} nodes under the glass bars", file=sys.stderr)
