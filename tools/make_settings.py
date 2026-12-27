#!/usr/bin/env python3
"""Writes docs/SETTINGS.md: every setting of the app, read from SettingsActivity.kt, so the list can't miss one.
Usage: make_settings.py [--check]   (--check: only say whether the file is up to date, for the automatic build)"""
import os, re, sys
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__))); os.chdir(ROOT)
SRC = "app/src/main/java/com/photocamultra/"; OUT = "docs/SETTINGS.md"
src = open(SRC + "settings/SettingsActivity.kt", encoding="utf-8").read(); help_ = open(SRC + "screen/Help.kt", encoding="utf-8").read()
# Folder of the home page -> its pages, as the person sees them.
groups = [(n, sub, re.findall(r'"([^"]+)"', pages)) for n, sub, pages in re.findall(r'Group\("([^"]+)", "([^"]+)", listOf\(([^)]*)\)', src)]
explain = dict(re.findall(r'^\s*"([^"\n]+)" to "((?:[^"\\]|\\.)*)"', help_, re.M))
STR = r'"((?:[^"\\]|\\.)*)"'
def text(s): return re.sub(r"\s+", " ", re.sub(r"\$\{[^}]*\}|\$\w+", "…", s).replace("\\n", " ").replace('\\"', '"')).replace("|", "\\|").strip()
o = ["# Every setting", "", "All switches and choices of the settings, in the order of the app. Made by `python3 tools/make_settings.py` from the code: don't edit this file.",
     "Harder settings have a **?** in the app; its text is in the last column. The camera screen itself is explained in the [user guide](USER_GUIDE.md).", ""]
n = 0; head = o; pages = {}; o = []
for m in re.finditer(r'^\s*(?:"([A-Z][^"\n]*)" -> \{\s*$|section\(' + STR + r'\)|(toggle|choice|slider|action|text)\(' + STR + r'(.*)$)', src, re.M):
    page, sec, kind, title, rest = m[1], m[2], m[3], m[4], m[5] or ""
    if page: pages[page] = o = []; continue
    if sec: o += ["", f"### {sec}", "", "| Setting | Choices | What it does | More |", "|---|---|---|---|"]; continue
    if not o[-1].startswith("|"): continue
    body = src[m.end(4) + 1:m.end(4) + 900].split("\n        ")[0:2]; body = " ".join(body)
    opts = ""
    if kind == "toggle": opts = "on / off"
    elif kind == "choice":
        l = re.match(r",\s*listOf\(((?:\s*" + STR + r"\s*,?)+)\)", rest)
        opts = " · ".join(text(x) for x in re.findall(STR, l[0])) if l else "list"
        rest = rest[l.end():] if l else rest
    elif kind == "text": opts = "text"
    elif kind == "slider": opts = "number"
    else: opts = "button"
    d = re.search(r'(?:^|[,{(]|else)\s*' + STR, rest.split("{ prefs", 1)[0] if kind != "action" else rest)
    desc = text(d[1]) if d and len(d[1]) > 8 and "$" not in d[1][:14] else ""
    o.append(f"| **{text(title)}** | {opts} | {desc} | {text(explain.get(title, ''))} |"); n += 1
o = head
for name, sub, ps in groups:
    if any(pages.get(x) for x in ps): o += ["", f"## {name}", "", sub + "."] + [l for x in ps for l in pages.get(x, [])]
# Sections without a plain setting (lists the person fills) are left out.
out = "\n".join(o) + "\n"; out = re.sub(r"### [^\n]*\n\n\| Setting[^\n]*\n\|---[^\n]*\n(?!\|)", "", out)
out = re.sub(r"\n{3,}", "\n\n", re.sub(r"\n## [^\n]*\n\s*(?=\n## )", "\n", out))
if "--check" in sys.argv:
    ok = os.path.exists(OUT) and open(OUT, encoding="utf-8").read() == out
    print("settings list is up to date" if ok else "docs/SETTINGS.md is out of date: run python3 tools/make_settings.py"); sys.exit(0 if ok else 1)
open(OUT, "w", encoding="utf-8").write(out); print(n, "settings")
