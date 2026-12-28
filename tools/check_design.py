#!/usr/bin/env python3
"""Checks the design tokens: every text colour must reach 4.5 : 1 (WCAG AA) on the surfaces it may stand on, in all theme colours;
borders and focus rings 3 : 1. Also finds small grey texts in the code that go round the tokens. Run: python3 tools/check_design.py"""
import glob, os, re, sys
os.chdir(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")); src = {f: open(f, encoding="utf-8").read() for f in glob.glob("app/src/main/java/**/*.kt", recursive=True)}
ui = next(s for f, s in src.items() if f.endswith("/Ui.kt")); th = next(s for s in src.values() if "object Theme {" in s)
rgb = lambda h: tuple(int(h[-6:][i:i + 2], 16) for i in (0, 2, 4))
def lum(c): return sum(k * (v / 255 / 12.92 if v / 255 <= .03928 else ((v / 255 + .055) / 1.055) ** 2.4) for k, v in zip((.2126, .7152, .0722), c))
def ratio(a, b): x, y = sorted((lum(a), lum(b)), reverse=True); return (x + .05) / (y + .05)
mix = lambda a, b, t: tuple(int(x * (1 - t) + y * t) for x, y in zip(a, b))
tok = {n: rgb(h) for n, h in re.findall(r"const val ([A-Z_]+) = 0xFF([0-9A-F]{6})", ui)}; accents = [rgb(h) for h in re.findall(r"0xFF([0-9A-F]{6})", th.split("val COLORS")[1].split(")\n")[0])]
base = {n: (rgb(h), float(t)) for n, h, t in re.findall(r"val (surface2?) get\(\) = mix\(0xFF([0-9A-F]{6})\.toInt\(\), accent, ([0-9.]+)f\)", th)}
bad = 0; low = 99
def need(what, a, b, least):
    global bad, low; r = ratio(a, b); low = min(low, r) if least == 4.5 else low
    if r < least: bad += 1; print(f"{what}: {r:.2f} : 1, needs {least}")
for i, a in enumerate(accents):
    s, r = [mix(base[n][0], a, base[n][1]) for n in ("surface", "surface2")]; all_ = {"bg": tok["BG"], "panel": tok["PANEL"], "surface": s, "raised": r}
    for n, b in all_.items():
        for t in ("TEXT", "MUTED"): need(f"{t} on {n}, theme {i}", tok[t], b, 4.5)
        need(f"accent on {n}, theme {i}", a, b, 4.5); need(f"focus on {n}, theme {i}", tok["FOCUS"], b, 3)
        if n != "raised": need(f"FAINT on {n}, theme {i}", tok["FAINT"], b, 4.5); need(f"OUTLINE on {n}, theme {i}", tok["OUTLINE"], b, 3)
        need(f"DANGER on {n}, theme {i}", tok["DANGER"], b, 4.5)
    need(f"text on accent, theme {i}", tok["ON_ACCENT"], a, 4.5)
for f, s in src.items():
    for m in re.finditer(r"set(?:Hint)?TextColor\(0xFF([0-9A-Fa-f]{6})", s):
        if ratio(rgb(m[1]), mix((0x12,) * 3, accents[1], .06)) < 4.5 and rgb(m[1]) != tok["ON_ACCENT"]: bad += 1; print(f"{f}:{s[:m.start()].count(chr(10)) + 1}: text colour {m[1]} is too dark, use a token")
print(f"design tokens: {'%d problems' % bad if bad else 'ok'}, weakest text {low:.1f} : 1"); sys.exit(bool(bad))
