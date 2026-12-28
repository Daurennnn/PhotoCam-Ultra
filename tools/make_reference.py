#!/usr/bin/env python3
"""Writes docs/REFERENCE.md: every class and function with the comment above it in the code, and a link to its line.
Usage: make_reference.py [--check]   (--check: only say whether the file is up to date, for the automatic build)"""
import glob, os, re, sys
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__))); os.chdir(ROOT)
SRC = "app/src/main/java/com/photocamultra"; OUT = "docs/REFERENCE.md"
# The folders below SRC, in reading order.
GROUPS = [("Camera screen (screen/)", "MainActivity OverlayView GlPreview EdgeBlur Ui Views FocusMap FilterStrip Tutorial Lessons Help ShortcutTile"),
          ("Camera (camera/)", "CameraController Lenses Frames Analyzer Scopes Tracker Faces Sounds Battery"),
          ("Merging (merging/)", "MergePlan Merge Stackers Align Par"), ("Colour (colour/)", "Looks FilmFx Luts"),
          ("Files (files/)", "DngWriter LJpeg Storage PhotoEdit Develop TimelapseVideo Cleanup"),
          ("Settings (settings/)", "Prefs Presets SettingsActivity FolderIcon"), ("Other screens (pages/)", "GalleryActivity SelfTestActivity Crash")]
DECL = re.compile(r"^(\s*)((?:(?:private|internal|override|inline|enum|data|abstract|open|sealed|protected|lateinit|const|@\w+(?:\([^)]*\))?)\s+)*)(class|object|interface|fun)\s+(?:<[^>]*>\s*)?([\w.<>]+)(.*)")

def head(s):
    """The declaration up to its body."""
    depth = 0
    for i, c in enumerate(s):
        if c in "(<[": depth += 1
        elif c in ")]": depth -= 1
        elif c == ">" and s[i - 1] != "-": depth -= 1
        elif depth <= 0 and (c == "{" or c == "=" ): return s[:i]
    return s
def clean(c): return re.sub(r"\s+", " ", " ".join(re.sub(r"^\s*(/\*\*?|\*/|\*|//)\s?|\*/\s*$", "", l).strip() for l in c)).strip()

def file(path):
    out = []; doc = []; inside = False
    for n, l in enumerate(open(path, encoding="utf-8"), 1):
        t = l.strip()
        if inside: doc.append(l); inside = "*/" not in l; continue
        if t.startswith("/*"): doc = [l]; inside = "*/" not in l[l.index("/*") + 2:]; continue
        if t.startswith("//") and not t.startswith("// --"): doc = doc + [l] if doc and doc[-1].strip().startswith("//") else [l]; continue
        m = DECL.match(l)
        if m and len(m[1]) <= 8:
            kind = m[3]; name = m[4]; ov = "override" in m[2]
            text = clean(doc)
            if kind != "fun" or text or (len(m[1]) <= 4 and not ov):
                sig = re.sub(r"\s+", " ", head((m[4] + m[5]).split("//")[0])).strip()
                out.append((len(m[1]) // 4, kind, name, sig if len(sig) < 170 else sig[:166] + " …", text, n))
        if t and not t.startswith("@"): doc = []
    return out

files = {os.path.basename(f)[:-3]: f for f in sorted(glob.glob(SRC + "/**/*.kt", recursive=True))}
used = {n for _, g in GROUPS for n in g.split()}
groups = GROUPS + ([("More", " ".join(sorted(set(files) - used)))] if set(files) - used else [])
o = ["# Code reference", "", "Every class and function, with the explanation from the code and a link to it. Made by `python3 tools/make_reference.py`: don't edit",
     "this file, improve the comment in the code instead. For the ideas behind it, read [HOW_IT_WAS_MADE.md](HOW_IT_WAS_MADE.md).", ""]
total = told = 0
for g, names in groups:
    o += [f"- **{g}**: " + " · ".join(f"[{n}](#{n.lower()}kt)" for n in names.split() if n in files)]
for g, names in groups:
    o += ["", f"# {g}"]
    for n in names.split():
        if n not in files: continue
        o += ["", f"## {n}.kt", ""]
        for lv, kind, name, sig, text, line in file(files[n]):
            total += 1; told += bool(text)
            link = f"[`{sig if kind == 'fun' else kind + ' ' + sig}`](../{files[n]}#L{line})"
            o.append("  " * min(lv, 2) + f"- {link}" + (f": {text.replace('<', '&lt;')}" if text else ""))
text = "\n".join(o) + "\n"
if "--check" in sys.argv:
    # Line numbers may differ; the functions and their explanations may not.
    strip = lambda s: re.sub(r"#L\d+\)", ")", s)
    ok = os.path.exists(OUT) and strip(open(OUT, encoding="utf-8").read()) == strip(text)
    print("reference is up to date" if ok else "docs/REFERENCE.md is old: run python3 tools/make_reference.py"); sys.exit(0 if ok else 1)
open(OUT, "w", encoding="utf-8").write(text); print(f"{total} classes and functions, {told} with an explanation")
