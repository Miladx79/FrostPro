#!/usr/bin/env python3
"""Turns `am instrument -r` raw output into a markdown table; exit 1 when a test failed or the run crashed."""
import re, sys
path, cls = sys.argv[1], sys.argv[2]
text = open(path, errors="replace").read()
tests, cur = [], {}
for line in text.splitlines():
    m = re.match(r"INSTRUMENTATION_STATUS: (\w+)=(.*)", line)
    if m:
        cur[m.group(1)] = m.group(2)
        if m.group(1) == "stack":
            cur["stack_first"] = m.group(2)
        continue
    m = re.match(r"INSTRUMENTATION_STATUS_CODE: (-?\d+)", line)
    if m:
        code = int(m.group(1))
        if code != 1 and "test" in cur:  # 1 = started
            tests.append((cur.get("test"), {0: "pass", -1: "ERROR", -2: "FAIL", -3: "ignored", -4: "skipped"}.get(code, str(code)), cur.get("stack_first", "")))
        if code != 1:
            cur = {}
ok = True
print(f"\n## {cls}\n\n| test | result | message |\n|---|---|---|")
for name, res, msg in tests:
    if res in ("ERROR", "FAIL"):
        ok = False
    print(f"| {name} | {res} | {msg[:300].replace('|', '/')} |")
crash = re.search(r"INSTRUMENTATION_RESULT: shortMsg=(.*)", text) or re.search(r"(Process crashed.*)", text)
if crash:
    ok = False
    print(f"| (run) | CRASH | {crash.group(1)[:300]} |")
if not tests and not crash:
    ok = False
    print("| (run) | NO RESULTS | see raw output |")
if "FAILURES!!!" in text:
    ok = False
sys.exit(0 if ok else 1)
