#!/usr/bin/env python3
"""Checks what compiling won't catch: app/src components missing from the manifest (they crash only
when started) and app/ source directories nothing builds. Exits 1, listing them."""

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent
APP = ROOT / "app"
problems = []

built = set()
for script in (ROOT / "gradle").glob("*/build.gradle.kts"):
    built |= {d.split("/")[0] for d in re.findall(r'app\.resolve\("([^"]+)"\)', script.read_text())}
for d in sorted(APP.iterdir()):
    if d.is_dir() and d.name not in built and any(d.rglob("*.kt")):
        problems.append(f"app/{d.name} has Kotlin sources nothing builds")

declared = set(re.findall(r'<(?:activity|service|receiver|provider)\s[^>]*?android:name="[^"]*?\.?(\w+)"',
                          (APP / "generic/AndroidManifest.xml").read_text(), re.S))
for source in sorted((APP / "src").rglob("*.kt")):
    for component in re.findall(r"^class (\w+)\s*:\s*\w*(?:Activity|Service|Receiver|Provider)\(",
                                source.read_text(), re.M):
        if component not in declared:
            problems.append(f"{component} (app/src) isn't in the manifest")

for problem in problems:
    print(problem, file=sys.stderr)
sys.exit(1 if problems else 0)
